package com.nestfinder.voice.actions

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** Sends one SMS and waits for the phone's own sent/failed report, so the assistant never claims a send it can't back up. */
class SmsSender(private val context: Context) {
    enum class Result { SENT, FAILED, UNKNOWN }

    val isSupported: Boolean get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    /** Requires SEND_SMS. Call only after the user has confirmed the recipient and text. */
    suspend fun send(number: String, body: String): Result {
        val manager = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(SmsManager::class.java)
            else @Suppress("DEPRECATION") SmsManager.getDefault()) ?: return Result.FAILED

        val action = "${context.packageName}.SMS_SENT.${UUID.randomUUID()}" // unique: a late report can't be mistaken for another message
        val outcome = CompletableDeferred<Result>()
        val parts = manager.divideMessage(body)
        var remaining = parts.size
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (resultCode != Activity.RESULT_OK) outcome.complete(Result.FAILED)
                else if (--remaining == 0) outcome.complete(Result.SENT)
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            val sent = ArrayList(parts.indices.map { n ->
                PendingIntent.getBroadcast(context, n, Intent(action).setPackage(context.packageName),
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE)
            })
            manager.sendMultipartTextMessage(number, null, parts, sent, null)
            return withTimeoutOrNull(REPORT_TIMEOUT_MS) { outcome.await() } ?: Result.UNKNOWN
        } catch (_: SecurityException) {
            return Result.FAILED
        } catch (_: IllegalArgumentException) {
            return Result.FAILED
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    private companion object { const val REPORT_TIMEOUT_MS = 20_000L }
}
