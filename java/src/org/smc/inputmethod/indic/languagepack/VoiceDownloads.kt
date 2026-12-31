package org.smc.inputmethod.indic.languagepack

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.android.inputmethod.latin.R
import org.json.JSONObject
import org.smc.inputmethod.indic.VoiceTyping
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** One app-wide queue for setup, the IME and settings. All UI state is confined to main. */
object VoiceDownloads {
    private const val TAG = "VoiceDownloads"
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private lateinit var app: Context
    private val dm by lazy { app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager }
    private val index by lazy { LanguagePackDownloadManager(app) }
    private val listeners = mutableSetOf<Runnable>()
    // A tap during cold start must not enqueue a second copy of a persisted job.
    private var initialized = false
    private val legacy = mutableSetOf<String>()
    @JvmStatic fun needsReplacement(code: String) = code in legacy && state(code).installed == 0

    // Called on the main thread only after the editor accepted final text.
    @JvmStatic fun onVoiceInserted(code: String) {
        val pack = packCode(code)
        if (legacy.remove(pack)) worker.execute {
            VoiceArchive.retireLegacyPack(File(app.noBackupFilesDir, "voices"), pack)
        }
    }
    private val earlyRequests = mutableSetOf<String>()
    // The main thread owns the map. The single worker owns each DownloadManager ID
    // and all pending files, so cancelling and retrying cannot delete a newer job.
    private class Job {
        @Volatile var cancelled = false
        var id = -1L
    }
    private val jobs = mutableMapOf<String, Job>()
    private val waiting = mutableSetOf<String>()
    private val states = mutableMapOf<String, State>()
    private var catalog = emptyMap<String, Pack>()

    private data class Pack(val code: String, val version: Int, val size: Long, val url: String,
                            val hash: String, val json: String, val asset: String? = null)

    data class State(val installed: Int = 0, val progress: Int? = null, val failed: Boolean = false) {
        val busy get() = progress != null

        fun status(context: Context): String? = when {
            failed -> context.getString(R.string.voice_failed)
            progress == LanguagePackDownloadManager.INSTALLING -> context.getString(R.string.language_pack_installing)
            busy -> context.getString(R.string.language_pack_downloading, progress)
            installed > 0 -> context.getString(R.string.language_pack_status_installed, installed)
            else -> null
        }
    }

    private fun packCode(code: String) = VoiceTyping.forLanguage(code)?.packCode ?: code
    private fun packId(code: String) = requireNotNull(VoiceTyping.forLanguage(code)).packId
    private fun dir(code: String) = File(app.noBackupFilesDir, "voices/${packId(code)}")
    @JvmStatic fun installedDirectory(code: String): File? {
        if (VoiceTyping.forLanguage(code) == null) return null
        val version = state(code).installed
        return if (version > 0) File(dir(code), version.toString()) else null
    }

    private fun pending(code: String) = File(app.noBackupFilesDir, "voice-${packId(code)}.json")

    @JvmStatic fun init(context: Context) {
        if (!VoiceTyping.PREVIEW) return
        app = context.applicationContext
        worker.execute {
            val cached = readCatalog()
            val previous = listOf("en", "hi").filter {
                VoiceArchive.legacyPack(File(app.noBackupFilesDir, "voices"), it) != null
            }
            val initial = mutableMapOf<String, State>()
            val resume = mutableListOf<Pair<Pack, Long>>()
            for (code in VoiceTyping.entries.map { it.packCode }) {
                val version = VoiceArchive.version(dir(code))
                val file = pending(code)
                if (file.exists()) {
                    try {
                        val job = JSONObject(file.readText())
                        val pack = parse(job.getJSONObject("pack"))
                        require(pack.code == code)
                        resume.add(pack to job.getLong("id"))
                        initial[code] = State(version, 0)
                    } catch (e: Exception) {
                        file.delete()
                        initial[code] = State(version, failed = true)
                    }
                } else initial[code] = State(version)
            }
            main.post {
                if (catalog.isEmpty()) catalog = cached
                for ((code, value) in initial) if (code !in states) states[code] = value
                legacy.addAll(previous)
                initialized = true
                for ((pack, id) in resume) {
                    val job = Job().apply { this.id = id }
                    jobs[pack.code] = job
                    worker.execute { poll(pack, job) }
                }
                earlyRequests.toList().forEach { request(it) }
                earlyRequests.clear()
                notifyChanged()
            }
        }
    }

    private fun parse(o: JSONObject, bundled: Boolean = false): Pack {
        val code = o.getString("lang")
        val voice = requireNotNull(VoiceTyping.forLanguage(code))
        require(code == voice.packCode)
        val id = "voice-${voice.packId}"
        require(o.getString("id") == id)
        require(o.getString("format") == voice.format)
        val asset = if (bundled && voice.streaming) "tinyasr/$id.zip" else null
        val url = if (asset != null) "" else o.getString("url")
        if (asset == null) require(url.matches(Regex("https://github[.]com/jishnu7/dictionaries/releases/download/v[0-9]+/$id[.]zip")))
        val hash = o.getString("sha256")
        require(hash.matches(Regex("[0-9a-f]{64}")))
        val version = o.getInt("version")
        val size = o.getLong("size")
        require(version > 0 && size in 1L..300_000_000L)
        return Pack(code, version, size, url, hash, o.toString(), asset)
    }

    private fun readCatalog(): Map<String, Pack> {
        val result = mutableMapOf<String, Pack>()
        fun read(json: String, bundled: Boolean) {
            val voices = JSONObject(json).optJSONArray("voices") ?: return
            for (i in 0 until voices.length()) {
                val pack = runCatching { parse(voices.getJSONObject(i), bundled) }.getOrNull() ?: continue
                result[pack.code] = pack
            }
        }
        try {
            val file = index.indexCacheFile()
            if (file.exists()) read(file.readText(), false)
        } catch (e: Exception) {
            Log.w(TAG, "Cannot read cached voice catalog", e)
        }
        // Only APK assets can supply local archives. The network index cannot select a path.
        if (app.assets.list("tinyasr")?.contains("index.json") == true) {
            app.assets.open("tinyasr/index.json").bufferedReader().use { read(it.readText(), true) }
        }
        return result
    }

    @JvmStatic fun indexFinished(success: Boolean) {
        if (!VoiceTyping.PREVIEW) return
        worker.execute {
            val fresh = if (success) readCatalog() else null
            main.post {
                if (fresh != null) catalog = fresh
                val requests = waiting.toList()
                waiting.clear()
                for (code in requests) begin(code)
                notifyChanged()
            }
        }
    }

    @JvmStatic fun observe(listener: Runnable) { listeners.add(listener) }
    @JvmStatic fun detach(listener: Runnable) { listeners.remove(listener) }
    private fun notifyChanged() = listeners.toList().forEach { it.run() }
    @JvmStatic fun state(code: String) = states[packCode(code)] ?: State()
    fun hasUpdate(code: String) = (catalog[packCode(code)]?.version ?: 0) > state(code).installed

    private fun update(code: String, value: State) {
        states[code] = value
        notifyChanged()
    }

    @JvmStatic fun request(language: String) {
        val code = packCode(language)
        if (VoiceTyping.forLanguage(code) == null || state(code).busy) return
        if (!initialized) {
            earlyRequests.add(code)
            return
        }
        update(code, State(state(code).installed, 0))
        if (catalog.containsKey(code)) begin(code)
        else {
            waiting.add(code)
            index.loadIndex()
        }
    }

    @JvmStatic fun cancel(language: String) {
        val code = packCode(language)
        earlyRequests.remove(code)
        if (waiting.remove(code)) {
            update(code, State(state(code).installed))
            return
        }
        val job = jobs.remove(code) ?: return
        job.cancelled = true
        worker.execute {
            cleanup(code, job)
            // Installation may already have published a verified pack.
            val version = VoiceArchive.version(dir(code))
            main.post {
                if (!state(code).busy && version > state(code).installed) update(code, State(version))
            }
        }
        update(code, State(state(code).installed))
    }

    private fun begin(code: String) {
        val pack = catalog[code]
        if (pack == null || pack.version <= state(code).installed) {
            update(code, State(state(code).installed, failed = pack == null))
            return
        }
        val job = Job()
        jobs[code] = job
        worker.execute {
            if (job.cancelled) return@execute
            try {
                if (pack.asset != null) {
                    progress(code, job, LanguagePackDownloadManager.INSTALLING)
                    app.assets.open(pack.asset).use {
                        VoiceArchive.install(dir(code), pack.version, pack.hash, VoiceArchive.tiny, it) { job.cancelled }
                    }
                    finish(code, job, null)
                    return@execute
                }
                val request = DownloadManager.Request(Uri.parse(pack.url))
                    .setTitle(app.getString(R.string.voice_prompt_title, requireNotNull(VoiceTyping.forLanguage(code)).languageNames()))
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setDestinationInExternalFilesDir(app, "voice-dl", "voice-$code-${System.nanoTime()}.zip")
                job.id = dm.enqueue(request)
                pending(code).writeText(JSONObject().put("id", job.id)
                    .put("pack", JSONObject(pack.json)).toString())
                poll(pack, job)
            } catch (e: Exception) {
                finish(code, job, e)
            }
        }
    }

    private fun poll(pack: Pack, job: Job) {
        if (job.cancelled) return
        val id = job.id
        val code = pack.code
        try {
            val cursor = checkNotNull(dm.query(DownloadManager.Query().setFilterById(id)))
            cursor.use {
                check(it.moveToFirst())
                check(it.getString(it.getColumnIndexOrThrow(DownloadManager.COLUMN_URI)) == pack.url)
                when (it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                    DownloadManager.STATUS_FAILED -> error("Download failed")
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        check(it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)) == pack.size)
                    }
                    else -> {
                        val bytes = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        progress(code, job, (100 * bytes / pack.size).toInt().coerceIn(0, 99))
                        worker.schedule({ poll(pack, job) }, 1, TimeUnit.SECONDS)
                        return
                    }
                }
            }
            if (VoiceArchive.version(dir(code)) < pack.version) {
                progress(code, job, LanguagePackDownloadManager.INSTALLING)
                val names = if (VoiceTyping.forLanguage(code)?.streaming == true) VoiceArchive.tiny else VoiceArchive.koyal
                val uri = checkNotNull(dm.getUriForDownloadedFile(id))
                checkNotNull(app.contentResolver.openInputStream(uri)).use {
                    VoiceArchive.install(dir(code), pack.version, pack.hash, names, it) { job.cancelled }
                }
            }
            finish(code, job, null)
        } catch (e: Exception) {
            finish(code, job, e)
        }
    }

    private fun progress(code: String, job: Job, value: Int) {
        main.post {
            if (jobs[code] === job && state(code).progress != value) update(code, state(code).copy(progress = value))
        }
    }

    private fun cleanup(code: String, job: Job) {
        pending(code).delete()
        if (job.id >= 0) runCatching { dm.remove(job.id) }
        job.id = -1L
    }

    private fun finish(code: String, job: Job, error: Exception?) {
        if (job.cancelled) return
        if (error != null) Log.w(TAG, "Voice pack failed for $code", error)
        cleanup(code, job)
        val version = VoiceArchive.version(dir(code))
        main.post {
            if (jobs[code] !== job) return@post
            jobs.remove(code)
            update(code, State(version, failed = error != null))
        }
    }

    fun remove(language: String) {
        val code = packCode(language)
        if (VoiceTyping.forLanguage(code) == null || state(code).busy) return
        update(code, State(state(code).installed, LanguagePackDownloadManager.INSTALLING))
        worker.execute {
            val removed = dir(code).deleteRecursively()
            val version = VoiceArchive.version(dir(code))
            main.post { update(code, State(version, failed = !removed)) }
        }
    }
}
