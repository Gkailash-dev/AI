package com.nestfinder.voice.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Runtime permissions the app may ask for, each with a plain-language reason shown before the system prompt. */
enum class PermissionKind(
    val manifestPermission: String,
    val title: String,
    val why: String,
    val minSdk: Int = 1,
) {
    MICROPHONE(Manifest.permission.RECORD_AUDIO, "Microphone",
        "To hear your voice commands and, in hands-free mode, to listen for the wake phrase “Light up”. Audio for the wake phrase is processed on your device only."),
    CAMERA(Manifest.permission.CAMERA, "Camera (flashlight)",
        "To switch the camera flash on and off as a flashlight. The app never takes photos or video."),
    CONTACTS(Manifest.permission.READ_CONTACTS, "Contacts",
        "To find the person you ask to call or message by name. Contacts are read on demand and are not stored or sent anywhere except the name you spoke being matched locally."),
    PHONE(Manifest.permission.CALL_PHONE, "Phone",
        "To place a call after you confirm it. Without it, the dialer opens pre-filled and you press call yourself."),
    SMS(Manifest.permission.SEND_SMS, "SMS",
        "To send a text message after you confirm it. The app cannot read your messages. Without it, your messaging app opens with the text filled in and you press send yourself."),
    NOTIFICATIONS(Manifest.permission.POST_NOTIFICATIONS, "Notifications",
        "To show the ongoing notification required while the microphone is used in the background, reminders, and tap-to-open prompts.", Build.VERSION_CODES.TIRAMISU);

    fun isApplicable() = Build.VERSION.SDK_INT >= minSdk

    fun isGranted(context: Context): Boolean =
        !isApplicable() || ContextCompat.checkSelfPermission(context, manifestPermission) == PackageManager.PERMISSION_GRANTED

    companion object {
        fun missing(context: Context, kinds: Collection<PermissionKind>) = kinds.filter { !it.isGranted(context) }
    }
}
