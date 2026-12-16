package com.mo.videodl

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(ctx)
        Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun AppRoot(vm: MainViewModel) {
    AppTheme {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            var tab by rememberSaveable { mutableIntStateOf(0) }
            val view = LocalView.current
            DisposableEffect(vm.busy) {
                view.keepScreenOn = vm.busy
                onDispose { }
            }
            LaunchedEffect(vm.url, vm.ready) {
                delay(700)
                vm.loadPreview()
            }
            Scaffold(
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = tab == 0,
                            onClick = { tab = 0 },
                            icon = { Text("⬇️") },
                            label = { Text("تحميل") }
                        )
                        NavigationBarItem(
                            selected = tab == 1,
                            onClick = { tab = 1 },
                            icon = { Text("🗂️") },
                            label = { Text("السجل") }
                        )
                        NavigationBarItem(
                            selected = tab == 2,
                            onClick = { tab = 2 },
                            icon = { Text("⚙️") },
                            label = { Text("الإعدادات") }
                        )
                    }
                }
            ) { inner ->
                Box(Modifier.padding(inner).fillMaxSize()) {
                    when (tab) {
                        0 -> HomeScreen(vm)
                        1 -> HistoryScreen(vm)
                        else -> SettingsScreen(vm)
                    }
                }
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
}

@Composable
fun SwitchRow(
    title: String,
    sub: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (sub != null) {
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
fun HomeScreen(vm: MainViewModel) {
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // الهيدر
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
                    )
                )
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "محمل الفيديوهات",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Text(
                    "يوتيوب وآلاف المواقع التانية • MP4 / MP3 / M4A",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                )
            }
        }

        // اللينك
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.url,
                    onValueChange = { vm.url = it },
                    label = { Text("لينك الفيديو") },
                    minLines = 1,
                    maxLines = 4,
                    enabled = !vm.busy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { clipboard.getText()?.text?.let { vm.url = it.trim() } },
                        enabled = !vm.busy
                    ) { Text("لصق") }
                    OutlinedButton(onClick = { vm.url = "" }, enabled = !vm.busy) { Text("مسح") }
                }
                Text(
                    "تقدر تحط أكتر من لينك، كل لينك في سطر.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // معاينة الفيديو
        if (vm.previewLoading || vm.previewTitle.isNotEmpty()) {
            Card(shape = RoundedCornerShape(20.dp)) {
                Row(
                    Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val thumb = vm.previewThumb
                    if (thumb != null) {
                        Image(
                            bitmap = thumb,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(120.dp)
                                .height(68.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Box(
                            Modifier
                                .width(120.dp)
                                .height(68.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            if (vm.previewLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp).align(Alignment.Center),
                                    strokeWidth = 2.dp
                                )
                            }
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (vm.previewTitle.isNotEmpty()) vm.previewTitle else "جاري جلب المعلومات...",
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (vm.previewMeta.isNotEmpty()) {
                            Text(
                                vm.previewMeta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // الصيغة والجودة
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("الصيغة")
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Fmt.values().forEach { f ->
                        FilterChip(
                            selected = vm.format == f,
                            onClick = { vm.setFormat(f) },
                            enabled = !vm.busy,
                            label = { Text(f.label) }
                        )
                    }
                }

                if (vm.format == Fmt.MP4) {
                    SectionTitle("الجودة")
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            360 to "360p",
                            480 to "480p",
                            720 to "720p",
                            1080 to "1080p",
                            4320 to "الأعلى"
                        ).forEach { (h, label) ->
                            FilterChip(
                                selected = vm.height == h,
                                onClick = { vm.setHeight(h) },
                                enabled = !vm.busy,
                                label = { Text(label) }
                            )
                        }
                    }
                } else if (vm.format == Fmt.MP3) {
                    SectionTitle("جودة الصوت")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(128, 192, 320).forEach { k ->
                            FilterChip(
                                selected = vm.kbps == k,
                                onClick = { vm.setKbps(k) },
                                enabled = !vm.busy,
                                label = { Text("$k kbps") }
                            )
                        }
                    }
                }

                HorizontalDivider()
                SwitchRow(
                    title = "قائمة تشغيل كاملة",
                    sub = "لو اللينك لقائمة، بيحمّل أول 100 فيديو",
                    checked = vm.playlist,
                    enabled = !vm.busy
                ) { vm.playlist = it }
                if (vm.format.isAudio) {
                    SwitchRow(
                        title = "تضمين الغلاف والبيانات",
                        sub = "صورة الفيديو واسم القناة جوه الملف الصوتي",
                        checked = vm.embed,
                        enabled = !vm.busy
                    ) { vm.setEmbed(it) }
                }
            }
        }

        Button(
            onClick = { vm.download() },
            enabled = vm.ready && !vm.busy,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) { Text("تحميل", fontSize = 18.sp, fontWeight = FontWeight.Bold) }

        // التقدم والحالة
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            )
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(vm.queueText + vm.status)
                if (vm.busy) {
                    if (vm.progress > 0f) {
                        LinearProgressIndicator(
                            progress = { vm.progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${(vm.progress * 100).toInt()}%", fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { vm.cancel() }) { Text("إلغاء") }
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    if (vm.history.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "لسه مفيش تحميلات.\nأي حاجة تحمّلها هتظهر هنا.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    "السجل",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(vm.history) { item ->
                Card(shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            item.name,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            fmtDate(item.time),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { openItem(ctx, item) }) { Text("فتح") }
                            TextButton(onClick = { shareItem(ctx, item) }) { Text("مشاركة") }
                            TextButton(onClick = { vm.removeHistory(item, true) }) { Text("حذف") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "الإعدادات",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("محرك التحميل (yt-dlp)")
                Text(
                    "الإصدار: " + vm.engineVersion.ifBlank { "—" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SwitchRow(
                    title = "تحديث تلقائي",
                    sub = "يشيّك على تحديث كل 12 ساعة عند فتح التطبيق",
                    checked = vm.autoUpdate
                ) { vm.setAutoUpdate(it) }
                SwitchRow(
                    title = "قناة Nightly (الأحدث)",
                    sub = "أسرع في مواكبة تغييرات يوتيوب، وممكن تكون أقل استقراراً",
                    checked = vm.nightly
                ) { vm.setNightly(it) }
                Button(
                    onClick = { vm.updateEngineNow() },
                    enabled = vm.ready && !vm.busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("تحديث المحرك الآن") }
                if (vm.busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Text(vm.status, style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("معلومات")
                Text("الملفات بتتحفظ في: Downloads/VideoDownloader")
                Text(
                    "لو التحميل فشل، جرّب تحدّث المحرك الأول. يوتيوب بيغيّر حاجات كتير.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "للاستخدام الشخصي فقط، وللمحتوى المسموح بتحميله.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun fmtDate(t: Long): String =
    java.text.SimpleDateFormat("d/M  HH:mm", java.util.Locale.US).format(java.util.Date(t))

private fun openItem(ctx: Context, item: HistoryItem) {
    try {
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(item.uri), item.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(i)
    } catch (e: ActivityNotFoundException) {
        // مفيش تطبيق يفتح الملف ده
    }
}

private fun shareItem(ctx: Context, item: HistoryItem) {
    try {
        val send = Intent(Intent.ACTION_SEND)
            .setType(item.mime)
            .putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, null))
    } catch (e: ActivityNotFoundException) {
        // ignore
    }
}
