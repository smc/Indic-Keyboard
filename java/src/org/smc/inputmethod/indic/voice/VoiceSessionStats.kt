// SPDX-License-Identifier: Apache-2.0
package org.smc.inputmethod.indic.voice

import android.app.ActivityManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import org.json.JSONObject
import org.smc.inputmethod.indic.VoiceTyping
import java.io.File
import java.util.concurrent.Executors

/** A single local snapshot. Never pass editor content, audio, exceptions or package names here. */
class VoiceSessionStats(private val code: String, private val version: Int) {
    enum class Failure {
        MODEL_LOAD_FAILED, MICROPHONE_FAILED, VAD_FAILED, TRANSCRIPTION_FAILED,
        QUEUE_FULL, INSERTION_FAILED, OUT_OF_MEMORY
    }

    // Each counter has one writer. The main thread takes a snapshot even on early cancellation.
    @Volatile @JvmField var speechSamples = 0L
    @Volatile @JvmField var loadMs = -1L
    @Volatile @JvmField var inferenceNs = 0L
    @Volatile @JvmField var captureError = Failure.VAD_FAILED

    fun finish(context: Context, completed: Boolean, inserted: Boolean, error: Failure?) {
        if (code !in VoiceTyping.languages) return
        val snapshot = JSONObject()
            .put("language", code)
            .put("version", version)
            .put("completed", completed)
            .put("inserted", inserted)
            .put("error", error?.name)
            .put("speechMs", speechSamples / 16)
            .put("loadMs", loadMs)
            .put("inferenceMs", if (inferenceNs == 0L) -1L else (inferenceNs + 500000) / 1000000)
        val app = context.applicationContext
        io.execute {
            runCatching {
                val info = ActivityManager.MemoryInfo()
                (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
                snapshot.put("ramMb", info.availMem / 1000000)
                val file = storage(app)
                val out = file.startWrite()
                try {
                    out.write(snapshot.toString().toByteArray())
                    file.finishWrite(out)
                } catch (e: Exception) {
                    file.failWrite(out)
                }
            }
        }
    }

    companion object {
        private val io = Executors.newSingleThreadExecutor()
        private fun storage(context: Context) =
            AtomicFile(File(context.noBackupFilesDir, "last-voice-session.json"))

        fun read(context: Context, callback: (JSONObject?) -> Unit) {
            val app = context.applicationContext
            io.execute {
                val snapshot = runCatching {
                    JSONObject(String(storage(app).readFully(), Charsets.UTF_8))
                }.getOrNull()
                Handler(Looper.getMainLooper()).post { callback(snapshot) }
            }
        }
    }
}
