package com.mo.videodl

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class HistoryItem(val name: String, val uri: String, val mime: String, val time: Long)

enum class Fmt(val label: String, val isAudio: Boolean) {
    MP4("MP4 فيديو", false),
    MP3("MP3 صوت", true),
    M4A("M4A صوت", true)
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val processId = "download-task"
    private var cancelled = false
    private var lastPreviewLink = ""

    // اختيارات التحميل
    var url by mutableStateOf("")
    var format by mutableStateOf(
        try {
            Fmt.valueOf(prefs.getString("format", "MP4") ?: "MP4")
        } catch (e: Exception) {
            Fmt.MP4
        }
    )
    var height by mutableStateOf(prefs.getInt("height", 1080))
    var kbps by mutableStateOf(prefs.getInt("kbps", 320))
    var embed by mutableStateOf(prefs.getBoolean("embed", true))
    var playlist by mutableStateOf(false)

    // إعدادات المحرك
    var autoUpdate by mutableStateOf(prefs.getBoolean("auto", true))
    var nightly by mutableStateOf(prefs.getBoolean("nightly", true))
    var engineVersion by mutableStateOf("")

    // الحالة
    var ready by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var progress by mutableStateOf(0f)
    var queueText by mutableStateOf("")
    var status by mutableStateOf("جاري تجهيز التطبيق (أول مرة بياخد شوية وقت)...")

    // معاينة الفيديو
    var previewTitle by mutableStateOf("")
    var previewMeta by mutableStateOf("")
    var previewThumb by mutableStateOf<ImageBitmap?>(null)
    var previewLoading by mutableStateOf(false)

    val history = mutableStateListOf<HistoryItem>()

    init {
        loadHistory()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                engineVersion = readVersion()
                ready = true
                status = "جاهز. الصق اللينك واختار الصيغة."
            } catch (e: Exception) {
                status = "فشل تجهيز التطبيق: " + cleanError(e)
                return@launch
            }
            val halfDay = 12L * 60 * 60 * 1000
            if (autoUpdate && System.currentTimeMillis() - prefs.getLong("lastUpdate", 0L) > halfDay) {
                busy = true
                status = "جاري تحديث المحرك تلقائياً..."
                try {
                    doEngineUpdate()
                    status = "جاهز. المحرك اتحدّث ✅"
                } catch (e: Exception) {
                    status = "جاهز. (تعذر تحديث المحرك تلقائياً)"
                } finally {
                    busy = false
                }
            }
        }
    }

    // ---------- الإعدادات ----------
    // ملاحظة: @JvmName عشان ما يحصلش تعارض مع دوال set التلقائية للمتغيرات

    @JvmName("applyFormat")
    fun setFormat(f: Fmt) {
        format = f
        prefs.edit().putString("format", f.name).apply()
    }

    @JvmName("applyHeight")
    fun setHeight(h: Int) {
        height = h
        prefs.edit().putInt("height", h).apply()
    }

    @JvmName("applyKbps")
    fun setKbps(k: Int) {
        kbps = k
        prefs.edit().putInt("kbps", k).apply()
    }

    @JvmName("applyEmbed")
    fun setEmbed(v: Boolean) {
        embed = v
        prefs.edit().putBoolean("embed", v).apply()
    }

    @JvmName("applyAutoUpdate")
    fun setAutoUpdate(v: Boolean) {
        autoUpdate = v
        prefs.edit().putBoolean("auto", v).apply()
    }

    @JvmName("applyNightly")
    fun setNightly(v: Boolean) {
        nightly = v
        prefs.edit().putBoolean("nightly", v).apply()
    }

    // ---------- معاينة الفيديو ----------

    fun loadPreview() {
        if (!ready || busy) return
        val links = extractLinks(url)
        if (links.size != 1) {
            lastPreviewLink = ""
            previewTitle = ""
            previewMeta = ""
            previewThumb = null
            previewLoading = false
            return
        }
        val link = links[0]
        if (link == lastPreviewLink) return
        lastPreviewLink = link
        previewLoading = true
        previewTitle = ""
        previewMeta = ""
        previewThumb = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val info = YoutubeDL.getInstance().getInfo(link)
                if (lastPreviewLink != link) return@launch
                previewTitle = info.title ?: ""
                val uploader = prop(info, "uploader") as? String
                val dur = (prop(info, "duration") as? Number)?.toLong() ?: 0L
                val parts = ArrayList<String>()
                if (!uploader.isNullOrBlank()) parts.add(uploader)
                if (dur > 0) parts.add(formatDuration(dur))
                previewMeta = parts.joinToString(" • ")
                val thumbUrl = prop(info, "thumbnail") as? String
                if (!thumbUrl.isNullOrBlank()) {
                    val bmp = loadBitmap(thumbUrl)
                    if (lastPreviewLink == link) previewThumb = bmp
                }
            } catch (e: Exception) {
                // مش مشكلة لو المعاينة فشلت
            } finally {
                previewLoading = false
            }
        }
    }

    // ---------- التحميل ----------

    fun download() {
        val links = extractLinks(url)
        if (links.isEmpty()) {
            status = "الصق لينك صحيح الأول (لازم يبدأ بـ http)"
            return
        }
        if (!ready || busy) return

        val ctx = getApplication<Application>()
        busy = true
        cancelled = false
        progress = 0f
        queueText = ""
        DownloadService.start(ctx)

        viewModelScope.launch(Dispatchers.IO) {
            var saved = 0
            var lastError: String? = null
            try {
                for ((index, link) in links.withIndex()) {
                    if (cancelled) break
                    queueText = if (links.size > 1) "(${index + 1} من ${links.size}) " else ""
                    progress = 0f
                    try {
                        saved += downloadOne(ctx, link)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (cancelled) break
                        lastError = cleanError(e)
                    }
                }
                status = when {
                    cancelled -> "اتلغى"
                    saved > 0 && lastError == null -> "تم التحميل ✅ ($saved ملف) — شوفه من تبويب السجل"
                    saved > 0 -> "تم تحميل $saved ملف، وفيه لينكات فشلت: $lastError"
                    else -> "حصل خطأ: " + (lastError ?: "غير معروف")
                }
                if (saved > 0) progress = 1f
            } finally {
                busy = false
                queueText = ""
                DownloadService.stop(ctx)
                if (!cancelled) DownloadService.done(ctx, status)
            }
        }
    }

    fun cancel() {
        cancelled = true
        try {
            YoutubeDL.getInstance().destroyProcessById(processId)
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun downloadOne(ctx: Context, link: String): Int {
        val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val tmp = File(base, "tmp/" + System.nanoTime()).apply { mkdirs() }
        try {
            val withEmbed = embed && format.isAudio
            status = "جاري التحميل..."
            try {
                runYtdl(ctx, link, tmp, withEmbed)
            } catch (e: Exception) {
                if (cancelled || !withEmbed) throw e
                tmp.listFiles()?.forEach { it.deleteRecursively() }
                progress = 0f
                status = "بحاول تاني من غير الغلاف..."
                runYtdl(ctx, link, tmp, false)
            }

            status = "جاري الحفظ في التنزيلات..."
            val okExt = setOf("mp4", "mp3", "m4a", "webm", "mkv", "opus")
            var files = tmp.listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in okExt }
                .orEmpty()
                .sortedBy { it.name }
            if (!playlist && files.size > 1) {
                files = listOf(files.maxByOrNull { it.length() }!!)
            }
            if (files.isEmpty()) throw IllegalStateException("التحميل خلص بس مفيش ملف ناتج")

            for (f in files) {
                val uri = saveToDownloads(ctx, f)
                history.add(0, HistoryItem(f.name, uri.toString(), mimeOf(f), System.currentTimeMillis()))
            }
            saveHistory()
            return files.size
        } finally {
            tmp.deleteRecursively()
        }
    }

    private fun runYtdl(ctx: Context, link: String, tmp: File, withEmbed: Boolean) {
        val req = YoutubeDLRequest(link)
        req.addOption("--no-mtime")
        if (playlist) {
            req.addOption("--yes-playlist")
            req.addOption("--playlist-end", "100")
            req.addOption("-o", tmp.absolutePath + "/%(playlist_index)s - %(title).90s.%(ext)s")
        } else {
            req.addOption("--no-playlist")
            req.addOption("-o", tmp.absolutePath + "/%(title).100s.%(ext)s")
        }

        when (format) {
            Fmt.MP3 -> {
                req.addOption("-x")
                req.addOption("--audio-format", "mp3")
                req.addOption("--audio-quality", "${kbps}K")
            }
            Fmt.M4A -> {
                req.addOption("-f", "ba[ext=m4a]/ba/b")
                req.addOption("-x")
                req.addOption("--audio-format", "m4a")
            }
            Fmt.MP4 -> {
                val h = height
                req.addOption(
                    "-f",
                    "bv*[height<=$h][vcodec^=avc1]+ba[ext=m4a]/bv*[height<=$h]+ba/b[height<=$h]/b"
                )
                req.addOption("--merge-output-format", "mp4")
            }
        }

        if (withEmbed) {
            req.addOption("--embed-metadata")
            req.addOption("--embed-thumbnail")
            req.addOption("--convert-thumbnails", "jpg")
        }

        var lastPct = -1
        YoutubeDL.getInstance().execute(req, processId) { p, _, _ ->
            progress = (p / 100f).coerceIn(0f, 1f)
            val pct = p.toInt()
            if (pct >= 0 && pct != lastPct) {
                lastPct = pct
                DownloadService.update(ctx, queueText + "جاري التحميل", pct)
            }
        }
    }

    // ---------- المحرك ----------

    fun updateEngineNow() {
        if (!ready || busy) return
        busy = true
        status = "جاري تحديث المحرك..."
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val r = doEngineUpdate()
                status = if (r.contains("ALREADY", ignoreCase = true)) {
                    "المحرك محدّث بالفعل ✅"
                } else {
                    "تم تحديث المحرك ✅"
                }
            } catch (e: Exception) {
                status = "فشل التحديث: " + cleanError(e)
            } finally {
                busy = false
            }
        }
    }

    private fun doEngineUpdate(): String {
        val ctx = getApplication<Application>()
        val ytdl = YoutubeDL.getInstance()
        var result: Any? = null
        var done = false

        if (nightly) {
            val channel = findChannel("NIGHTLY")
            val m = ytdl.javaClass.methods.firstOrNull {
                it.name == "updateYoutubeDL" && it.parameterTypes.size == 2
            }
            if (channel != null && m != null) {
                try {
                    result = m.invoke(ytdl, ctx, channel)
                    done = true
                } catch (e: InvocationTargetException) {
                    throw (e.targetException as? Exception) ?: e
                }
            }
        }
        if (!done) {
            result = ytdl.updateYoutubeDL(ctx)
        }
        prefs.edit().putLong("lastUpdate", System.currentTimeMillis()).apply()
        engineVersion = readVersion()
        return result?.toString() ?: ""
    }

    private fun findChannel(name: String): Any? {
        return try {
            val cls = Class.forName("com.yausername.youtubedl_android.YoutubeDL\$UpdateChannel")
            fun matches(s: String) = s.removePrefix("get").replace("_", "").equals(name, ignoreCase = true)
            cls.fields.firstOrNull { matches(it.name) && java.lang.reflect.Modifier.isStatic(it.modifiers) }?.get(null)
                ?: cls.declaredClasses.firstOrNull { matches(it.simpleName) }?.getField("INSTANCE")?.get(null)
                ?: cls.getField("Companion").get(null).let { comp ->
                    comp.javaClass.methods.firstOrNull { matches(it.name) && it.parameterTypes.isEmpty() }?.invoke(comp)
                }
        } catch (e: Throwable) {
            null
        }
    }

    private fun readVersion(): String {
        return try {
            val y = YoutubeDL.getInstance()
            val m = y.javaClass.methods.firstOrNull { it.name == "version" && it.parameterTypes.size == 1 }
            m?.invoke(y, getApplication<Application>())?.toString() ?: ""
        } catch (e: Throwable) {
            ""
        }
    }

    // ---------- السجل ----------

    fun removeHistory(item: HistoryItem, deleteFile: Boolean) {
        if (deleteFile) {
            try {
                getApplication<Application>().contentResolver.delete(Uri.parse(item.uri), null, null)
            } catch (e: Exception) {
                // ignore
            }
        }
        history.remove(item)
        saveHistory()
    }

    private fun loadHistory() {
        try {
            val arr = JSONArray(prefs.getString("history", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                history.add(HistoryItem(o.getString("n"), o.getString("u"), o.getString("m"), o.getLong("t")))
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun saveHistory() {
        val arr = JSONArray()
        history.take(200).forEach {
            arr.put(JSONObject().put("n", it.name).put("u", it.uri).put("m", it.mime).put("t", it.time))
        }
        prefs.edit().putString("history", arr.toString()).apply()
    }

    // ---------- أدوات ----------

    private fun extractLinks(text: String): List<String> =
        Regex("https?://\\S+").findAll(text).map { it.value.trimEnd(',', ')') }.distinct().toList()

    private fun prop(o: Any, name: String): Any? = try {
        o.javaClass.getMethod("get" + name.replaceFirstChar { it.uppercase() }).invoke(o)
    } catch (e: Exception) {
        null
    }

    private fun formatDuration(s: Long): String {
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
        else String.format(Locale.US, "%d:%02d", m, sec)
    }

    private fun loadBitmap(u: String): ImageBitmap? {
        return try {
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.inputStream.use { s ->
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeStream(s, null, opts)?.asImageBitmap()
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun mimeOf(f: File): String = when (f.extension.lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "opus" -> "audio/ogg"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        else -> "application/octet-stream"
    }

    private fun saveToDownloads(ctx: Context, f: File): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, f.name)
            put(MediaStore.Downloads.MIME_TYPE, mimeOf(f))
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VideoDownloader")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("معرفتش أنشئ الملف في التنزيلات")
        val stream = resolver.openOutputStream(uri)
            ?: throw IOException("معرفتش أفتح الملف للكتابة")
        stream.use { out -> f.inputStream().use { it.copyTo(out) } }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }

    private fun cleanError(e: Exception): String {
        val m = e.message ?: return "خطأ غير معروف"
        return m.lines().lastOrNull { it.contains("ERROR") } ?: m.takeLast(300)
    }
}
