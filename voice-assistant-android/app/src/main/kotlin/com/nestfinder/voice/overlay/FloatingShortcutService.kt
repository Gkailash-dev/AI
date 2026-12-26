package com.nestfinder.voice.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.nestfinder.voice.MainActivity
import com.nestfinder.voice.Phase
import com.nestfinder.voice.R
import com.nestfinder.voice.VoiceApp
import com.nestfinder.voice.util.PermissionKind
import com.nestfinder.voice.wake.WakeWordService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

object FloatingState {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()
    internal fun set(v: Boolean) { _running.value = v }
}

/**
 * Optional draggable microphone bubble shown over other apps (needs the "display over other apps" permission).
 * Tap = start a voice command, long-press = hide it. Runs as a foreground service so Android keeps it alive.
 */
class FloatingShortcutService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private var bubble: FrameLayout? = null
    private val background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(COLOR_IDLE) }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { hide(); return START_NOT_STICKY }
        if (!Settings.canDrawOverlays(this)) { hide(); return START_NOT_STICKY }
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            if (bubble == null) addBubble()
            FloatingState.set(true)
            START_NOT_STICKY
        } catch (e: Exception) {
            hide()
            START_NOT_STICKY
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addBubble() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        val size = (56 * density).toInt()
        val view = FrameLayout(this).apply {
            this.background = this@FloatingShortcutService.background
            elevation = 8 * density
            contentDescription = "Voice assistant shortcut"
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_stat_mic)
                setColorFilter(Color.WHITE)
                val pad = (14 * density).toInt()
                setPadding(pad, pad, pad, pad)
            }, FrameLayout.LayoutParams(size, size))
        }
        val params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = (16 * density).toInt(); y = (200 * density).toInt() }

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        val longPress = ViewConfiguration.getLongPressTimeout().toLong()
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false; var downTime = 0L
        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; moved = false; downTime = e.eventTime; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) { params.x = startX + dx.toInt(); params.y = startY + dy.toInt(); windowManager.updateViewLayout(view, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        if (e.eventTime - downTime >= longPress) hide() else onTap()
                    }
                    true
                }
                else -> false
            }
        }
        windowManager.addView(view, params)
        bubble = view

        val engine = (application as VoiceApp).engine
        scope.launch {
            engine.state.collect { s ->
                background.setColor(when (s.phase) {
                    Phase.LISTENING -> COLOR_LISTENING
                    Phase.PROCESSING, Phase.SPEAKING -> COLOR_BUSY
                    Phase.ERROR -> COLOR_ERROR
                    Phase.IDLE -> COLOR_IDLE
                })
            }
        }
    }

    private fun onTap() {
        if (!PermissionKind.MICROPHONE.isGranted(this)) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        try { WakeWordService.startVoiceSession(this) } catch (_: Exception) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun hide() {
        bubble?.let { runCatching { windowManager.removeView(it) } }
        bubble = null
        FloatingState.set(false)
        (application as VoiceApp).settings.setFloatingEnabled(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        bubble?.let { runCatching { windowManager.removeView(it) } }
        bubble = null
        FloatingState.set(false)
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_float_name), NotificationManager.IMPORTANCE_LOW)
                .apply { description = getString(R.string.channel_float_desc) },
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2, Intent(this, FloatingShortcutService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle("Floating shortcut is on")
            .setContentText("Tap the bubble to speak. Long-press it to hide.")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, "Hide", stop)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.nestfinder.voice.STOP_FLOATING"
        private const val CHANNEL_ID = "floating_shortcut"
        private const val NOTIFICATION_ID = 2002
        private const val COLOR_IDLE = 0xFF1F3A5F.toInt()
        private const val COLOR_LISTENING = 0xFFD32F2F.toInt()
        private const val COLOR_BUSY = 0xFFF9A825.toInt()
        private const val COLOR_ERROR = 0xFF6D4C41.toInt()

        fun start(c: Context) { ContextCompat.startForegroundService(c, Intent(c, FloatingShortcutService::class.java)) }
        fun stop(c: Context) { c.startService(Intent(c, FloatingShortcutService::class.java).setAction(ACTION_STOP)) }
    }
}
