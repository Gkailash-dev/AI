package com.nestfinder.voice.ui.screens

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.nestfinder.voice.R
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nestfinder.voice.AssistantEngine
import com.nestfinder.voice.Interaction
import com.nestfinder.voice.Phase
import com.nestfinder.voice.VoiceApp
import com.nestfinder.voice.actions.PhoneNumbers
import com.nestfinder.voice.ui.components.Appear
import com.nestfinder.voice.ui.components.AudioWave
import com.nestfinder.voice.ui.components.Particles
import com.nestfinder.voice.ui.components.SpinningRing
import com.nestfinder.voice.ui.components.ThinkingDots
import com.nestfinder.voice.ui.components.Typewriter
import com.nestfinder.voice.ui.components.VoiceOrb
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import com.nestfinder.voice.util.AssistantLanguage
import com.nestfinder.voice.util.PermissionKind
import com.nestfinder.voice.wake.ModelStatus
import com.nestfinder.voice.wake.WakeServiceState
import com.nestfinder.voice.wake.WakeStatus
import com.nestfinder.voice.wake.WakeWordService

@Composable
fun AssistantScreen(app: VoiceApp) {
    val engine = app.engine
    val state by engine.state.collectAsStateWithLifecycle()
    val micLevel by engine.micLevel.collectAsStateWithLifecycle()
    val language by app.settings.language.collectAsStateWithLifecycle()
    val name by app.settings.userName.collectAsStateWithLifecycle()
    val wake by WakeServiceState.status.collectAsStateWithLifecycle()
    val model by app.wakeModelStore.status.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Slowly drifting colour blobs behind everything
    val drift = rememberInfiniteTransition(label = "bg")
    val a by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by drift.animateFloat(1f, 0f, infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    val c1 = MaterialTheme.colorScheme.primary
    val c2 = MaterialTheme.colorScheme.tertiary
    val bg = MaterialTheme.colorScheme.background

    BoxWithConstraints(
        Modifier.fillMaxSize().background(bg).drawBehind {
            drawRect(Brush.radialGradient(listOf(c1.copy(alpha = 0.22f), Color.Transparent),
                Offset(size.width * (0.15f + 0.6f * a), size.height * 0.12f), size.minDimension * 0.9f))
            drawRect(Brush.radialGradient(listOf(c2.copy(alpha = 0.16f), Color.Transparent),
                Offset(size.width * (0.2f + 0.6f * b), size.height * 0.62f), size.minDimension * 0.8f))
        },
        contentAlignment = Alignment.TopCenter,
    ) {
        val energy = when (state.phase) { Phase.LISTENING -> 1f; Phase.SPEAKING -> 0.8f; Phase.PROCESSING -> 0.5f; else -> 0f }
        Particles(color = c1, energy = energy)
        AudioWave(
            color = c1,
            amplitude = when (state.phase) { Phase.IDLE -> 0.12f; Phase.LISTENING -> 0.25f + micLevel * 0.9f; else -> energy },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(110.dp),
        )
        // Responsive: orb scales with the screen; content is capped to a readable width on tablets/landscape.
        val orbSize = (minOf(maxWidth, maxHeight * 0.45f) * 0.62f).coerceIn(150.dp, 260.dp)

        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Greeting(name)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistantLanguage.entries.forEach { l ->
                    FilterChip(selected = language == l, onClick = { app.settings.setLanguage(l) }, label = { Text(l.nativeName) })
                }
            }

            VoiceOrb(state.phase, onClick = engine::onMicPressed, size = orbSize, level = micLevel)

            AnimatedContent(
                targetState = state.phase,
                transitionSpec = { (fadeIn(tween(250)) + slideInVertically { it / 2 }) togetherWith (fadeOut(tween(150)) + slideOutVertically { -it / 2 }) },
                label = "status",
            ) { phase ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(statusText(phase), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (phase == Phase.PROCESSING) ThinkingDots(MaterialTheme.colorScheme.tertiary)
                }
            }

            Reveal(state.error != null) { ErrorCard(state.error.orEmpty(), onDismiss = engine::dismissError) }
            Reveal(state.notice != null) { NoticeCard(state.notice.orEmpty(), context) }
            Reveal(state.interaction != null && state.interaction !is Interaction.Permission) {
                state.interaction?.let { InteractionCard(engine, it) }
            }

            Reveal(state.transcript.isNotBlank() || state.partial.isNotBlank()) {
                InfoCard("You said") {
                    if (state.partial.isNotBlank()) Text(state.partial, fontStyle = FontStyle.Italic)
                    else Text(state.transcript, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Reveal(state.response.isNotBlank()) {
                InfoCard("Assistant") {
                    if (state.phase == Phase.SPEAKING) Typewriter(state.response, style = MaterialTheme.typography.bodyLarge)
                    else Text(state.response, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Reveal(state.action.isNotBlank()) {
                InfoCard("Action taken") { Text(state.action, fontWeight = FontWeight.SemiBold) }
            }

            Appear(250) { TypedInput(onSend = engine::submitText) }
            Appear(450) { WakeCard(app, wake, model, context) }
            Spacer(Modifier.height(90.dp)) // keep content clear of the wave
        }
    }
}

/** Fade + slide + expand entrance/exit for cards that appear as the conversation progresses. */
@Composable
private fun Reveal(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(300)) + slideInVertically(tween(350)) { it / 3 } + expandVertically(tween(300)),
        exit = fadeOut(tween(200)) + shrinkVertically(tween(250)),
    ) { content() }
}

/** Avatar + "Hello, <name>" that gently slides in when the screen opens. */
@Composable
private fun Greeting(name: String) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(shown, enter = fadeIn(tween(600)) + slideInVertically(tween(600)) { -it }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(60.dp), contentAlignment = Alignment.Center) {
                SpinningRing(MaterialTheme.colorScheme.primary, Modifier.size(60.dp), durationMs = 4000)
                Image(
                    painterResource(R.drawable.avatar), contentDescription = "Profile photo", contentScale = ContentScale.Crop,
                    modifier = Modifier.size(50.dp).clip(CircleShape),
                )
            }
            Column {
                Text("Hello, $name", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("How can I help?", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun statusText(phase: Phase) = when (phase) {
    Phase.IDLE -> "Tap the orb and speak"
    Phase.LISTENING -> "Listening…"
    Phase.PROCESSING -> "Working on it…"
    Phase.SPEAKING -> "Speaking…"
    Phase.ERROR -> "Something went wrong"
}

@Composable
private fun InfoCard(title: String, content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun ErrorCard(message: String, onDismiss: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text(message, color = MaterialTheme.colorScheme.onErrorContainer)
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

@Composable
private fun NoticeCard(message: String, context: Context) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text(message, color = MaterialTheme.colorScheme.onTertiaryContainer)
            TextButton(onClick = {
                val ok = runCatching { context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                if (!ok) Toast.makeText(context, "Open Settings → Text-to-speech", Toast.LENGTH_LONG).show()
            }) { Text("Open voice settings") }
        }
    }
}

/** Yes/No for a pending call or message, or a pick-list when several contacts match. Buttons mirror the voice replies. */
@Composable
private fun InteractionCard(engine: AssistantEngine, interaction: Interaction) {
    when (interaction) {
        is Interaction.Confirm -> {
            val t = interaction.target
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(interaction.message?.let { "Send this ${it.channel.title} message?" } ?: "Confirm call", style = MaterialTheme.typography.titleMedium)
                    Text(t.displayName ?: t.number, style = MaterialTheme.typography.headlineSmall)
                    Text(listOfNotNull(t.typeLabel, if (t.displayName != null) PhoneNumbers.mask(t.number) else null).joinToString(" · "))
                    interaction.message?.let { Text("“${it.body}”", style = MaterialTheme.typography.bodyLarge) }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { engine.confirm(true) }) { Text(if (interaction.message == null) "Yes, call" else "Yes, send") }
                        OutlinedButton(onClick = { engine.confirm(false) }) { Text("No") }
                    }
                }
            }
        }
        is Interaction.Choose -> Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Which contact?", style = MaterialTheme.typography.titleMedium)
                interaction.candidates.forEachIndexed { i, c ->
                    FilledTonalButton(onClick = { engine.chooseContact(i) }, modifier = Modifier.fillMaxWidth()) {
                        Text("${i + 1}. ${c.name}" + (c.typeLabel?.let { " · $it" } ?: "") + " · " + PhoneNumbers.mask(c.number))
                    }
                }
                OutlinedButton(onClick = engine::cancelInteraction) { Text("Cancel") }
            }
        }
        is Interaction.Answer -> Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(interaction.question, style = MaterialTheme.typography.titleMedium)
                Text("Speak after the beep, tap the orb, or type your answer.")
                OutlinedButton(onClick = engine::cancelInteraction) { Text("Cancel") }
            }
        }
        is Interaction.Permission -> Unit // shown by PermissionHost
    }
}

@Composable
private fun TypedInput(onSend: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val send = { if (text.isNotBlank()) { onSend(text); text = "" } }
    OutlinedTextField(
        value = text, onValueChange = { text = it },
        label = { Text("Or type a command") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { send() }),
        trailingIcon = { IconButton(onClick = send) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send") } },
    )
}

@Composable
private fun WakeCard(app: VoiceApp, wake: WakeStatus, model: ModelStatus, context: Context) {
    val engine = app.engine
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val live = wake is WakeStatus.Listening || wake is WakeStatus.Busy
                val pulse by rememberInfiniteTransition(label = "dot").animateFloat(
                    0.3f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "dotAlpha")
                Box(Modifier.size(10.dp).alpha(if (live) pulse else 1f)
                    .background(if (live) Color(0xFF2E7D32) else MaterialTheme.colorScheme.outline, CircleShape))
                Text("Hands-free: say “Light up”", style = MaterialTheme.typography.titleMedium)
            }
            when {
                wake is WakeStatus.Listening || wake is WakeStatus.Busy -> {
                    Text(if (wake is WakeStatus.Busy) "Working on your request…" else "Listening on-device for “Light up”. Notification is shown while the microphone is active.")
                    OutlinedButton(onClick = { WakeWordService.stop(context) }) { Text("Stop wake-word listening") }
                }
                model is ModelStatus.Downloading -> {
                    Text("Downloading the on-device wake-word model… ${model.percent}%")
                    LinearProgressIndicator(progress = { model.percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
                model !is ModelStatus.Ready -> {
                    Text(if (model is ModelStatus.Failed) "Model download failed: ${model.message}"
                    else "One-time download (~40 MB) of a small offline speech model. After that, wake-word detection runs entirely on this phone.")
                    Button(onClick = app.wakeModelStore::download) { Text("Download wake-word model") }
                }
                else -> {
                    if (wake is WakeStatus.Error) Text(wake.message, color = MaterialTheme.colorScheme.error)
                    Text("Starts a foreground service with an ongoing notification so the microphone can stay on.")
                    Button(onClick = { startWake(engine, context) }) { Text("Start wake-word listening") }
                }
            }
        }
    }
}

fun startWake(engine: AssistantEngine, context: Context) {
    engine.requestPermission(
        listOf(PermissionKind.MICROPHONE, PermissionKind.NOTIFICATIONS),
        onGranted = { WakeWordService.startWake(context) },
        onDenied = {
            // The notification permission is optional; the microphone is not.
            if (PermissionKind.MICROPHONE.isGranted(context)) WakeWordService.startWake(context)
            else Toast.makeText(context, "Microphone permission is required for wake-word listening", Toast.LENGTH_LONG).show()
        },
    )
}
