package com.nestfinder.voice.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nestfinder.voice.BuildConfig
import com.nestfinder.voice.ui.components.Appear
import com.nestfinder.voice.VoiceApp
import com.nestfinder.voice.notifications.NotificationReader
import com.nestfinder.voice.overlay.FloatingShortcutService
import com.nestfinder.voice.overlay.FloatingState
import com.nestfinder.voice.reminders.Reminders
import java.text.DateFormat
import java.util.Date
import com.nestfinder.voice.util.AssistantLanguage
import com.nestfinder.voice.util.PermissionKind
import com.nestfinder.voice.wake.ModelStatus
import com.nestfinder.voice.wake.WakeServiceState
import com.nestfinder.voice.wake.WakeStatus
import com.nestfinder.voice.wake.WakeWordService

private enum class SetupDialog { OVERLAY, BATTERY }

@Composable
fun SettingsScreen(app: VoiceApp) {
    val context = LocalContext.current
    val language by app.settings.language.collectAsStateWithLifecycle()
    val wake by WakeServiceState.status.collectAsStateWithLifecycle()
    val model by app.wakeModelStore.status.collectAsStateWithLifecycle()
    val floating by FloatingState.running.collectAsStateWithLifecycle()

    // Bumped on resume so permission/battery/overlay status re-reads after the user returns from system settings.
    var refresh by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<SetupDialog?>(null) }
    var wantFloating by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refresh++
        if (wantFloating && Settings.canDrawOverlays(context)) {
            wantFloating = false
            app.settings.setFloatingEnabled(true)
            FloatingShortcutService.start(context)
        }
    }
    @Suppress("UNUSED_EXPRESSION") refresh

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Section("Your name", 0) {
            var name by remember { mutableStateOf(app.settings.userName.value) }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(30); app.settings.setUserName(name) },
                label = { Text("Name the assistant greets you with") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Said when you use the wake phrase “Light up”: “Hello $name”.", style = MaterialTheme.typography.bodySmall)
        }

        Section("Default language", 1) {
            Column(Modifier.selectableGroup()) {
                AssistantLanguage.entries.forEach { l ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = language == l, role = Role.RadioButton, onClick = { app.settings.setLanguage(l) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = language == l, onClick = null, modifier = Modifier.padding(end = 12.dp))
                        Text("${l.nativeName}  (${l.tag})")
                    }
                }
            }
            Text("Used for speech recognition, Gemini and spoken replies. You can also switch on the Assistant tab.", style = MaterialTheme.typography.bodySmall)
        }

        Section("Hands-free listening (“Light up”)", 2) {
            Text("Runs a small speech model entirely on this phone to hear the wake phrase. Audio for the wake phrase is never uploaded. Only your command after the wake phrase goes to the speech service and Gemini.", style = MaterialTheme.typography.bodyMedium)
            StepRow("1. Wake-word model", when (model) {
                ModelStatus.Ready -> "Installed"
                is ModelStatus.Downloading -> "Downloading ${(model as ModelStatus.Downloading).percent}%"
                is ModelStatus.Failed -> "Failed: ${(model as ModelStatus.Failed).message}"
                ModelStatus.Missing -> "Not downloaded (~40 MB)"
            })
            when (val m = model) {
                is ModelStatus.Downloading -> LinearProgressIndicator(progress = { m.percent / 100f }, modifier = Modifier.fillMaxWidth())
                ModelStatus.Ready -> OutlinedButton(onClick = app.wakeModelStore::delete) { Text("Delete model") }
                else -> Button(onClick = app.wakeModelStore::download) { Text("Download model") }
            }
            val active = wake is WakeStatus.Listening || wake is WakeStatus.Busy
            StepRow("2. Microphone service", if (active) "Running (ongoing notification shown)" else (wake as? WakeStatus.Error)?.message ?: "Stopped")
            if (active) OutlinedButton(onClick = { WakeWordService.stop(context) }) { Text("Stop listening") }
            else Button(enabled = model == ModelStatus.Ready, onClick = { startWake(app.engine, context) }) { Text("Start listening") }

            HorizontalDivider()
            val ignoring = isIgnoringBatteryOptimizations(context)
            StepRow("3. Battery optimisation (recommended)", if (ignoring) "Unrestricted — Android won't stop the service to save power" else "Restricted — some phones stop background listening")
            if (!ignoring) OutlinedButton(onClick = { dialog = SetupDialog.BATTERY }) { Text("Allow background use…") }
        }

        Section("Floating shortcut (optional)", 3) {
            Text("A small microphone bubble you can tap from any app. It needs the “Display over other apps” permission. It also lets the assistant open Clock, Calendar and other apps while you're in another app.", style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (Settings.canDrawOverlays(context)) "Overlay permission granted" else "Overlay permission not granted")
                Switch(checked = floating, onCheckedChange = { on ->
                    when {
                        !on -> FloatingShortcutService.stop(context)
                        Settings.canDrawOverlays(context) -> { app.settings.setFloatingEnabled(true); FloatingShortcutService.start(context) }
                        else -> dialog = SetupDialog.OVERLAY
                    }
                })
            }
        }

        Section("Read notifications (optional)", 4) {
            Text("Say “read my notifications” or “any new WhatsApp messages?”. This needs Android's Notification access, which lets the app see all your notifications. It looks only when you ask, reads them on this phone, never sends them to Gemini and never saves them. One-time codes are not read out.", style = MaterialTheme.typography.bodyMedium)
            StepRow("Notification access", if (NotificationReader.hasAccess(context)) "On" else "Off")
            Text("If Android says “Restricted setting”, open system app settings below, tap the ⋮ menu, choose “Allow restricted settings”, then try again.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            }) { Text(if (NotificationReader.hasAccess(context)) "Change access" else "Turn on access") }
        }

        Section("Reminders", 5) {
            val reminders = remember { Reminders(context) }
            var list by remember(refresh) { mutableStateOf(reminders.all()) }
            if (list.isEmpty()) Text("Nothing waiting. Say “remind me to take medicine at 9”.", style = MaterialTheme.typography.bodySmall)
            list.forEach { r ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(r.text, fontWeight = FontWeight.SemiBold)
                        Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.at)), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { reminders.remove(r.id); list = reminders.all() }) { Text("Delete") }
                }
            }
        }

        Section("Tap to talk shortcuts", 6) {
            Text("Widget: long-press your home screen → Widgets → Kailash.\nTile: pull down quick settings → edit (pencil) → drag “Tap to talk” up.", style = MaterialTheme.typography.bodyMedium)
        }

        Section("Permissions", 7) {
            Text("Each permission is requested only when you ask for something that needs it.", style = MaterialTheme.typography.bodySmall)
            PermissionKind.entries.filter { it.isApplicable() }.forEach { kind ->
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(kind.title, fontWeight = FontWeight.SemiBold)
                        Text(if (kind.isGranted(context)) "Granted" else "Not granted yet",
                            color = if (kind.isGranted(context)) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline)
                    }
                    Text(kind.why, style = MaterialTheme.typography.bodySmall)
                }
            }
            Column {
                Text("Display over other apps", fontWeight = FontWeight.SemiBold)
                Text("Only for the floating shortcut and for opening other apps from the background.", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }) { Text("Open system app settings") }
        }

        Section("About & security", 8) {
            Text(
                if (BuildConfig.GEMINI_PROXY_URL.isNotBlank()) "Gemini requests go through your backend proxy."
                else if (BuildConfig.GEMINI_API_KEY.isBlank()) "No Gemini API key configured. Add GEMINI_API_KEY to local.properties and rebuild."
                else "This build calls Gemini directly using a key compiled into the app. That is for development only: anyone with the APK can extract the key. For production, route requests through a backend proxy that holds the key.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("The assistant can only run the thirteen declared actions (flashlight, alarm, timer, reminder, open app, music, calendar, call, message, web search, directions, read notifications, go home). Calls and messages always need your explicit yes, and emergency numbers are blocked.", style = MaterialTheme.typography.bodySmall)
        }
    }

    when (dialog) {
        SetupDialog.OVERLAY -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Allow display over other apps?") },
            text = { Text("The floating microphone bubble is drawn over other apps, which Android only allows if you turn on “Display over other apps” for this app. You'll be taken to that setting; come back afterwards and the bubble will start.") },
            confirmButton = { TextButton(onClick = {
                wantFloating = true; dialog = null
                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            }) { Text("Open settings") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Not now") } },
        )
        SetupDialog.BATTERY -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Allow background use?") },
            text = { Text("To keep listening for “Light up” with the screen off, Android may need to exclude this app from battery optimisation. This can use more battery while listening is on, and you can undo it any time.") },
            confirmButton = { TextButton(onClick = { dialog = null; requestIgnoreBatteryOptimizations(context) }) { Text("Continue") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Not now") } },
        )
        null -> Unit
    }
}

@Composable
private fun Section(title: String, order: Int, content: @Composable () -> Unit) {
    Appear(order * 90) { Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    } }
}

@Composable
private fun StepRow(title: String, status: String) {
    Column {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(status, style = MaterialTheme.typography.bodySmall)
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean =
    (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)

private fun requestIgnoreBatteryOptimizations(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
    try { context.startActivity(direct) }
    catch (_: Exception) { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
}
