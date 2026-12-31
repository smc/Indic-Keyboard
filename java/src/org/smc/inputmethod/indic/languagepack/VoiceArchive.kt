package org.smc.inputmethod.indic.languagepack

import java.io.File
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Only expected runtime files can be published. The last good version survives failed updates. */
internal object VoiceArchive {
    val tiny = setOf("model.tzf", "vad.onnx")
    val koyal = setOf("encoder-model.int8.onnx", "decoder_joint-model.int8.onnx",
        "config.json", "vocab.txt")

    // Beta 1 stored each pack under its language. Never remove unrelated versions or files.
    fun legacyPack(root: File, code: String): File? {
        val marker = when (code) {
            "en" -> "encoder.ort"
            "hi" -> "encoder-model.int8.onnx"
            else -> return null
        }
        val old = File(root, "$code/1")
        return old.takeIf { File(it, marker).isFile }
    }

    fun retireLegacyPack(root: File, code: String) {
        val old = legacyPack(root, code) ?: return
        val current = File(root, "tiny-$code")
        val installed = File(current, version(current).toString())
        if (tiny.all { File(installed, it).length() > 0 }) old.deleteRecursively()
    }

    fun version(dir: File): Int = dir.listFiles()?.mapNotNull {
        if (it.isDirectory) it.name.toIntOrNull() else null
    }?.maxOrNull() ?: 0

    @JvmOverloads
    fun install(dir: File, version: Int, expectedHash: String, names: Set<String>,
                source: InputStream, cancelled: () -> Boolean = { false }) {
        fun checkActive() {
            if (cancelled()) throw java.util.concurrent.CancellationException()
        }
        checkActive()
        require(version > VoiceArchive.version(dir))
        val stage = File(dir, "staging")
        stage.deleteRecursively()
        check(stage.mkdirs())
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = DigestInputStream(source.buffered(128 * 1024), digest)
            val remaining = (names + "NOTICE.txt").toMutableSet()
            val buffer = ByteArray(128 * 1024)
            var budget = 300_000_000L
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(remaining.remove(entry.name) && !entry.isDirectory)
                    val dest = File(stage, entry.name)
                    dest.outputStream().use { out ->
                        while (true) {
                            checkActive()
                            val n = zip.read(buffer)
                            if (n < 0) break
                            budget -= n
                            require(budget >= 0)
                            out.write(buffer, 0, n)
                        }
                    }
                    require(dest.length() > 0)
                }
                // The central directory and trailing bytes are also covered by the ZIP digest.
                while (input.read(buffer) != -1) checkActive()
            }
            require(remaining.isEmpty())
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            require(actual == expectedHash) { "Voice archive checksum mismatch" }
            val target = File(dir, version.toString())
            checkActive()
            check(stage.renameTo(target))
            dir.listFiles()?.filter { it != target }?.forEach { it.deleteRecursively() }
        } finally {
            stage.deleteRecursively()
        }
    }
}
