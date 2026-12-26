package com.nestfinder.voice.actions

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.content.pm.PackageManager
import com.nestfinder.voice.notifications.NotificationReader
import com.nestfinder.voice.notifications.NotificationText
import com.nestfinder.voice.reminders.Reminders
import com.nestfinder.voice.util.AssistantLanguage
import com.nestfinder.voice.util.PermissionKind
import com.nestfinder.voice.util.Replies
import java.time.ZoneId

sealed interface ExecResult {
    /** [historyNote] replaces [message] in saved history when the message holds private content. */
    data class Done(val message: String, val action: String, val historyNote: String? = null) : ExecResult
    data class Failed(val message: String, val action: String = "No action taken") : ExecResult
    /** The action needs runtime permissions first; [retry] resumes it, [onDenied] optionally degrades gracefully. */
    data class NeedPermission(
        val kinds: List<PermissionKind>,
        val retry: suspend () -> ExecResult,
        val onDenied: (suspend () -> ExecResult)? = null,
    ) : ExecResult
    /** Never dial without this: the engine asks the user yes/no first. */
    data class ConfirmCall(val target: CallTarget) : ExecResult
    /** Never send without this: the engine reads the message back and asks yes/no first. */
    data class ConfirmMessage(val target: CallTarget, val message: OutgoingMessage) : ExecResult
    /** [message] is set when the choice is for a message rather than a call. */
    data class ChooseContact(val candidates: List<ContactCandidate>, val message: OutgoingMessage? = null) : ExecResult
}

/**
 * Turns validated [AssistantAction]s into explicit Android intents/APIs. There is no generic "run this"
 * path: every supported action has its own branch here.
 */
class ActionExecutor(
    private val context: Context,
    private val launcher: ActivityLauncher,
    private val contacts: ContactsRepository = ContactsRepository(context),
    private val apps: InstalledApps = InstalledApps(context),
    private val flashlight: FlashlightController = FlashlightController(context),
    private val sms: SmsSender = SmsSender(context),
    private val reminders: Reminders = Reminders(context),
) {
    suspend fun execute(action: AssistantAction, l: AssistantLanguage): ExecResult = when (action) {
        is AssistantAction.SetFlashlight -> flashlight(action, l)
        is AssistantAction.SetAlarm -> alarm(action, l)
        is AssistantAction.GoHome -> goHome(action, l)
        is AssistantAction.OpenApp -> openApp(action, l)
        is AssistantAction.PlayMusic -> music(action, l)
        is AssistantAction.CreateCalendarEvent -> calendar(action, l)
        is AssistantAction.MakeCall ->
            resolveRecipient(listOfNotNull(action.contactName, action.contactNameLatin), action.phoneNumber, null, action.label, l)
        is AssistantAction.SendMessage ->
            resolveRecipient(listOfNotNull(action.contactName, action.contactNameLatin), action.phoneNumber, action.message, action.label, l)
        is AssistantAction.WebSearch -> webSearch(action, l)
        is AssistantAction.Navigate -> navigate(action, l)
        is AssistantAction.SetTimer -> timer(action, l)
        is AssistantAction.SetReminder -> reminder(action, l)
        is AssistantAction.ReadNotifications -> readNotifications(action, l)
    }

    // ---- flashlight ----------------------------------------------------------------------------
    private suspend fun flashlight(a: AssistantAction.SetFlashlight, l: AssistantLanguage): ExecResult {
        if (!PermissionKind.CAMERA.isGranted(context)) {
            return ExecResult.NeedPermission(listOf(PermissionKind.CAMERA), retry = { flashlight(a, l) })
        }
        return when (flashlight.set(a.on)) {
            FlashlightController.Result.OK -> ExecResult.Done(Replies.flashlight(l, a.on), a.label)
            FlashlightController.Result.NO_FLASH -> ExecResult.Failed(Replies.noFlash(l), a.label)
            FlashlightController.Result.UNAVAILABLE -> ExecResult.Failed(Replies.flashlightFailed(l), a.label)
        }
    }

    // ---- alarm ---------------------------------------------------------------------------------
    private fun alarm(a: AssistantAction.SetAlarm, l: AssistantLanguage): ExecResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, a.hour)
            putExtra(AlarmClock.EXTRA_MINUTES, a.minute)
            a.alarmLabel?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) }
            putExtra(AlarmClock.EXTRA_SKIP_UI, false) // open Clock so the user sees and confirms the alarm
        }
        if (!launcher.canResolve(intent)) return ExecResult.Failed(Replies.noClockApp(l), a.label)
        return launch(intent, "Set alarm", a.label, l, Replies.alarm(l, a.hour, a.minute, a.alarmLabel), Replies.noClockApp(l))
    }

    // ---- home ----------------------------------------------------------------------------------
    private fun goHome(a: AssistantAction.GoHome, l: AssistantLanguage): ExecResult {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return launch(intent, "Go to home screen", a.label, l, Replies.goHome(l), Replies.launchBlocked(l))
    }

    // ---- open app ------------------------------------------------------------------------------
    private suspend fun openApp(a: AssistantAction.OpenApp, l: AssistantLanguage): ExecResult {
        val app = AppMatcher.best(a.appName, apps.list(), excludePackage = context.packageName)
        val intent = app?.let { apps.launchIntent(it) }
            ?: return ExecResult.Failed(Replies.appNotFound(l, a.appName), a.label)
        return launch(intent, "Open ${app.label}", "Open ${app.label}", l, Replies.openApp(l, app.label), Replies.appNotFound(l, a.appName))
    }

    // ---- music ---------------------------------------------------------------------------------
    private fun music(a: AssistantAction.PlayMusic, l: AssistantLanguage): ExecResult {
        val spotifyInstalled = try {
            context.packageManager.getPackageInfo(SPOTIFY_PACKAGE, 0); true
        } catch (_: PackageManager.NameNotFoundException) { false }

        if (spotifyInstalled) {
            val spotify = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(a.query))).setPackage(SPOTIFY_PACKAGE)
            if (launcher.canResolve(spotify)) {
                return launch(spotify, "Open Spotify", "Music: ${a.query}", l, Replies.music(l, a.query, true), Replies.noBrowser(l))
            }
        }
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/search/" + Uri.encode(a.query)))
        if (!launcher.canResolve(web)) return ExecResult.Failed(Replies.noBrowser(l), a.label)
        return launch(web, "Search music", "Music: ${a.query} (browser)", l, Replies.music(l, a.query, false), Replies.noBrowser(l))
    }

    // ---- calendar ------------------------------------------------------------------------------
    private fun calendar(a: AssistantAction.CreateCalendarEvent, l: AssistantLanguage): ExecResult {
        val begin = a.start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, a.title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + a.durationMinutes * 60_000L)
            a.location?.let { putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
            a.description?.let { putExtra(CalendarContract.Events.DESCRIPTION, it) }
        }
        if (!launcher.canResolve(intent)) return ExecResult.Failed(Replies.noCalendarApp(l), a.label)
        return launch(intent, "Add calendar event", "Calendar event: ${a.title}", l, Replies.calendar(l, a.title, a.start), Replies.noCalendarApp(l))
    }

    // ---- web search ----------------------------------------------------------------------------
    private fun webSearch(a: AssistantAction.WebSearch, l: AssistantLanguage): ExecResult {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(a.query)))
        if (!launcher.canResolve(intent)) return ExecResult.Failed(Replies.noWebBrowser(l), a.label)
        return launch(intent, "Web search", "Web search: ${a.query}", l, Replies.webSearch(l, a.query), Replies.noWebBrowser(l))
    }

    // ---- notifications -------------------------------------------------------------------------
    private fun readNotifications(a: AssistantAction.ReadNotifications, l: AssistantLanguage): ExecResult {
        if (!NotificationReader.hasAccess(context)) return ExecResult.Failed(Replies.notificationAccessNeeded(l), a.label)
        val all = NotificationReader.current(context) ?: return ExecResult.Failed(Replies.notificationsNotReady(l), a.label)
        val items = NotificationText.select(all, a.appName)
        if (items.isEmpty()) return ExecResult.Done(Replies.noNotifications(l, a.appName), a.label)
        val count = minOf(items.size, NotificationText.MAX_READ)
        return ExecResult.Done(Replies.notifications(l, items), a.label, historyNote = "Read $count of ${items.size} notifications aloud.")
    }

    // ---- navigation, timer, reminder -----------------------------------------------------------
    private fun navigate(a: AssistantAction.Navigate, l: AssistantLanguage): ExecResult {
        val q = Uri.encode(a.destination)
        val intent = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$q")).setPackage(MAPS_PACKAGE),
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$q")),
        ).firstOrNull(launcher::canResolve) ?: return ExecResult.Failed(Replies.noMaps(l), a.label)
        return launch(intent, "Directions", "Directions: ${a.destination}", l, Replies.navigating(l, a.destination), Replies.noMaps(l))
    }

    private fun timer(a: AssistantAction.SetTimer, l: AssistantLanguage): ExecResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, a.seconds)
            a.timerLabel?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) }
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        if (!launcher.canResolve(intent)) return ExecResult.Failed(Replies.noClockApp(l), a.label)
        return launch(intent, "Set timer", a.label, l, Replies.timer(l, a.seconds), Replies.noClockApp(l))
    }

    private suspend fun reminder(a: AssistantAction.SetReminder, l: AssistantLanguage): ExecResult {
        val at = a.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (at <= System.currentTimeMillis()) return ExecResult.Failed(Replies.reminderInPast(l), a.label)
        if (!PermissionKind.NOTIFICATIONS.isGranted(context)) {
            return ExecResult.NeedPermission(listOf(PermissionKind.NOTIFICATIONS), retry = { reminder(a, l) })
        }
        if (!reminders.add(a.text, at)) return ExecResult.Failed(Replies.tooManyReminders(l), a.label)
        return ExecResult.Done(Replies.reminderSet(l, a.text, a.at), "Reminder: ${a.text}")
    }

    // ---- calls & messages ----------------------------------------------------------------------
    /** Resolves who to call or message. Never dials or sends: returns a confirmation/choice request for the user. */
    private suspend fun resolveRecipient(
        names: List<String>, phoneNumber: String?, message: OutgoingMessage?, label: String, l: AssistantLanguage,
    ): ExecResult {
        fun confirm(t: CallTarget) = if (message == null) ExecResult.ConfirmCall(t) else ExecResult.ConfirmMessage(t, message)
        val emergency = ExecResult.Failed(if (message == null) Replies.emergencyBlocked(l) else Replies.emergencyMessageBlocked(l), label)
        if (names.any { PhoneNumbers.isEmergencyName(it) }) return emergency

        phoneNumber?.let { number ->
            return if (PhoneNumbers.isEmergency(number)) emergency else confirm(CallTarget(null, number, null))
        }

        if (!PermissionKind.CONTACTS.isGranted(context)) {
            return ExecResult.NeedPermission(listOf(PermissionKind.CONTACTS),
                retry = { resolveRecipient(names, phoneNumber, message, label, l) })
        }
        val entries = try { contacts.loadEntries() } catch (_: SecurityException) { emptyList() }
        return when (val r = ContactMatcher.resolve(names, entries)) {
            ContactResolution.NotFound -> ExecResult.Failed(Replies.contactNotFound(l, names.first()), label)
            is ContactResolution.Single -> if (PhoneNumbers.isEmergency(r.candidate.number)) emergency else confirm(r.candidate.toTarget())
            is ContactResolution.Multiple -> {
                val safe = r.candidates.filterNot { PhoneNumbers.isEmergency(it.number) }
                when (safe.size) {
                    0 -> emergency
                    1 -> confirm(safe.first().toTarget())
                    else -> ExecResult.ChooseContact(safe, message)
                }
            }
        }
    }

    /** Called only after the user said yes to the message as read back. */
    suspend fun sendMessage(target: CallTarget, m: OutgoingMessage, l: AssistantLanguage): ExecResult {
        val label = "${m.channel.title} to ${target.displayName ?: PhoneNumbers.mask(target.number)}"
        if (PhoneNumbers.isEmergency(target.number)) return ExecResult.Failed(Replies.emergencyMessageBlocked(l), label)
        return when (m.channel) {
            MessageChannel.SMS -> sendSms(target, m, label, l)
            MessageChannel.WHATSAPP -> openWhatsApp(target, m, label, l)
        }
    }

    private suspend fun sendSms(target: CallTarget, m: OutgoingMessage, label: String, l: AssistantLanguage): ExecResult {
        if (!sms.isSupported) return ExecResult.Failed(Replies.noSms(l), label)
        if (!PermissionKind.SMS.isGranted(context)) {
            return ExecResult.NeedPermission(
                listOf(PermissionKind.SMS),
                retry = { sendSms(target, m, label, l) },
                onDenied = {
                    val draft = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", target.number, null)).putExtra("sms_body", m.body)
                    if (!launcher.canResolve(draft)) ExecResult.Failed(Replies.noSms(l), label)
                    else launch(draft, label, "$label (draft)", l, Replies.smsDraft(l), Replies.noSms(l))
                },
            )
        }
        return when (sms.send(target.number, m.body)) {
            SmsSender.Result.SENT -> ExecResult.Done(Replies.smsSent(l, target), "$label (sent)")
            SmsSender.Result.FAILED -> ExecResult.Failed(Replies.smsFailed(l), "$label (not sent)")
            SmsSender.Result.UNKNOWN -> ExecResult.Failed(Replies.smsUnknown(l), "$label (unconfirmed)")
        }
    }

    /** WhatsApp offers no send API to other apps: its chat opens pre-filled and the user taps send. */
    private fun openWhatsApp(target: CallTarget, m: OutgoingMessage, label: String, l: AssistantLanguage): ExecResult {
        val pkg = WHATSAPP_PACKAGES.firstOrNull { p -> runCatching { context.packageManager.getPackageInfo(p, 0) }.isSuccess }
            ?: return ExecResult.Failed(Replies.noWhatsApp(l), label)
        val region = (context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager)?.simCountryIso
            ?.takeIf { it.isNotBlank() }?.uppercase() ?: DEFAULT_REGION
        val e164 = PhoneNumberUtils.formatNumberToE164(target.number, region)
            ?: return ExecResult.Failed(Replies.badWhatsAppNumber(l), label)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${e164.removePrefix("+")}?text=" + Uri.encode(m.body))).setPackage(pkg)
        return launch(intent, label, "$label (draft)", l, Replies.whatsAppDraft(l, target), Replies.noWhatsApp(l))
    }

    /** Called only after the user said yes. Re-checks safety, then dials (or opens the dialer without CALL_PHONE). */
    suspend fun placeCall(target: CallTarget, l: AssistantLanguage): ExecResult {
        val label = "Call ${target.displayName ?: PhoneNumbers.mask(target.number)}"
        if (PhoneNumbers.isEmergency(target.number)) return ExecResult.Failed(Replies.emergencyBlocked(l), label)

        if (!PermissionKind.PHONE.isGranted(context)) {
            return ExecResult.NeedPermission(
                listOf(PermissionKind.PHONE),
                retry = { placeCall(target, l) },
                onDenied = { openDialer(target, l, label) },
            )
        }
        val intent = Intent(Intent.ACTION_CALL, Uri.fromParts("tel", target.number, null))
        if (!launcher.canResolve(intent)) return ExecResult.Failed(Replies.noDialer(l), label)
        return launch(intent, label, label, l, Replies.calling(l, target), Replies.noDialer(l))
    }

    private fun openDialer(target: CallTarget, l: AssistantLanguage, label: String): ExecResult {
        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", target.number, null))
        if (!launcher.canResolve(intent)) return ExecResult.Failed(Replies.noDialer(l), label)
        return launch(intent, label, "$label (dialer)", l, Replies.dialerOpened(l, target), Replies.noDialer(l))
    }

    // ---- shared --------------------------------------------------------------------------------
    private fun launch(intent: Intent, notifTitle: String, actionLabel: String?, l: AssistantLanguage, okMessage: String, notFound: String): ExecResult {
        val label = actionLabel ?: notifTitle
        return when (launcher.start(intent, notifTitle)) {
            ActivityLauncher.Outcome.STARTED -> ExecResult.Done(okMessage, label)
            ActivityLauncher.Outcome.NOTIFIED -> ExecResult.Done("$okMessage ${Replies.openedFromBackgroundNotice(l)}", label)
            ActivityLauncher.Outcome.NOT_FOUND -> ExecResult.Failed(notFound, label)
            ActivityLauncher.Outcome.BLOCKED -> ExecResult.Failed(Replies.launchBlocked(l), label)
        }
    }

    private companion object {
        const val SPOTIFY_PACKAGE = "com.spotify.music"
        val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
        const val MAPS_PACKAGE = "com.google.android.apps.maps"
        const val DEFAULT_REGION = "IN" // used only when there is no SIM to tell us the country
    }
}
