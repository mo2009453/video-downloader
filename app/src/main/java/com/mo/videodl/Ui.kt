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
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.runtime.remember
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
fun AppRoot(vm: MainViewModel, onPickCookies: () -> Unit, onPickFolder: () -> Unit) {
    AppTheme {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            var tab by rememberSaveable { mutableIntStateOf(0) }
            var resumeTick by remember { mutableIntStateOf(0) }
            val view = LocalView.current
            val clipboard = LocalClipboardManager.current
            val owner = LocalLifecycleOwner.current

            DisposableEffect(vm.busy) {
                view.keepScreenOn = vm.busy
                onDispose { }
            }
            DisposableEffect(owner) {
                val obs = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) resumeTick++
                }
                owner.lifecycle.addObserver(obs)
                onDispose { owner.lifecycle.removeObserver(obs) }
            }
            LaunchedEffect(resumeTick) {
                delay(600)
                vm.checkClipboard(clipboard.getText()?.text)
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
                        else -> SettingsScreen(vm, onPickCookies, onPickFolder)
                    }
                }
            }
        }
    }
}

// ================= مكونات مساعدة =================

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
fun ChipsRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

// ================= الشاشة الرئيسية =================

@Composable
fun HomeScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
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
                    "يوتيوب وآلاف المواقع التانية • فيديو وصوت وترجمة",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                )
            }
        }

        // نسخة جديدة من التطبيق
        if (vm.updateUrl.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(vm.updateStatus, fontWeight = FontWeight.SemiBold)
                    Button(onClick = { openUrl(ctx, vm.updateUrl) }) { Text("تحميل التحديث") }
                }
            }
        }

        // تحميلات ما كملتش
        if (vm.pending.isNotEmpty() && !vm.busy) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("فيه ${vm.pending.size} تحميل ما كملش", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.resumePending() }, enabled = vm.ready) { Text("استكمال") }
                        TextButton(onClick = { vm.dismissPending() }) { Text("تجاهل") }
                    }
                }
            }
        }

        // اقتراح لينك من الحافظة
        if (vm.clipSuggestion.isNotEmpty() && vm.url.isBlank() && !vm.busy) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("لقيت لينك في الحافظة", fontWeight = FontWeight.SemiBold)
                    Text(vm.clipSuggestion, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.acceptClip() }) { Text("استخدمه") }
                        TextButton(onClick = { vm.dismissClip() }) { Text("تجاهل") }
                    }
                }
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
                Hint("تقدر تحط أكتر من لينك، كل لينك في سطر.")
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
                            Hint(vm.previewMeta)
                        }
                    }
                }
            }
        }

        OptionsCard(vm)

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
                        Spacer(Modifier.width(12.dp))
                        if (vm.speedText.isNotEmpty()) Text(vm.speedText)
                        if (vm.etaText.isNotEmpty()) {
                            Spacer(Modifier.width(12.dp))
                            Text("متبقي " + vm.etaText)
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { vm.cancel() }) { Text("إلغاء") }
                    }
                }
            }
        }
    }
}

@Composable
fun QChip(vm: MainViewModel, h: Int, label: String) {
    FilterChip(
        selected = vm.height == h,
        onClick = { vm.pickHeight(h) },
        enabled = !vm.busy,
        label = { Text(label) }
    )
}

@Composable
fun OptionsCard(vm: MainViewModel) {
    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("الصيغة")
            ChipsRow {
                Fmt.values().forEach { f ->
                    FilterChip(
                        selected = vm.format == f,
                        onClick = { vm.pickFormat(f) },
                        enabled = !vm.busy,
                        label = { Text(f.label) }
                    )
                }
            }

            if (vm.format == Fmt.MP4) {
                SectionTitle("الجودة")
                ChipsRow {
                    if (vm.qualities.isEmpty()) {
                        QChip(vm, 360, "360p")
                        QChip(vm, 480, "480p")
                        QChip(vm, 720, "720p")
                        QChip(vm, 1080, "1080p")
                    } else {
                        vm.qualities.forEach { q -> QChip(vm, q.height, q.label) }
                    }
                    QChip(vm, 4320, "الأعلى")
                }
                if (vm.qualities.isNotEmpty()) Hint("الحجم تقريبي (فيديو + صوت)")
            } else if (vm.format == Fmt.MP3) {
                SectionTitle("جودة الصوت")
                ChipsRow {
                    listOf(128, 192, 320).forEach { k ->
                        FilterChip(
                            selected = vm.kbps == k,
                            onClick = { vm.pickKbps(k) },
                            enabled = !vm.busy,
                            label = { Text("$k kbps") }
                        )
                    }
                }
            }

            HorizontalDivider()

            // الترجمة
            if (vm.format != Fmt.SUBS) {
                SwitchRow(
                    title = "تحميل الترجمة",
                    sub = "لو الفيديو فيه ترجمة أو ترجمة تلقائية",
                    checked = vm.subs,
                    enabled = !vm.busy
                ) {
                    vm.subs = it
                    vm.persist("subs", it)
                }
            }
            if (vm.subs || vm.format == Fmt.SUBS) {
                SectionTitle("لغة الترجمة")
                ChipsRow {
                    listOf("ar" to "العربية", "en" to "English", "ar,en" to "الاتنين").forEach { (code, label) ->
                        FilterChip(
                            selected = vm.subLang == code,
                            onClick = {
                                vm.subLang = code
                                vm.persist("subLang", code)
                            },
                            enabled = !vm.busy,
                            label = { Text(label) }
                        )
                    }
                }
                if (vm.format == Fmt.MP4 && vm.subs) {
                    SwitchRow(
                        title = "دمج الترجمة جوه الفيديو",
                        sub = "لو قفلتها هتتحفظ كملف SRT مستقل",
                        checked = vm.subEmbed,
                        enabled = !vm.busy
                    ) {
                        vm.subEmbed = it
                        vm.persist("subEmbed", it)
                    }
                }
            }

            // القص
            if (vm.format != Fmt.SUBS) {
                SwitchRow(
                    title = "قص جزء من الفيديو",
                    sub = "فيديو واحد بس، وبيحمّل الجزء ده بس",
                    checked = vm.clipEnabled,
                    enabled = !vm.busy
                ) { vm.clipEnabled = it }
                if (vm.clipEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = vm.clipFrom,
                            onValueChange = { vm.clipFrom = it },
                            label = { Text("من (مثلاً 1:30)") },
                            singleLine = true,
                            enabled = !vm.busy,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = vm.clipTo,
                            onValueChange = { vm.clipTo = it },
                            label = { Text("إلى (فاضي = للآخر)") },
                            singleLine = true,
                            enabled = !vm.busy,
                            modifier = Modifier.weight(1f)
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
                ) {
                    vm.embed = it
                    vm.persist("embed", it)
                }
            }
            if (vm.format != Fmt.SUBS) {
                SwitchRow(
                    title = "شيل إعلانات الفيديو (SponsorBlock)",
                    sub = "يوتيوب بس، وبيعيد معالجة الملف فبياخد وقت أكتر",
                    checked = vm.sponsorBlock,
                    enabled = !vm.busy
                ) {
                    vm.sponsorBlock = it
                    vm.persist("sb", it)
                }
            }
        }
    }
}

// ================= السجل =================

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
                        Hint(fmtDate(item.time))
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

// ================= الإعدادات =================

@Composable
fun SettingsScreen(vm: MainViewModel, onPickCookies: () -> Unit, onPickFolder: () -> Unit) {
    val ctx = LocalContext.current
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

        // المحرك
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("محرك التحميل (yt-dlp)")
                Hint("الإصدار: " + vm.engineVersion.ifBlank { "—" })
                SwitchRow(
                    title = "تحديث تلقائي",
                    sub = "يتحقق كل 12 ساعة عند فتح التطبيق",
                    checked = vm.autoUpdate
                ) {
                    vm.autoUpdate = it
                    vm.persist("auto", it)
                }
                SwitchRow(
                    title = "قناة Nightly (الأحدث)",
                    sub = "أسرع في مواكبة تغييرات يوتيوب، وممكن تكون أقل استقراراً",
                    checked = vm.nightly
                ) {
                    vm.nightly = it
                    vm.persist("nightly", it)
                }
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

        // إعدادات التحميل
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("إعدادات التحميل")
                SwitchRow(
                    title = "واي فاي بس",
                    sub = "ميحملش لو مش متصل بواي فاي (لحفظ باقة النت)",
                    checked = vm.wifiOnly
                ) {
                    vm.wifiOnly = it
                    vm.persist("wifi", it)
                }
                SwitchRow(
                    title = "تحميل أسرع (aria2c)",
                    sub = "بيقسم التحميل على أكتر من اتصال. لو حصلت مشاكل اقفله",
                    checked = vm.fastDownload
                ) {
                    vm.fastDownload = it
                    vm.persist("fast", it)
                }

                SectionTitle("شكل اسم الملف")
                ChipsRow {
                    listOf(0 to "العنوان", 1 to "القناة - العنوان", 2 to "العنوان [ID]").forEach { (n, label) ->
                        FilterChip(
                            selected = vm.nameStyle == n,
                            onClick = {
                                vm.nameStyle = n
                                vm.persist("nameStyle", n)
                            },
                            label = { Text(label) }
                        )
                    }
                }

                SectionTitle("مكان الحفظ")
                if (vm.saveTree.isEmpty()) {
                    OutlinedTextField(
                        value = vm.folderName,
                        onValueChange = {
                            vm.folderName = it
                            vm.persist("folder", it)
                        },
                        label = { Text("اسم المجلد داخل Downloads") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Hint("مجلد مخصص اخترته من الجهاز")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onPickFolder) { Text("اختيار مجلد") }
                    if (vm.saveTree.isNotEmpty()) {
                        OutlinedButton(onClick = { vm.clearTree() }) { Text("الرجوع لـ Downloads") }
                    }
                }
            }
        }

        // الكوكيز
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("ملف الكوكيز")
                Hint("للفيديوهات اللي محتاجة تسجيل دخول أو مقيّدة بالعمر. صدّر ملف cookies.txt (صيغة Netscape) من متصفحك واستورده هنا.")
                Text(if (vm.hasCookies) "ملف الكوكيز موجود ✅" else "مفيش ملف كوكيز")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onPickCookies) { Text("استيراد ملف") }
                    if (vm.hasCookies) {
                        OutlinedButton(onClick = { vm.removeCookies() }) { Text("مسح") }
                    }
                }
            }
        }

        // تحديث التطبيق
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("تحديث التطبيق")
                Hint("رقم النسخة الحالية: " + vm.appVersion())
                Button(onClick = { vm.checkAppUpdate(false) }) { Text("فحص وجود نسخة جديدة") }
                if (vm.updateStatus.isNotEmpty()) Text(vm.updateStatus)
                if (vm.updateUrl.isNotEmpty()) {
                    FilledTonalButton(onClick = { openUrl(ctx, vm.updateUrl) }) { Text("فتح صفحة التحميل") }
                }
            }
        }

        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("معلومات")
                Hint("لو التحميل فشل، جرّب تحدّث المحرك الأول. يوتيوب بيغيّر حاجات كتير.")
                Hint("للاستخدام الشخصي فقط، وللمحتوى المسموح بتحميله.")
            }
        }
    }
}

private fun fmtDate(t: Long): String =
    java.text.SimpleDateFormat("d/M  HH:mm", java.util.Locale.US).format(java.util.Date(t))

private fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        // ignore
    }
}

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
