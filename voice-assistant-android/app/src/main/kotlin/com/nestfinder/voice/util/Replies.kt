package com.nestfinder.voice.util

import com.nestfinder.voice.actions.CallTarget
import com.nestfinder.voice.actions.ContactCandidate
import com.nestfinder.voice.actions.OutgoingMessage
import com.nestfinder.voice.actions.PhoneNumbers
import com.nestfinder.voice.notifications.NotificationItem
import com.nestfinder.voice.notifications.NotificationText
import com.nestfinder.voice.ai.GeminiError
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Everything the assistant says or shows as a response, in English (India) and Tamil. */
object Replies {
    /** A little variety, so the assistant doesn't repeat itself word for word. */
    private fun any(vararg options: String) = options.random()

    private val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val dateTime = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH)

    fun wakeAck(l: AssistantLanguage, name: String) = l.pick("Hello $name.", "வணக்கம் $name.")
    fun nothingHeard(l: AssistantLanguage) = l.pick("Sorry, I didn't catch anything. Tap the mic and try again.", "மன்னிக்கவும், எதுவும் கேக்கல. மைக்கைத் தட்டி மறுபடி சொல்லுங்க.")
    // ---- success -------------------------------------------------------------------------------
    fun flashlight(l: AssistantLanguage, on: Boolean) =
        if (on) l.pick(any("Sure, the light's on.", "There you go, flashlight's on."), "சரி, லைட் ஆன் ஆயிடுச்சு.")
        else l.pick(any("Okay, light's off.", "Done, I've switched it off."), "சரி, லைட் ஆஃப் பண்ணிட்டேன்.")

    fun alarm(l: AssistantLanguage, hour: Int, minute: Int, label: String?): String {
        val t = LocalDateTime.of(2000, 1, 1, hour, minute).format(clock)
        val withLabel = label?.let { " for $it" }.orEmpty()
        return l.pick("Sure, an alarm at $t$withLabel. Just check it in the Clock app.",
            "சரி, $t க்கு அலாரம் வைக்கிறேன். கடிகார ஆப்ல ஒருமுறை பாத்துக்கோங்க.")
    }

    fun goHome(l: AssistantLanguage) = l.pick("Heading home. I can't fully close apps, so it's still running in the background.", "ஹோம் ஸ்கிரீனுக்குப் போறேன். ஆப்பை முழுசா மூட முடியாது, பின்னாடி ஓடிக்கிட்டு இருக்கும்.")
    fun openApp(l: AssistantLanguage, app: String) = l.pick(any("Sure, opening $app.", "Here's $app.", "Okay, $app coming up."), "சரி, $app திறக்கிறேன்.")
    fun music(l: AssistantLanguage, q: String, spotify: Boolean) =
        if (spotify) l.pick(any("Sure, let's find $q on Spotify.", "Okay, looking up $q on Spotify."), "சரி, Spotify ல $q தேடுறேன்.")
        else l.pick("You don't have Spotify, so I'll look for $q in your browser.", "Spotify இல்ல, அதனால பிரவுசர்ல $q தேடுறேன்.")

    fun calendar(l: AssistantLanguage, title: String, start: LocalDateTime) =
        l.pick("Opening Calendar to add \"$title\" on ${start.format(dateTime)}. Please save it there.",
            "\"$title\" நிகழ்வை ${start.format(dateTime)} க்கு சேர்க்க காலெண்டரைத் திறக்கிறேன். அங்கே சேமிக்கவும்.")

    fun openedFromBackgroundNotice(l: AssistantLanguage) =
        l.pick("Tap the notification to open it.", "திறக்க அறிவிப்பைத் தட்டவும்.")

    // ---- calls ---------------------------------------------------------------------------------
    fun confirmCall(l: AssistantLanguage, t: CallTarget): String {
        val who = t.displayName
        val digits = PhoneNumbers.speakable(if (who == null) t.number else "…" + PhoneNumbers.lastFour(t.number))
        val type = t.typeLabel?.let { ", $it" }.orEmpty()
        return if (who != null)
            l.pick("Should I call $who$type, number ending $digits? Just say yes or no.",
                "$who$type ஐ அழைக்கவா? எண் $digits இல் முடிகிறது. ஆம் அல்லது இல்லை என்று சொல்லுங்கள்.")
        else
            l.pick("Should I call ${PhoneNumbers.speakable(t.number)}? Just say yes or no.",
                "${PhoneNumbers.speakable(t.number)} ஐ அழைக்கவா? ஆம் அல்லது இல்லை என்று சொல்லுங்கள்.")
    }

    fun chooseContact(l: AssistantLanguage, cands: List<ContactCandidate>): String {
        val list = cands.mapIndexed { i, c ->
            "${i + 1}, ${c.name}${c.typeLabel?.let { " $it" }.orEmpty()}"
        }.joinToString(". ")
        return l.pick("I found ${cands.size} matches. $list. Which one? Say the number, or say cancel.",
            "${cands.size} பொருத்தங்கள் கிடைத்தன. $list. எது? எண்ணைச் சொல்லுங்கள், அல்லது ரத்து என்று சொல்லுங்கள்.")
    }

    fun calling(l: AssistantLanguage, t: CallTarget) = l.pick("Okay, calling ${t.displayName ?: PhoneNumbers.mask(t.number)} now.", "சரி, ${t.displayName ?: PhoneNumbers.mask(t.number)} க்கு கால் பண்றேன்.")
    fun dialerOpened(l: AssistantLanguage, t: CallTarget) =
        l.pick("Phone permission wasn't granted, so I opened the dialer with ${t.displayName ?: "the number"}. Press call to dial.",
            "தொலைபேசி அனுமதி இல்லை, எனவே டயலரைத் திறந்தேன். அழைக்க கால் பொத்தானை அழுத்தவும்.")
    // ---- messages & search ---------------------------------------------------------------------
    /** Reads the whole message back, so what the user approves is exactly what goes out. */
    fun confirmMessage(l: AssistantLanguage, t: CallTarget, m: OutgoingMessage): String {
        val who = t.displayName?.let { "$it, ${l.pick("number ending", "எண் முடிவு")} ${PhoneNumbers.lastFour(t.number)}" }
            ?: PhoneNumbers.speakable(t.number)
        return l.pick("${m.channel.title} message to $who: \"${m.body}\". Should I send it? Say yes or no.",
            "$who க்கு ${m.channel.title} செய்தி: \"${m.body}\". அனுப்பவா? ஆம் அல்லது இல்லை என்று சொல்லுங்கள்.")
    }
    private fun name(t: CallTarget) = t.displayName ?: PhoneNumbers.mask(t.number)
    fun smsSent(l: AssistantLanguage, t: CallTarget) = l.pick(any("Done, your message to ${name(t)} is sent.", "Sent! ${name(t)} should get it shortly."), "${name(t)} க்கு மெசேஜ் அனுப்பிட்டேன்.")
    fun smsUnknown(l: AssistantLanguage) = l.pick("I handed the message to your phone, but it hasn't confirmed sending yet. Check your Messages app before sending it again.",
        "செய்தியை தொலைபேசியிடம் கொடுத்தேன், ஆனால் அனுப்பியதாக இன்னும் உறுதியாகவில்லை. மீண்டும் அனுப்பும் முன் செய்திகள் ஆப்பைப் பார்க்கவும்.")
    fun smsFailed(l: AssistantLanguage) = l.pick("The message couldn't be sent. Check your signal, SIM and balance.", "செய்தியை அனுப்ப முடியவில்லை. சிக்னல், சிம், இருப்பைச் சரிபார்க்கவும்.")
    fun smsDraft(l: AssistantLanguage) = l.pick("SMS permission wasn't granted, so I opened your messaging app with the message. Press send there.",
        "SMS அனுமதி இல்லை, எனவே செய்தியுடன் உங்கள் செய்தி ஆப்பைத் திறந்தேன். அங்கே அனுப்பு என்பதை அழுத்தவும்.")
    fun noSms(l: AssistantLanguage) = l.pick("This device can't send SMS messages.", "இந்த சாதனத்தால் SMS அனுப்ப முடியாது.")
    fun whatsAppDraft(l: AssistantLanguage, t: CallTarget) = l.pick("Opening WhatsApp with your message to ${name(t)}. Tap send there; WhatsApp doesn't let other apps press it.",
        "${name(t)} க்கான செய்தியுடன் WhatsApp ஐத் திறக்கிறேன். அங்கே அனுப்பு என்பதைத் தட்டவும்.")
    fun noWhatsApp(l: AssistantLanguage) = l.pick("WhatsApp isn't installed on this phone.", "இந்த தொலைபேசியில் WhatsApp இல்லை.")
    fun badWhatsAppNumber(l: AssistantLanguage) = l.pick("I couldn't work out the full international number WhatsApp needs for that contact.", "WhatsApp க்குத் தேவையான முழு சர்வதேச எண்ணைக் கண்டறிய முடியவில்லை.")
    fun webSearch(l: AssistantLanguage, q: String) = l.pick(any("Let me look that up: $q.", "Sure, searching for $q."), "சரி, $q தேடிப் பாக்குறேன்.")
    fun noWebBrowser(l: AssistantLanguage) = l.pick("I couldn't find a browser to search with.", "தேட உலாவி கிடைக்கவில்லை.")
    fun messageCancelled(l: AssistantLanguage) = l.pick("No problem, I won't send it.", "பரவாயில்ல, அனுப்பல.")
    fun messageTimedOut(l: AssistantLanguage) = l.pick("I didn't get an answer, so I didn't send the message.", "பதில் வராததால் செய்தியை அனுப்பவில்லை.")
    fun emergencyMessageBlocked(l: AssistantLanguage) = l.pick("I can't message emergency services. Please dial the emergency number yourself.", "அவசர சேவைகளுக்கு என்னால் செய்தி அனுப்ப முடியாது. அவசர எண்ணை நீங்களே அழைக்கவும்.")

    // ---- notifications -------------------------------------------------------------------------
    fun notifications(l: AssistantLanguage, items: List<NotificationItem>): String {
        val read = items.take(NotificationText.MAX_READ)
        val n = items.size
        val head = l.pick("You have $n notification${if (n == 1) "" else "s"}.", "உங்களுக்கு $n அறிவிப்புகள் உள்ளன.")
        val body = read.mapIndexed { i, it -> "${i + 1}. ${NotificationText.line(it)}." }.joinToString(" ")
        val more = if (n > read.size) l.pick(" And ${n - read.size} more.", " மேலும் ${n - read.size} உள்ளன.") else ""
        return "$head $body$more"
    }
    fun noNotifications(l: AssistantLanguage, app: String?) =
        if (app == null) l.pick("You have no new notifications.", "புதிய அறிவிப்புகள் எதுவும் இல்லை.")
        else l.pick("There are no notifications from $app.", "$app இலிருந்து அறிவிப்புகள் இல்லை.")
    fun notificationAccessNeeded(l: AssistantLanguage) = l.pick(
        "I don't have notification access yet. Open this app, go to Settings, and turn on Read notifications.",
        "அறிவிப்பு அணுகல் இன்னும் இல்லை. இந்த ஆப்பின் Settings இல் Read notifications ஐ இயக்கவும்.")
    fun notificationsNotReady(l: AssistantLanguage) = l.pick("Notification access is still starting up. Ask me again in a moment.", "அறிவிப்பு அணுகல் தொடங்குகிறது. சிறிது நேரத்தில் மீண்டும் கேளுங்கள்.")

    // ---- navigation, timers, reminders ---------------------------------------------------------
    fun navigating(l: AssistantLanguage, place: String) = l.pick(any("Sure, let's head to $place.", "Okay, getting directions to $place."), "சரி, $place க்கு வழி காட்டுறேன்.")
    fun noMaps(l: AssistantLanguage) = l.pick("I couldn't find a maps app or browser.", "வரைபட ஆப் அல்லது உலாவி கிடைக்கவில்லை.")
    fun duration(seconds: Int): String = listOf(seconds / 3600 to "hour", seconds % 3600 / 60 to "minute", seconds % 60 to "second")
        .filter { it.first > 0 }.joinToString(" ") { (n, unit) -> "$n $unit" + if (n == 1) "" else "s" }
    fun timer(l: AssistantLanguage, seconds: Int) = l.pick("Okay, ${duration(seconds)} on the timer. If it isn't running, just hit start.", "${duration(seconds)} டைமர் வைக்கிறேன். ஓடலன்னா ஸ்டார்ட் அழுத்துங்க.")
    fun reminderSet(l: AssistantLanguage, what: String, at: LocalDateTime) = l.pick("Got it. I'll remind you on ${at.format(dateTime)}: $what.", "சரி, ${at.format(dateTime)} க்கு ஞாபகப்படுத்துறேன்: $what.")
    fun reminderInPast(l: AssistantLanguage) = l.pick("That time has already passed. Say a later time.", "அந்த நேரம் கடந்துவிட்டது. பிந்தைய நேரத்தைச் சொல்லுங்கள்.")
    fun tooManyReminders(l: AssistantLanguage) = l.pick("You have too many reminders waiting. Delete some in Settings.", "அதிக நினைவூட்டல்கள் உள்ளன. Settings இல் சிலவற்றை நீக்கவும்.")

    fun cancelled(l: AssistantLanguage) = l.pick("No problem, I've dropped it.", "பரவாயில்ல, விட்டுட்டேன்.")
    fun followUpTimedOut(l: AssistantLanguage) = l.pick("I didn't get an answer, so I stopped. Say the command again when you're ready.", "பதில் வராததால் நிறுத்தினேன். தயாரானதும் கட்டளையை மீண்டும் சொல்லுங்கள்.")

    fun callCancelled(l: AssistantLanguage) = l.pick("No problem, I won't call.", "பரவாயில்ல, கால் பண்ணல.")
    fun confirmUnclear(l: AssistantLanguage) = l.pick("Sorry, I didn't quite get that. Yes or no?", "மன்னிக்கவும், சரியா கேக்கல. ஆமா, இல்லையா?")
    fun confirmTimedOut(l: AssistantLanguage) = l.pick("I didn't get an answer, so I cancelled the call.", "பதில் வராததால் அழைப்பை ரத்து செய்தேன்.")
    fun emergencyBlocked(l: AssistantLanguage) = l.pick(
        "I can't place emergency calls. Please dial the emergency number yourself from your phone's dialer.",
        "அவசர அழைப்புகளை என்னால் செய்ய முடியாது. உங்கள் தொலைபேசியின் டயலரில் நீங்களே அவசர எண்ணை அழைக்கவும்.")
    fun contactNotFound(l: AssistantLanguage, name: String) = l.pick("Hmm, I couldn't find $name in your contacts.", "உங்க காண்டாக்ட்ஸ்ல $name கிடைக்கல.")
    // ---- failures ------------------------------------------------------------------------------
    fun noFlash(l: AssistantLanguage) = l.pick("This device has no flashlight I can control.", "இந்த சாதனத்தில் கட்டுப்படுத்தக்கூடிய ஃப்ளாஷ்லைட் இல்லை.")
    fun flashlightFailed(l: AssistantLanguage) = l.pick("I couldn't switch the flashlight. Another app may be using the camera.", "ஃப்ளாஷ்லைட்டை மாற்ற முடியவில்லை. கேமராவை வேறு ஆப் பயன்படுத்தலாம்.")
    fun appNotFound(l: AssistantLanguage, name: String) = l.pick("Hmm, I can't find an app called $name.", "$name ங்கிற ஆப் கிடைக்கல.")
    fun noClockApp(l: AssistantLanguage) = l.pick("No Clock app on this phone can set alarms.", "அலாரம் அமைக்கக்கூடிய கடிகார ஆப் இந்த தொலைபேசியில் இல்லை.")
    fun noCalendarApp(l: AssistantLanguage) = l.pick("No Calendar app on this phone can add events.", "நிகழ்வுகளைச் சேர்க்கக்கூடிய காலெண்டர் ஆப் இல்லை.")
    fun noBrowser(l: AssistantLanguage) = l.pick("I couldn't find Spotify or a browser to search with.", "தேட Spotify அல்லது உலாவி கிடைக்கவில்லை.")
    fun noDialer(l: AssistantLanguage) = l.pick("This device can't place phone calls.", "இந்த சாதனத்தால் தொலைபேசி அழைப்புகள் செய்ய முடியாது.")
    fun launchBlocked(l: AssistantLanguage) = l.pick("Android blocked me from opening that app from the background.", "பின்னணியிலிருந்து அந்த ஆப்பைத் திறக்க ஆண்ட்ராய்டு அனுமதிக்கவில்லை.")
    fun invalidRequest(l: AssistantLanguage) = l.pick("I couldn't understand the details of that request. Could you say it again?", "அந்த கோரிக்கையின் விவரங்கள் புரியவில்லை. மீண்டும் சொல்ல முடியுமா?")
    fun unsupported(l: AssistantLanguage) = l.pick(
        "I can't do that. I can control the flashlight, set alarms, open apps, search music, add calendar events, make calls, send messages, search the web, read notifications, give directions, and set timers and reminders.",
        "அது என்னால் முடியாது. ஃப்ளாஷ்லைட், அலாரம், ஆப்களைத் திறத்தல், இசை தேடல், காலெண்டர் நிகழ்வுகள், அழைப்புகள், செய்திகள், இணையத் தேடல், அறிவிப்புகளைப் படித்தல், வழிகாட்டுதல், டைமர், நினைவூட்டல் ஆகியவற்றைச் செய்ய முடியும்.")
    fun permissionDenied(l: AssistantLanguage, what: String) = l.pick("I need $what permission to do that, and it wasn't granted.", "அதைச் செய்ய $what அனுமதி தேவை, ஆனால் வழங்கப்படவில்லை.")
    fun openAppForPermission(l: AssistantLanguage, what: String) = l.pick("I need $what permission. Please open the app and try again.", "$what அனுமதி தேவை. ஆப்பைத் திறந்து மீண்டும் முயற்சிக்கவும்.")

    fun gemini(l: AssistantLanguage, e: GeminiError) = when (e) {
        GeminiError.MISSING_KEY -> l.pick("No Gemini API key is configured. Add GEMINI_API_KEY to local.properties and rebuild.", "Gemini API விசை அமைக்கப்படவில்லை. local.properties இல் GEMINI_API_KEY சேர்த்து மீண்டும் உருவாக்கவும்.")
        GeminiError.NETWORK -> l.pick("I can't reach the internet. Check your connection and try again.", "இணையத்தை அடைய முடியவில்லை. இணைப்பைச் சரிபார்த்து மீண்டும் முயற்சிக்கவும்.")
        GeminiError.TIMEOUT -> l.pick("The request timed out. Please try again.", "கோரிக்கை நேரம் முடிந்தது. மீண்டும் முயற்சிக்கவும்.")
        GeminiError.AUTH -> l.pick("Gemini rejected the API key. Check the key in local.properties.", "Gemini API விசையை ஏற்கவில்லை. local.properties இல் உள்ள விசையைச் சரிபார்க்கவும்.")
        GeminiError.RATE_LIMITED -> l.pick("Gemini is rate-limiting requests right now. Wait a moment and try again.", "Gemini கோரிக்கைகளை வரையறுக்கிறது. சிறிது நேரம் கழித்து முயற்சிக்கவும்.")
        GeminiError.SERVER -> l.pick("Gemini is having problems. Please try again shortly.", "Gemini இல் சிக்கல் உள்ளது. சிறிது நேரத்தில் மீண்டும் முயற்சிக்கவும்.")
        GeminiError.BLOCKED -> l.pick("Gemini declined to process that request.", "அந்த கோரிக்கையைச் செயலாக்க Gemini மறுத்தது.")
        GeminiError.BAD_RESPONSE -> l.pick("I got an unexpected answer from Gemini. Please try again.", "Gemini இலிருந்து எதிர்பாராத பதில் வந்தது. மீண்டும் முயற்சிக்கவும்.")
    }

    fun speechError(l: AssistantLanguage, code: Int): String = when (code) {
        android.speech.SpeechRecognizer.ERROR_NO_MATCH, android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            l.pick("I didn't catch that. Tap the microphone and try again.", "புரியவில்லை. மைக்கை தட்டி மீண்டும் முயற்சிக்கவும்.")
        android.speech.SpeechRecognizer.ERROR_NETWORK, android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT, android.speech.SpeechRecognizer.ERROR_SERVER ->
            l.pick("Speech recognition needs an internet connection right now.", "பேச்சு அடையாளத்திற்கு இப்போது இணைய இணைப்பு தேவை.")
        android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            l.pick("Microphone permission is missing.", "மைக்ரோஃபோன் அனுமதி இல்லை.")
        android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            l.pick("The speech recognizer is busy. Try again in a moment.", "பேச்சு அடையாளம் பிஸியாக உள்ளது. சிறிது நேரத்தில் முயற்சிக்கவும்.")
        android.speech.SpeechRecognizer.ERROR_AUDIO ->
            l.pick("There was a problem with the microphone. Another app may be using it.", "மைக்ரோஃபோனில் சிக்கல். வேறு ஆப் பயன்படுத்தலாம்.")
        12, 13 -> l.pick("This language isn't available for speech recognition on your device. Install it in Google's speech settings.", "இந்த மொழிக்கு உங்கள் சாதனத்தில் பேச்சு அடையாளம் இல்லை. Google பேச்சு அமைப்புகளில் நிறுவவும்.")
        else -> l.pick("Speech recognition failed (code $code). Please try again.", "பேச்சு அடையாளம் தோல்வி (குறியீடு $code). மீண்டும் முயற்சிக்கவும்.")
    }

    fun recognizerUnavailable(l: AssistantLanguage) = l.pick(
        "No speech recognition service is available on this phone. Install or enable the Google app, or type your command.",
        "இந்த தொலைபேசியில் பேச்சு அடையாள சேவை இல்லை. Google ஆப்பை நிறுவவும், அல்லது கட்டளையைத் தட்டச்சு செய்யவும்.")
    fun ttsMissing(l: AssistantLanguage) = l.pick("Text-to-speech voice for English (India) isn't installed. Responses will be text only.", "ஆங்கிலம் (இந்தியா) குரல் நிறுவப்படவில்லை. பதில்கள் உரையாக மட்டும் வரும்.")
    fun ttsMissingTamil() = "Tamil text-to-speech voice isn't installed on this phone, so Tamil responses will be shown as text only. Install it in Settings → Text-to-speech."
}
