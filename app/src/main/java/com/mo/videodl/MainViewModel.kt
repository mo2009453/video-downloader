package com.mo.videodl

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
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

data class QualityOpt(val height: Int, val label: String)

enum class Fmt(val label: String, val isAudio: Boolean) {
    MP4("MP4 فيديو", false),
    MP3("MP3 صوت", true),
    M4A("M4A صوت", true),
    SUBS("ترجمة بس", false)
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val processId = "download-task"
    private var cancelled = false
    private var lastPreviewLink = ""
    private var dismissedClip = ""
    private var activeSection: String? = null
    private var aria2Ready = false

    // ===== اختيارات التحميل =====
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
    var subs by mutableStateOf(prefs.getBoolean("subs", false))
    var subLang by mutableStateOf(prefs.getString("subLang", "ar,en") ?: "ar,en")
    var subEmbed by mutableStateOf(prefs.getBoolean("subEmbed", true))
    var clipEnabled by mutableStateOf(false)
    var clipFrom by mutableStateOf("")
    var clipTo by mutableStateOf("")
    var sponsorBlock by mutableStateOf(prefs.getBoolean("sb", false))

    // ===== إعدادات عامة =====
    var autoUpdate by mutableStateOf(prefs.getBoolean("auto", true))
    var nightly by mutableStateOf(prefs.getBoolean("nightly", true))
    var wifiOnly by mutableStateOf(prefs.getBoolean("wifi", false))
    var fastDownload by mutableStateOf(prefs.getBoolean("fast", false))
    var nameStyle by mutableStateOf(prefs.getInt("nameStyle", 0))
    var folderName by mutableStateOf(prefs.getString("folder", "VideoDownloader") ?: "VideoDownloader")
    var saveTree by mutableStateOf(prefs.getString("tree", "") ?: "")
    var hasCookies by mutableStateOf(false)
    var engineVersion by mutableStateOf("")

    // ===== الحالة =====
    var ready by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var progress by mutableStateOf(0f)
    var speedText by mutableStateOf("")
    var etaText by mutableStateOf("")
    var queueText by mutableStateOf("")
    var status by mutableStateOf("جاري تجهيز التطبيق (أول مرة بياخد شوية وقت)...")

    // ===== معاينة الفيديو =====
    var previewTitle by mutableStateOf("")
    var previewMeta by mutableStateOf("")
    var previewThumb by mutableStateOf<ImageBitmap?>(null)
    var previewLoading by mutableStateOf(false)
    var qualities by mutableStateOf<List<QualityOpt>>(emptyList())

    // ===== اقتراحات وتحديثات =====
    var clipSuggestion by mutableStateOf("")
    var updateUrl by mutableStateOf("")
    var updateStatus by mutableStateOf("")

    val history = mutableStateListOf<HistoryItem>()
    val pending = mutableStateListOf<String>()

    init {
        loadHistory()
        loadPending()
        hasCookies = cookiesFile().length() > 0
        viewModelScope.launch(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                aria2Ready = try {
                    val c = Class.forName("com.yausername.aria2c.Aria2c")
                    val inst = c.getMethod("getInstance").invoke(null)
                    inst!!.javaClass.methods.first { it.name == "init" && it.parameterTypes.size == 1 }
                        .invoke(inst, app)
                    true
                } catch (e: Throwable) {
                    false
                }
                engineVersion = readVersion()
                ready = true
                status = "جاهز. الصق اللينك واختار الصيغة."
            } catch (e: Exception) {
                status = "فشل تجهيز التطبيق: " + cleanError(e)
                return@launch
            }
            checkAppUpdate(true)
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

    // ---------- حفظ الإعدادات ----------

    fun persist(key: String, value: Any) {
        val e = prefs.edit()
        when (value) {
            is Boolean -> e.putBoolean(key, value)
            is Int -> e.putInt(key, value)
            is Long -> e.putLong(key, value)
            is String -> e.putString(key, value)
        }
        e.apply()
    }

    fun pickFormat(f: Fmt) {
        format = f
        persist("format", f.name)
    }

    fun pickHeight(h: Int) {
        height = h
        persist("height", h)
    }

    fun pickKbps(k: Int) {
        kbps = k
        persist("kbps", k)
    }

    fun appVersion(): Int = currentVersionCode()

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
            qualities = emptyList()
            return
        }
        val link = links[0]
        if (link == lastPreviewLink) return
        lastPreviewLink = link
        previewLoading = true
        previewTitle = ""
        previewMeta = ""
        previewThumb = null
        qualities = emptyList()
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
                try {
                    qualities = buildQualities(info)
                } catch (e: Exception) {
                    qualities = emptyList()
                }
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

    private fun buildQualities(info: Any): List<QualityOpt> {
        val formats = (prop(info, "formats") as? List<*>) ?: return emptyList()
        var bestAudio = 0L
        val videoSize = HashMap<Int, Long>()
        for (f in formats) {
            if (f == null) continue
            val vcodec = (prop(f, "vcodec") as? String) ?: ""
            val acodec = (prop(f, "acodec") as? String) ?: ""
            val size = numProp(f, "fileSize", "filesize", "fileSizeApproximate", "filesizeApprox")
            val h = numProp(f, "height").toInt()
            if (vcodec == "none") {
                if (acodec != "none" && size > bestAudio) bestAudio = size
            } else if (h > 0) {
                videoSize[h] = maxOf(videoSize[h] ?: 0L, size)
            }
        }
        return videoSize.keys.sorted().map { h ->
            val total = (videoSize[h] ?: 0L) + bestAudio
            QualityOpt(h, if (total > 0) "${h}p • ${formatSize(total)}" else "${h}p")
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
        if (wifiOnly && !onWifi(ctx)) {
            status = "إعداد 'واي فاي بس' شغال، وانت مش متصل بواي فاي"
            return
        }
        val useClip = clipEnabled && format != Fmt.SUBS
        activeSection = null
        if (useClip) {
            if (links.size > 1 || playlist) {
                status = "القص بيشتغل مع فيديو واحد بس (من غير قائمة تشغيل)"
                return
            }
            val s = buildSection()
            if (s == null) {
                status = "وقت القص غلط. اكتبه زي 1:30 أو 01:02:30"
                return
            }
            activeSection = s
        }

        busy = true
        cancelled = false
        progress = 0f
        speedText = ""
        etaText = ""
        queueText = ""
        pending.clear()
        pending.addAll(links)
        savePending()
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
                    pending.remove(link)
                    savePending()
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
                speedText = ""
                etaText = ""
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

    private fun buildSection(): String? {
        val re = Regex("^\\d{1,2}(:\\d{1,2}){0,2}$")
        val from = clipFrom.trim().ifEmpty { "0" }
        val to = clipTo.trim().ifEmpty { "inf" }
        if (!re.matches(from)) return null
        if (to != "inf" && !re.matches(to)) return null
        return "*" + from + "-" + to
    }

    private fun downloadOne(ctx: Context, link: String): Int {
        val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val tmp = File(base, "tmp/" + System.nanoTime()).apply { mkdirs() }
        try {
            val withEmbed = embed && format.isAudio
            status = "جاري التحميل..."
            try {
                runWithRetry(ctx, link, tmp, withEmbed)
            } catch (e: Exception) {
                if (cancelled || !withEmbed) throw e
                tmp.listFiles()?.forEach { it.deleteRecursively() }
                progress = 0f
                status = "بحاول تاني من غير الغلاف..."
                runWithRetry(ctx, link, tmp, false)
            }

            status = "جاري الحفظ..."
            val mediaExt = setOf("mp4", "mp3", "m4a", "webm", "mkv", "opus")
            val subExt = setOf("srt", "vtt")
            val all = tmp.listFiles()?.filter { it.isFile }.orEmpty()
            var media = all.filter { it.extension.lowercase() in mediaExt }.sortedBy { it.name }
            val subFiles = all.filter { it.extension.lowercase() in subExt }.sortedBy { it.name }
            if (!playlist && media.size > 1) {
                media = listOf(media.maxByOrNull { it.length() }!!)
            }
            val toSave = media + subFiles
            if (toSave.isEmpty()) {
                if (format == Fmt.SUBS) throw IllegalStateException("مفيش ترجمة متاحة باللغة المختارة للفيديو ده")
                throw IllegalStateException("التحميل خلص بس مفيش ملف ناتج")
            }

            for (f in toSave) {
                val uri = saveFile(ctx, f)
                history.add(0, HistoryItem(f.name, uri.toString(), mimeOf(f), System.currentTimeMillis()))
            }
            saveHistory()
            return toSave.size
        } finally {
            tmp.deleteRecursively()
        }
    }

    private fun runWithRetry(ctx: Context, link: String, tmp: File, withEmbed: Boolean) {
        var attempt = 0
        while (true) {
            try {
                runYtdl(ctx, link, tmp, withEmbed)
                return
            } catch (e: Exception) {
                attempt++
                if (cancelled || attempt >= 3 || !looksLikeNetworkError(e)) throw e
                status = "النت قطع، بحاول تاني ($attempt من 2)..."
                Thread.sleep(3000)
            }
        }
    }

    private fun looksLikeNetworkError(e: Exception): Boolean {
        val m = (e.message ?: "").lowercase()
        if (m.contains("403") || m.contains("forbidden")) return false
        val keys = listOf(
            "timed out", "timeout", "connection", "reset by peer",
            "temporary failure", "network is unreachable", "incomplete read"
        )
        return keys.any { m.contains(it) }
    }

    private fun runYtdl(ctx: Context, link: String, tmp: File, withEmbed: Boolean) {
        speedText = ""
        etaText = ""
        val req = YoutubeDLRequest(link)
        req.addOption("--no-mtime")
        req.addOption("--continue")
        req.addOption("--retries", "10")
        req.addOption("--fragment-retries", "10")
        req.addOption("--socket-timeout", "20")

        val nameTpl = when (nameStyle) {
            1 -> "%(uploader).40s - %(title).90s"
            2 -> "%(title).90s [%(id)s]"
            else -> "%(title).100s"
        }
        if (playlist) {
            req.addOption("--yes-playlist")
            req.addOption("--playlist-end", "100")
            req.addOption("-o", tmp.absolutePath + "/%(playlist_index)s - " + nameTpl + ".%(ext)s")
        } else {
            req.addOption("--no-playlist")
            req.addOption("-o", tmp.absolutePath + "/" + nameTpl + ".%(ext)s")
        }

        if (hasCookies) {
            req.addOption("--cookies", cookiesFile().absolutePath)
        }
        if (fastDownload && aria2Ready) {
            req.addOption("--downloader", "libaria2c.so")
            req.addOption("--external-downloader-args", "aria2c:--summary-interval=1 -x 16 -s 16 -k 1M")
        }
        if (sponsorBlock && format != Fmt.SUBS) {
            req.addOption("--sponsorblock-remove", "sponsor,selfpromo,interaction,intro,outro")
        }
        val section = activeSection
        if (section != null) {
            req.addOption("--download-sections", section)
            req.addOption("--force-keyframes-at-cuts")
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
            Fmt.SUBS -> {
                req.addOption("--skip-download")
                req.addOption("--write-subs")
                req.addOption("--write-auto-subs")
                req.addOption("--sub-langs", subLang)
                req.addOption("--convert-subs", "srt")
            }
        }

        if (subs && format != Fmt.SUBS) {
            req.addOption("--write-auto-subs")
            req.addOption("--sub-langs", subLang)
            req.addOption("--convert-subs", "srt")
            if (format == Fmt.MP4 && subEmbed) {
                req.addOption("--embed-subs")
            } else {
                req.addOption("--write-subs")
            }
        }

        if (withEmbed) {
            req.addOption("--embed-metadata")
            req.addOption("--embed-thumbnail")
            req.addOption("--convert-thumbnails", "jpg")
        }

        var lastPct = -1
        val speedRe = Regex("at\\s+([0-9.]+\\s?[KMGT]?i?B/s)")
        YoutubeDL.getInstance().execute(req, processId) { p, eta, line ->
            progress = (p / 100f).coerceIn(0f, 1f)
            val text = "$line"
            val m = speedRe.find(text)
            if (m != null) speedText = m.groupValues[1]
            val e = "$eta".toLongOrNull() ?: -1L
            etaText = if (e >= 0) formatDuration(e) else ""
            val pct = p.toInt()
            if (pct >= 0 && pct != lastPct) {
                lastPct = pct
                val sp = if (speedText.isNotEmpty()) " • " + speedText else ""
                DownloadService.update(ctx, queueText + "جاري التحميل" + sp, pct)
            }
        }
    }

    // ---------- التحميلات اللي ما كملتش ----------

    private fun savePending() {
        prefs.edit().putString("pending", JSONArray(pending.toList()).toString()).apply()
    }

    private fun loadPending() {
        try {
            val a = JSONArray(prefs.getString("pending", "[]"))
            for (i in 0 until a.length()) pending.add(a.getString(i))
        } catch (e: Exception) {
            // ignore
        }
    }

    fun dismissPending() {
        pending.clear()
        savePending()
    }

    fun resumePending() {
        if (pending.isEmpty() || busy) return
        url = pending.joinToString("\n")
        download()
    }

    // ---------- اقتراح اللينك المنسوخ ----------

    fun checkClipboard(text: String?) {
        if (busy || url.isNotBlank() || text.isNullOrBlank()) return
        val link = extractLinks(text).firstOrNull() ?: return
        if (link == dismissedClip) return
        clipSuggestion = link
    }

    fun acceptClip() {
        url = clipSuggestion
        clipSuggestion = ""
    }

    fun dismissClip() {
        dismissedClip = clipSuggestion
        clipSuggestion = ""
    }

    // ---------- الكوكيز ومجلد الحفظ ----------

    private fun cookiesFile(): File = File(getApplication<Application>().filesDir, "cookies.txt")

    fun importCookies(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val ctx = getApplication<Application>()
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    cookiesFile().outputStream().use { out -> input.copyTo(out) }
                }
                hasCookies = cookiesFile().length() > 0
                status = "تم استيراد ملف الكوكيز ✅"
            } catch (e: Exception) {
                status = "فشل استيراد الكوكيز: " + cleanError(e)
            }
        }
    }

    fun removeCookies() {
        cookiesFile().delete()
        hasCookies = false
        status = "اتمسح ملف الكوكيز"
    }

    fun setTree(uri: Uri) {
        try {
            getApplication<Application>().contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (e: Exception) {
            // ignore
        }
        saveTree = uri.toString()
        persist("tree", saveTree)
    }

    fun clearTree() {
        saveTree = ""
        persist("tree", "")
    }

    private fun onWifi(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    // ---------- تحديث التطبيق نفسه ----------

    private fun currentVersionCode(): Int {
        return try {
            val ctx = getApplication<Application>()
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()
        } catch (e: Exception) {
            0
        }
    }

    fun checkAppUpdate(silent: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val c = URL("https://api.github.com/repos/mo2009453/video-downloader/releases/latest")
                    .openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                if (c.responseCode != 200) {
                    if (!silent) {
                        updateStatus = "مفيش إصدارات منشورة لسه (الـ repo لازم يبقى Public وفيه Release)"
                    }
                    return@launch
                }
                val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val tag = o.optString("tag_name")
                val n = tag.filter { it.isDigit() }.toIntOrNull() ?: 0
                if (n > currentVersionCode()) {
                    updateUrl = o.optString("html_url")
                    updateStatus = "فيه نسخة جديدة (رقم $n)"
                } else {
                    updateUrl = ""
                    if (!silent) updateStatus = "التطبيق على آخر نسخة ✅"
                }
            } catch (e: Exception) {
                if (!silent) updateStatus = "تعذر فحص التحديث"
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
                val ctx = getApplication<Application>()
                val u = Uri.parse(item.uri)
                if (DocumentsContract.isDocumentUri(ctx, u)) {
                    DocumentsContract.deleteDocument(ctx.contentResolver, u)
                } else {
                    ctx.contentResolver.delete(u, null, null)
                }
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

    private fun numProp(o: Any, vararg names: String): Long {
        for (n in names) {
            val v = prop(o, n)
            if (v is Number) return v.toLong()
        }
        return 0L
    }

    private fun formatSize(b: Long): String {
        val mb = b / 1048576.0
        return if (mb >= 1024) {
            String.format(Locale.US, "%.1f GB", mb / 1024)
        } else {
            String.format(Locale.US, "%d MB", mb.toLong().coerceAtLeast(1L))
        }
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
        "srt" -> "application/x-subrip"
        "vtt" -> "text/vtt"
        else -> "application/octet-stream"
    }

    private fun saveFile(ctx: Context, f: File): Uri {
        val resolver = ctx.contentResolver

        if (saveTree.isNotEmpty()) {
            val tree = Uri.parse(saveTree)
            val parent = DocumentsContract.buildDocumentUriUsingTree(
                tree, DocumentsContract.getTreeDocumentId(tree)
            )
            val doc = DocumentsContract.createDocument(resolver, parent, mimeOf(f), f.name)
                ?: throw IOException("معرفتش أنشئ الملف في المجلد المختار")
            val out = resolver.openOutputStream(doc)
                ?: throw IOException("معرفتش أفتح الملف للكتابة")
            out.use { o -> f.inputStream().use { it.copyTo(o) } }
            return doc
        }

        val folder = folderName
            .filter { it.isLetterOrDigit() || it == ' ' || it == '_' || it == '-' }
            .trim()
            .ifEmpty { "VideoDownloader" }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, f.name)
            put(MediaStore.Downloads.MIME_TYPE, mimeOf(f))
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + folder)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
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
