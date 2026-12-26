package com.nestfinder.voice

import android.content.Context
import android.speech.SpeechRecognizer
import com.nestfinder.voice.actions.ActionExecutor
import com.nestfinder.voice.actions.ActivityLauncher
import com.nestfinder.voice.actions.AssistantAction
import com.nestfinder.voice.actions.CallTarget
import com.nestfinder.voice.actions.ContactCandidate
import com.nestfinder.voice.actions.ExecResult
import com.nestfinder.voice.actions.OutgoingMessage
import com.nestfinder.voice.actions.ReplyParser
import com.nestfinder.voice.actions.YesNo
import com.nestfinder.voice.ai.ActionParser
import com.nestfinder.voice.ai.GeminiClient
import com.nestfinder.voice.ai.GeminiOutcome
import com.nestfinder.voice.ai.ParseResult
import com.nestfinder.voice.ai.Turn
import com.nestfinder.voice.data.HistoryEntry
import com.nestfinder.voice.data.HistoryRepository
import com.nestfinder.voice.data.SettingsRepository
import com.nestfinder.voice.speech.Haptics
import com.nestfinder.voice.speech.ListenCue
import com.nestfinder.voice.speech.SpeechInput
import com.nestfinder.voice.speech.SpeechOutput
import com.nestfinder.voice.util.AssistantLanguage
import com.nestfinder.voice.util.PermissionKind
import com.nestfinder.voice.util.Replies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Phase { IDLE, LISTENING, PROCESSING, SPEAKING, ERROR }

/** A question the assistant is waiting on the user to answer. */
sealed interface Interaction {
    /** A call when [message] is null, otherwise sending that message. */
    data class Confirm(val target: CallTarget, val message: OutgoingMessage? = null) : Interaction
    data class Choose(val candidates: List<ContactCandidate>, val message: OutgoingMessage? = null) : Interaction
    /** The assistant asked for a missing detail and is waiting for any spoken or typed answer. */
    data class Answer(val question: String) : Interaction
    data class Permission(val kinds: List<PermissionKind>) : Interaction
}

data class AssistantState(
    val phase: Phase = Phase.IDLE,
    val language: AssistantLanguage = AssistantLanguage.ENGLISH_INDIA,
    val partial: String = "",
    val transcript: String = "",
    val response: String = "",
    val action: String = "",
    val error: String? = null,
    val interaction: Interaction? = null,
    /** Non-fatal hint, e.g. the Tamil TTS voice is not installed. */
    val notice: String? = null,
)

/**
 * Orchestrates one voice conversation: listen -> Gemini -> validate -> execute -> speak, including the
 * confirmation, contact-choice and permission side-conversations. Lives for the whole process so the UI,
 * the hands-free service and the floating shortcut all drive the same instance.
 */
class AssistantEngine(
    private val appContext: Context,
    private val settings: SettingsRepository,
    private val history: HistoryRepository,
    private val gemini: GeminiClient,
    private val executor: ActionExecutor,
    private val launcher: ActivityLauncher,
) {
    private enum class Expect { COMMAND, CONFIRM, CHOOSE, ANSWER }
    private class PendingPermission(val kinds: List<PermissionKind>, val onGranted: () -> Unit, val onDenied: () -> Unit)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val speechIn = SpeechInput(appContext)
    private val speechOut = SpeechOutput(appContext)

    private val _state = MutableStateFlow(AssistantState(language = settings.language.value))
    val state: StateFlow<AssistantState> = _state.asStateFlow()

    /** True from the moment a voice interaction starts until it is completely finished (used by the hands-free service). */
    private val _sessionActive = MutableStateFlow(false)
    val sessionActive: StateFlow<Boolean> = _sessionActive.asStateFlow()

    private var expecting = Expect.COMMAND
    private var replyAttempts = 0
    private var handsFree = false
    private var pendingPermission: PendingPermission? = null
    private var job: Job? = null
    private var listenJob: Job? = null
    private var earlier: List<Turn> = emptyList()
    private var busyRetries = 0
    private val cue = ListenCue()
    private val haptics = Haptics(appContext)

    /** Live microphone loudness (0..1) while listening. Separate from [state] because it changes many times a second. */
    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    var uiVisible: Boolean
        get() = launcher.uiVisible
        set(v) { launcher.uiVisible = v }

    private val lang get() = _state.value.language

    init {
        scope.launch {
            settings.language.collect { l ->
                _state.update { it.copy(language = l) }
                refreshVoiceNotice()
            }
        }
    }

    // ---- public API ----------------------------------------------------------------------------

    /** Mic button: start listening, or stop early if already listening, or interrupt speech/processing. */
    fun onMicPressed() {
        if (_state.value.interaction is Interaction.Answer && _state.value.phase != Phase.LISTENING) {
            listenJob?.cancel()
            speechOut.stop()
            requestAnswer()
            return
        }
        when (_state.value.phase) {
            Phase.LISTENING -> speechIn.stop()
            Phase.SPEAKING, Phase.PROCESSING -> cancelAll()
            else -> startListening()
        }
    }

    fun startListening() {
        cancelAll()
        busyRetries = 0
        handsFree = false
        requestPermission(listOf(PermissionKind.MICROPHONE),
            onGranted = { beginListening(Expect.COMMAND) },
            onDenied = { fail(Replies.permissionDenied(lang, PermissionKind.MICROPHONE.title)) })
    }

    /** Hands-free entry: acknowledge the wake phrase, then listen for the command. */
    fun startWakeSession() {
        cancelAll()
        busyRetries = 0
        handsFree = true
        _sessionActive.value = true
        if (!PermissionKind.MICROPHONE.isGranted(appContext)) { fail(Replies.permissionDenied(lang, PermissionKind.MICROPHONE.title)); return }
        val ack = Replies.wakeAck(lang, settings.userName.value)
        _state.update { it.copy(phase = Phase.SPEAKING, response = ack, transcript = "", partial = "", action = "", error = null, interaction = null) }
        speak(ack) { listenAfterSpeech(Expect.COMMAND) }
    }

    /** Typed fallback (also answers a pending yes/no or contact question). */
    fun submitText(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val pending = _state.value.interaction
        listenJob?.cancel()
        speechIn.cancel()
        speechOut.stop()
        when (pending) {
            is Interaction.Confirm -> handleConfirmAnswer(t)
            is Interaction.Choose -> handleChoiceAnswer(t)
            is Interaction.Answer -> handleAnswer(t)
            is Interaction.Permission -> {}
            null -> { handsFree = false; _sessionActive.value = true; processCommand(t) }
        }
    }

    /** Answers the pending call/message confirmation. */
    fun confirm(yes: Boolean) {
        val c = _state.value.interaction as? Interaction.Confirm ?: return
        listenJob?.cancel()
        speechIn.cancel(); speechOut.stop()
        if (!yes) { finishCancelled(c.message); return }
        _state.update { it.copy(phase = Phase.PROCESSING, interaction = null, error = null) }
        job = scope.launch { 
            applyResult(if (c.message == null) executor.placeCall(c.target, lang) else executor.sendMessage(c.target, c.message, lang))
        }
    }

    fun chooseContact(index: Int) {
        val c = _state.value.interaction as? Interaction.Choose ?: return
        val cand = c.candidates.getOrNull(index) ?: return
        listenJob?.cancel()
        speechIn.cancel(); speechOut.stop()
        askConfirm(cand.toTarget(), c.message)
    }

    fun cancelInteraction() {
        if (_state.value.interaction is Interaction.Permission) { onPermissionResult(); return }
        val pending = _state.value.interaction
        listenJob?.cancel()
        speechIn.cancel(); speechOut.stop()
        when (pending) {
            is Interaction.Confirm -> finishCancelled(pending.message)
            is Interaction.Choose -> finishCancelled(pending.message)
            is Interaction.Answer -> finish(Replies.cancelled(lang), "Cancelled", success = true)
            else -> cancelAll()
        }
    }

    private fun finishCancelled(message: OutgoingMessage?) =
        if (message == null) finish(Replies.callCancelled(lang), "Call cancelled", success = true)
        else finish(Replies.messageCancelled(lang), "Message not sent", success = true)

    /**
     * Runs [onGranted] when all [kinds] are held, asking the user (with an explanation dialog hosted by the UI)
     * for any that are missing. When the UI isn't visible (hands-free) it can't prompt, so it fails visibly.
     */
    fun requestPermission(kinds: List<PermissionKind>, onGranted: () -> Unit, onDenied: () -> Unit) {
        val missing = PermissionKind.missing(appContext, kinds)
        if (missing.isEmpty()) { onGranted(); return }
        if (!uiVisible) {
            fail(Replies.openAppForPermission(lang, missing.joinToString { it.title }))
            return
        }
        pendingPermission = PendingPermission(missing, onGranted, onDenied)
        _state.update { it.copy(phase = Phase.IDLE, interaction = Interaction.Permission(missing)) }
    }

    /** UI reports the outcome of the system permission prompt (or the user declining the explanation). */
    fun onPermissionResult() {
        val p = pendingPermission ?: return
        pendingPermission = null
        _state.update { it.copy(interaction = null) }
        if (PermissionKind.missing(appContext, p.kinds).isEmpty()) p.onGranted() else p.onDenied()
    }

    fun cancelAll() {
        speechIn.cancel()
        _micLevel.value = 0f
        speechOut.stop()
        job?.cancel()
        listenJob?.cancel()
        pendingPermission = null
        earlier = emptyList()
        _sessionActive.value = false
        _state.update { it.copy(phase = Phase.IDLE, partial = "", interaction = null) }
    }

    fun dismissError() = _state.update { if (it.phase == Phase.ERROR) it.copy(phase = Phase.IDLE, error = null) else it.copy(error = null) }

    fun shutdown() { cancelAll(); speechOut.shutdown() }

    fun refreshVoiceNotice() {
        scope.launch {
            delay(1200) // TextToSpeech initialises asynchronously
            val missing = !speechOut.isLanguageAvailable(lang)
            _state.update {
                it.copy(notice = if (missing) {
                    if (lang == AssistantLanguage.TAMIL) Replies.ttsMissingTamil() else Replies.ttsMissing(lang)
                } else null)
            }
        }
    }

    // ---- listening -----------------------------------------------------------------------------

    /**
     * Opens the microphone for a spoken reply/command right after the assistant has been talking. Waits for the
     * text-to-speech tail to die down, then listens, beeping once the recogniser reports it is really ready.
     */
    private fun listenAfterSpeech(expect: Expect) {
        if (!PermissionKind.MICROPHONE.isGranted(appContext) || !speechIn.isAvailable) {
            if (expect == Expect.COMMAND) fail(Replies.recognizerUnavailable(lang))
            else _state.update { it.copy(phase = Phase.IDLE) } // yes/no buttons remain available
            return
        }
        listenJob?.cancel()
        listenJob = scope.launch {
            delay(AFTER_SPEECH_DELAY_MS)
            // The user may have tapped a button (or cancelled) while we waited.
            if (expect != Expect.COMMAND && _state.value.interaction == null) return@launch
            beginListening(expect, cueWhenReady = true)
        }
    }

    private fun beginListening(expect: Expect, cueWhenReady: Boolean = false) {
        if (!speechIn.isAvailable) { fail(Replies.recognizerUnavailable(lang)); return }
        expecting = expect
        _sessionActive.value = true
        _state.update {
            it.copy(
                phase = Phase.LISTENING, partial = "", error = null,
                transcript = if (expect == Expect.COMMAND) "" else it.transcript,
                response = if (expect == Expect.COMMAND) "" else it.response,
                action = if (expect == Expect.COMMAND) "" else it.action,
                interaction = if (expect == Expect.COMMAND) null else it.interaction,
            )
        }
        speechIn.start(lang, object : SpeechInput.Listener {
            override fun onReady() { haptics.listening(); if (cueWhenReady) cue.play() }
            override fun onLevel(level: Float) { _micLevel.value = level }
            override fun onPartial(text: String) = _state.update { it.copy(partial = text) }
            override fun onResult(text: String) {
                _micLevel.value = 0f
                _state.update { it.copy(partial = "") }
                when (expecting) {
                    Expect.COMMAND -> processCommand(text)
                    Expect.CONFIRM -> handleConfirmAnswer(text)
                    Expect.CHOOSE -> handleChoiceAnswer(text)
                    Expect.ANSWER -> handleAnswer(text)
                }
            }
            override fun onError(code: Int) { _micLevel.value = 0f; handleSpeechError(code) }
        })
    }

    private fun handleSpeechError(code: Int) {
        // The recogniser can still be shutting down from the previous turn: wait and retry without counting an attempt.
        if (code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && busyRetries < 2) {
            busyRetries++
            listenAfterSpeech(expecting)
            return
        }
        if (expecting != Expect.COMMAND && _state.value.interaction != null) { replyUnclear(); return }
        val msg = if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            Replies.nothingHeard(lang) else Replies.speechError(lang, code)
        fail(msg)
    }

    // ---- command pipeline ----------------------------------------------------------------------

    private fun processCommand(text: String) {
        val context = earlier
        // Show (and record in history) everything the user said for this request, not just the last answer.
        val said = (context.map { it.user } + text).joinToString(" → ")
        _state.update { it.copy(phase = Phase.PROCESSING, transcript = said, partial = "", response = "", action = "", error = null, interaction = null) }
        job = scope.launch {
            when (val outcome = gemini.interpret(text, lang, context)) {
                is GeminiOutcome.Failure -> finish(Replies.gemini(lang, outcome.error), "No action taken", success = false)
                is GeminiOutcome.Text ->
                    // The model sometimes asks in plain text instead of calling ask_user.
                    if (outcome.text.endsWith("?")) askFollowUp(text, outcome.text)
                    else finish(outcome.text, "No action taken", success = true)
                is GeminiOutcome.Calls -> {
                    // Only the first call is honoured: one thing at a time, nothing queued behind the user's back.
                    when (val parsed = ActionParser.parse(outcome.calls.first())) {
                        is ParseResult.Valid -> runAction(parsed.action)
                        is ParseResult.Invalid -> finish(Replies.invalidRequest(lang), "No action taken", success = false)
                        is ParseResult.Ask -> askFollowUp(text, parsed.question)
                        is ParseResult.Unsupported -> finish(Replies.unsupported(lang), "No action taken", success = false)
                    }
                }
            }
        }
    }

    // ---- follow-up questions -------------------------------------------------------------------

    private fun askFollowUp(userText: String, question: String) {
        // Bounded, so a confused model can't keep the microphone open forever.
        if (earlier.size >= MAX_FOLLOW_UPS) { finish(Replies.invalidRequest(lang), "No action taken", success = false); return }
        earlier = earlier + Turn(userText, question)
        replyAttempts = 0
        busyRetries = 0
        _state.update {
            it.copy(phase = Phase.SPEAKING, response = question, action = "Waiting for your answer",
                error = null, interaction = Interaction.Answer(question))
        }
        speak(question) { if (_state.value.interaction is Interaction.Answer) listenForReply(Expect.ANSWER) }
    }

    private fun requestAnswer() {
        requestPermission(listOf(PermissionKind.MICROPHONE),
            onGranted = { beginListening(Expect.ANSWER) },
            onDenied = { fail(Replies.permissionDenied(lang, PermissionKind.MICROPHONE.title)) })
    }

    private fun handleAnswer(text: String) {
        if (ReplyParser.isCancel(text)) cancelInteraction() else processCommand(text)
    }

    private suspend fun runAction(action: AssistantAction) = applyResult(executor.execute(action, lang))

    private suspend fun applyResult(result: ExecResult) {
        when (result) {
            is ExecResult.Done -> finish(result.message, result.action, success = true, historyNote = result.historyNote)
            is ExecResult.Failed -> finish(result.message, result.action, success = false)
            is ExecResult.ConfirmCall -> askConfirm(result.target, null)
            is ExecResult.ConfirmMessage -> askConfirm(result.target, result.message)
            is ExecResult.ChooseContact -> askChoose(result.candidates, result.message)
            is ExecResult.NeedPermission -> requestPermission(
                result.kinds,
                onGranted = { job = scope.launch { applyResult(result.retry()) } },
                onDenied = {
                    job = scope.launch {
                        val fallback = result.onDenied
                        if (fallback != null) applyResult(fallback())
                        else finish(Replies.permissionDenied(lang, result.kinds.joinToString { it.title }), "Permission denied", success = false)
                    }
                },
            )
        }
    }

    // ---- confirmation & choice -----------------------------------------------------------------

    private fun askConfirm(target: CallTarget, message: OutgoingMessage?) {
        replyAttempts = 0
        busyRetries = 0
        val prompt = if (message == null) Replies.confirmCall(lang, target) else Replies.confirmMessage(lang, target, message)
        _state.update {
            it.copy(phase = Phase.SPEAKING, response = prompt, action = if (message == null) "Waiting for your confirmation to call" else "Waiting for your confirmation to send",
                error = null, interaction = Interaction.Confirm(target, message))
        }
        speak(prompt) { if (_state.value.interaction is Interaction.Confirm) listenForReply(Expect.CONFIRM) }
    }

    private fun askChoose(candidates: List<ContactCandidate>, message: OutgoingMessage?) {
        replyAttempts = 0
        busyRetries = 0
        val prompt = Replies.chooseContact(lang, candidates)
        _state.update {
            it.copy(phase = Phase.SPEAKING, response = prompt, action = "Which contact?",
                error = null, interaction = Interaction.Choose(candidates, message))
        }
        speak(prompt) { if (_state.value.interaction is Interaction.Choose) listenForReply(Expect.CHOOSE) }
    }

    private fun listenForReply(expect: Expect) {
        listenAfterSpeech(expect)
    }

    private fun handleConfirmAnswer(text: String) {
        when (ReplyParser.yesNo(text)) {
            YesNo.YES -> confirm(true)
            YesNo.NO -> confirm(false)
            YesNo.UNKNOWN -> replyUnclear()
        }
    }

    private fun handleChoiceAnswer(text: String) {
        val c = _state.value.interaction as? Interaction.Choose ?: return
        if (ReplyParser.yesNo(text) == YesNo.NO) { cancelInteraction(); return }
        val idx = ReplyParser.choiceIndex(text, c.candidates)
        if (idx != null) chooseContact(idx) else replyUnclear()
    }

    /** Re-asks a limited number of times, then cancels: a sensitive action never proceeds on silence. */
    private fun replyUnclear() {
        val interaction = _state.value.interaction ?: return
        replyAttempts++
        if (replyAttempts >= MAX_REPLY_ATTEMPTS) {
            speechIn.cancel()
            val message = when (interaction) {
                is Interaction.Confirm -> interaction.message
                is Interaction.Choose -> interaction.message
                is Interaction.Answer, is Interaction.Permission -> null
            }
            if (interaction is Interaction.Answer) finish(Replies.followUpTimedOut(lang), "No action taken", success = false)
            else if (message == null) finish(Replies.confirmTimedOut(lang), "Call cancelled", success = false)
            else finish(Replies.messageTimedOut(lang), "Message not sent", success = false)
            return
        }
        val msg = when (interaction) {
            is Interaction.Choose -> Replies.chooseContact(lang, interaction.candidates)
            is Interaction.Answer -> interaction.question
            else -> Replies.confirmUnclear(lang)
        }
        _state.update { it.copy(phase = Phase.SPEAKING, response = msg) }
        speak(msg) { listenForReply(expecting) }
    }

    // ---- output --------------------------------------------------------------------------------

    private fun fail(message: String) {
        speechIn.cancel()
        earlier = emptyList()
        _state.update { it.copy(phase = Phase.ERROR, error = message, partial = "", interaction = null) }
        _sessionActive.value = false
        if (handsFree) speak(message) {}
        pendingPermission = null
    }

    /** Records the exchange, shows the response, speaks it, then returns to idle. */
    private fun finish(response: String, action: String, success: Boolean, historyNote: String? = null) {
        earlier = emptyList() // the request is complete
        val said = _state.value.transcript
        if (said.isNotBlank()) {
            history.add(HistoryEntry(System.currentTimeMillis(), System.currentTimeMillis(), lang.tag, said, historyNote ?: response, action, success))
        }
        _state.update {
            it.copy(phase = Phase.SPEAKING, response = response, action = action,
                error = if (success) null else response, interaction = null, partial = "")
        }
        speak(response) {
            _state.update { s -> s.copy(phase = if (s.error != null) Phase.ERROR else Phase.IDLE) }
            _sessionActive.value = false
        }
    }

    private fun speak(text: String, then: () -> Unit) {
        if (!speechOut.isLanguageAvailable(lang)) refreshVoiceNotice()
        speechOut.speak(text, lang, then)
    }

    private companion object {
        const val AFTER_SPEECH_DELAY_MS = 450L
        const val MAX_REPLY_ATTEMPTS = 3
        const val MAX_FOLLOW_UPS = 3
    }
}
