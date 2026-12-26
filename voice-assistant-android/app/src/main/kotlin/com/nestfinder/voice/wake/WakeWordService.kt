package com.nestfinder.voice.wake

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.nestfinder.voice.MainActivity
import com.nestfinder.voice.R
import com.nestfinder.voice.VoiceApp
import com.nestfinder.voice.util.PermissionKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface WakeStatus {
    data object Off : WakeStatus
    data object Listening : WakeStatus
    /** A voice interaction triggered by the wake phrase (or the floating shortcut) is in progress. */
    data object Busy : WakeStatus
    data class Error(val message: String) : WakeStatus
}

object WakeServiceState {
    private val _status = MutableStateFlow<WakeStatus>(WakeStatus.Off)
    val status: StateFlow<WakeStatus> = _status.asStateFlow()
    internal fun set(s: WakeStatus) { _status.value = s }
}

/**
 * Microphone foreground service. In wake mode it listens on-device for "Light up", acknowledges it, hands the
 * microphone to the speech recogniser for the command, then resumes listening. The same service also hosts
 * one-shot voice sessions started from the floating shortcut (so the microphone is always used from a
 * foreground service, as Android requires for background audio capture).
 */
class WakeWordService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: VoiceApp
    private lateinit var detector: WakeWordDetector
    private var wakeMode = false
    private var foregroundStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app = application as VoiceApp
        detector = WakeWordDetector(app.wakeModelStore)
        createChannel()
        scope.launch {
            var sawActive = false
            app.engine.sessionActive.collect { active ->
                if (active) { sawActive = true; return@collect }
                if (!sawActive) return@collect
                delay(600) // ignore the brief false->true flicker when one step hands over to the next
                if (!app.engine.sessionActive.value) { sawActive = false; onSessionFinished() }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopEverything(); return START_NOT_STICKY }
            ACTION_START_WAKE -> startWake()
            ACTION_VOICE_SESSION -> startVoiceSession()
            else -> stopSelf()
        }
        return START_NOT_STICKY // never auto-restart: Android forbids starting a mic service from the background
    }

    private fun startWake() {
        if (!enterForeground("Starting…")) return
        if (!PermissionKind.MICROPHONE.isGranted(this)) return fail("Microphone permission is required.")
        if (!app.wakeModelStore.isInstalled()) return fail("Wake-word model not downloaded yet.")
        wakeMode = true
        if (!app.engine.sessionActive.value) resumeDetector()
    }

    private fun startVoiceSession() {
        if (!enterForeground("Listening for your command…")) return
        WakeServiceState.set(WakeStatus.Busy)
        app.engine.startListening()
    }

    private fun resumeDetector() {
        if (!wakeMode) return
        val ok = detector.start(object : WakeWordDetector.Callback {
            override fun onWake() { scope.launch { onWakePhrase() } }
            override fun onError(message: String) { scope.launch { fail(message) } }
        })
        if (ok) {
            WakeServiceState.set(WakeStatus.Listening)
            updateNotification("Say “Light up” to start")
        }
    }

    private fun onWakePhrase() {
        detector.stop() // release the microphone for the speech recogniser
        WakeServiceState.set(WakeStatus.Busy)
        updateNotification("Heard “Light up” — listening…")
        app.engine.startWakeSession()
    }

    private fun onSessionFinished() {
        if (wakeMode) resumeDetector() else stopEverything()
    }

    private fun fail(message: String) {
        detector.stop()
        WakeServiceState.set(WakeStatus.Error(message))
        stopEverything(keepStatus = true)
    }

    private fun stopEverything(keepStatus: Boolean = false) {
        wakeMode = false
        detector.stop()
        if (!keepStatus) WakeServiceState.set(WakeStatus.Off)
        if (foregroundStarted) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foregroundStarted = false
        stopSelf()
    }

    override fun onDestroy() {
        detector.release()
        scope.cancel()
        if (WakeServiceState.status.value !is WakeStatus.Error) WakeServiceState.set(WakeStatus.Off)
        super.onDestroy()
    }

    // ---- notification --------------------------------------------------------------------------

    private fun enterForeground(text: String): Boolean {
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(text), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            foregroundStarted = true
            true
        } catch (e: Exception) {
            // e.g. ForegroundServiceStartNotAllowedException when started from the background without an exemption
            WakeServiceState.set(WakeStatus.Error("Android didn't allow background microphone use here. Open the app and try again."))
            stopSelf()
            false
        }
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle("Hands-free listening")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Stop", stop)
            .build()
    }

    private fun updateNotification(text: String) {
        if (!foregroundStarted) return
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun createChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_wake_name), NotificationManager.IMPORTANCE_LOW)
                .apply { description = getString(R.string.channel_wake_desc) },
        )
    }

    companion object {
        const val ACTION_START_WAKE = "com.nestfinder.voice.START_WAKE"
        const val ACTION_STOP = "com.nestfinder.voice.STOP_WAKE"
        const val ACTION_VOICE_SESSION = "com.nestfinder.voice.VOICE_SESSION"
        private const val CHANNEL_ID = "wake_listening"
        private const val NOTIFICATION_ID = 1001

        private fun intent(c: Context, action: String) = Intent(c, WakeWordService::class.java).setAction(action)

        fun startWake(c: Context) = ContextCompat.startForegroundService(c, intent(c, ACTION_START_WAKE))
        fun startVoiceSession(c: Context) = ContextCompat.startForegroundService(c, intent(c, ACTION_VOICE_SESSION))
        fun stop(c: Context) { c.startService(intent(c, ACTION_STOP)) }
    }
}
