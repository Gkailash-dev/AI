package com.nestfinder.voice.wake

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

sealed interface ModelStatus {
    data object Missing : ModelStatus
    data class Downloading(val percent: Int) : ModelStatus
    data object Ready : ModelStatus
    data class Failed(val message: String) : ModelStatus
}

/**
 * Manages the small offline Vosk English model (~40 MB) used for on-device wake-phrase detection.
 * It is downloaded once over HTTPS and then everything runs locally: wake-word audio never leaves the phone.
 */
class WakeModelStore(private val context: Context, private val scope: CoroutineScope) {
    private val root = File(context.filesDir, "wake")
    private val modelDir = File(root, MODEL_NAME)

    private val _status = MutableStateFlow<ModelStatus>(if (isInstalled()) ModelStatus.Ready else ModelStatus.Missing)
    val status: StateFlow<ModelStatus> = _status.asStateFlow()

    fun modelPath(): String = modelDir.absolutePath

    fun isInstalled(): Boolean = File(modelDir, "am/final.mdl").exists() && File(modelDir, "conf/model.conf").exists()

    private fun bundledAvailable(): Boolean =
        context.assets.list("models/$MODEL_NAME")?.isNotEmpty() == true

    init {
        // Model shipped inside the APK: copy it to private storage once (Vosk needs real files).
        if (!isInstalled() && bundledAvailable()) installBundled()
    }

    private fun installBundled() {
        _status.value = ModelStatus.Downloading(0)
        scope.launch(Dispatchers.IO) {
            val staging = File(root, ".staging")
            try {
                root.mkdirs()
                staging.deleteRecursively()
                copyAsset("models/$MODEL_NAME", File(staging, MODEL_NAME))
                if (!File(staging, "$MODEL_NAME/am/final.mdl").exists()) throw IOException("Bundled model is incomplete")
                modelDir.deleteRecursively()
                if (!File(staging, MODEL_NAME).renameTo(modelDir)) throw IOException("Could not install the model")
                _status.value = ModelStatus.Ready
            } catch (e: Exception) {
                modelDir.deleteRecursively()
                _status.value = ModelStatus.Failed(e.message ?: "Could not install the bundled model")
            } finally {
                staging.deleteRecursively()
            }
        }
    }

    private fun copyAsset(path: String, dest: File) {
        val children = context.assets.list(path)
        if (children.isNullOrEmpty()) {
            dest.parentFile?.mkdirs()
            context.assets.open(path).use { input -> dest.outputStream().use { input.copyTo(it) } }
        } else {
            dest.mkdirs()
            children.forEach { copyAsset("$path/$it", File(dest, it)) }
        }
    }

    fun download() {
        if (_status.value is ModelStatus.Downloading || isInstalled()) return
        if (bundledAvailable()) { installBundled(); return }
        _status.value = ModelStatus.Downloading(0)
        scope.launch(Dispatchers.IO) {
            val zip = File(context.cacheDir, "$MODEL_NAME.zip")
            val staging = File(root, ".staging")
            try {
                root.mkdirs()
                downloadTo(zip)
                staging.deleteRecursively()
                staging.mkdirs()
                unzipSafely(zip, staging)
                val extracted = File(staging, MODEL_NAME)
                if (!File(extracted, "am/final.mdl").exists()) throw IOException("Downloaded model is incomplete")
                modelDir.deleteRecursively()
                if (!extracted.renameTo(modelDir)) throw IOException("Could not install the model")
                _status.value = ModelStatus.Ready
            } catch (e: Exception) {
                modelDir.deleteRecursively()
                _status.value = ModelStatus.Failed(
                    when (e) {
                        is java.net.UnknownHostException, is java.net.SocketException, is java.net.SocketTimeoutException ->
                            "No internet connection. Connect and try again."
                        else -> e.message ?: "Download failed"
                    },
                )
            } finally {
                zip.delete()
                staging.deleteRecursively()
            }
        }
    }

    fun delete() {
        modelDir.deleteRecursively()
        _status.value = ModelStatus.Missing
    }

    private fun downloadTo(target: File) {
        val conn = URL(MODEL_URL).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            if (conn.responseCode != 200) throw IOException("Download failed (HTTP ${conn.responseCode})")
            val total = conn.contentLengthLong
            var done = 0L
            conn.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done > MAX_BYTES) throw IOException("Download is larger than expected")
                        if (total > 0) _status.value = ModelStatus.Downloading((done * 100 / total).toInt().coerceIn(0, 99))
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Extracts [zip] into [dest], rejecting path traversal ("zip-slip") and oversized archives. */
    private fun unzipSafely(zip: File, dest: File) {
        val base = dest.canonicalFile
        var written = 0L
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                val target = File(base, entry.name).canonicalFile
                if (!target.path.startsWith(base.path + File.separator)) throw IOException("Unsafe path in archive")
                if (entry.isDirectory) { target.mkdirs(); continue }
                target.parentFile?.mkdirs()
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = zin.read(buf)
                        if (n < 0) break
                        written += n
                        if (written > MAX_UNZIPPED_BYTES) throw IOException("Archive is larger than expected")
                        out.write(buf, 0, n)
                    }
                }
            }
        }
    }

    companion object {
        const val MODEL_NAME = "vosk-model-small-en-us-0.15"
        const val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
        private const val MAX_BYTES = 150L * 1024 * 1024
        private const val MAX_UNZIPPED_BYTES = 300L * 1024 * 1024
    }
}
