package com.mo.videodl

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

class MainViewModel(app: Application) : AndroidViewModel(app) {

    var url by mutableStateOf("")
    var asMp3 by mutableStateOf(false)
    var height by mutableStateOf(1080)
    var ready by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var progress by mutableStateOf(0f)
    var title by mutableStateOf("")
    var status by mutableStateOf("جاري تجهيز التطبيق (أول مرة بياخد شوية وقت)...")

    private val processId = "download-task"
    private var cancelled = false

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                ready = true
                status = "جاهز. الصق اللينك واختار الصيغة."
            } catch (e: Exception) {
                status = "فشل تجهيز التطبيق: " + cleanError(e)
            }
        }
    }

    fun download() {
        val link = url.trim()
        if (link.isEmpty()) {
            status = "الصق اللينك الأول"
            return
        }
        if (!ready || busy) return

        busy = true
        cancelled = false
        progress = 0f
        title = ""

        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
            val tmp = File(base, "tmp/" + System.currentTimeMillis()).apply { mkdirs() }
            try {
                status = "جاري جلب معلومات الفيديو..."
                try {
                    title = YoutubeDL.getInstance().getInfo(link).title ?: ""
                } catch (infoError: Exception) {
                    // لو فشل جلب المعلومات هنكمل ونشوف التحميل نفسه
                }

                val req = YoutubeDLRequest(link)
                req.addOption("--no-playlist")
                req.addOption("--no-mtime")
                req.addOption("-o", tmp.absolutePath + "/%(title).100s.%(ext)s")

                if (asMp3) {
                    req.addOption("-x")
                    req.addOption("--audio-format", "mp3")
                    req.addOption("--audio-quality", "0")
                } else {
                    val h = height
                    req.addOption(
                        "-f",
                        "bv*[height<=$h][vcodec^=avc1]+ba[ext=m4a]/bv*[height<=$h]+ba/b[height<=$h]/b"
                    )
                    req.addOption("--merge-output-format", "mp4")
                }

                status = "جاري التحميل..."
                YoutubeDL.getInstance().execute(req, processId) { p, _, _ ->
                    progress = (p / 100f).coerceIn(0f, 1f)
                }

                status = "جاري الحفظ في مجلد التنزيلات..."
                val okExt = setOf("mp4", "mp3", "m4a", "webm", "mkv", "opus")
                val out = tmp.listFiles()
                    ?.filter { it.isFile && it.extension.lowercase() in okExt }
                    ?.maxByOrNull { it.length() }
                    ?: throw IllegalStateException("التحميل خلص بس مفيش ملف ناتج")

                saveToDownloads(ctx, out)
                progress = 1f
                status = "تم التحميل ✅\nالملف في: Downloads/VideoDownloader\n" + out.name
            } catch (e: CancellationException) {
                status = "اتلغى"
                throw e
            } catch (e: Exception) {
                status = if (cancelled) "اتلغى" else "حصل خطأ: " + cleanError(e)
            } finally {
                tmp.deleteRecursively()
                busy = false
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

    fun updateYtDlp() {
        if (!ready || busy) return
        busy = true
        status = "جاري تحديث yt-dlp..."
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = YoutubeDL.getInstance().updateYoutubeDL(getApplication())
                status = "تم التحديث ✅ ($result)"
            } catch (e: Exception) {
                status = "فشل التحديث: " + cleanError(e)
            } finally {
                busy = false
            }
        }
    }

    private fun saveToDownloads(ctx: Context, f: File) {
        val mime = when (f.extension.lowercase()) {
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "opus" -> "audio/ogg"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            else -> "application/octet-stream"
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, f.name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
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
    }

    private fun cleanError(e: Exception): String {
        val m = e.message ?: return "خطأ غير معروف"
        return m.lines().lastOrNull { it.contains("ERROR") } ?: m.takeLast(300)
    }
}
