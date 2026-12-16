package com.mo.videodl

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Modifier
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShare(intent)
        setContent { AppUi(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val link = Regex("https?://\\S+").find(text)?.value
            if (link != null) vm.url = link
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUi(vm: MainViewModel) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(Modifier.fillMaxSize()) {
                val view = LocalView.current
                val clipboard = LocalClipboardManager.current
                DisposableEffect(vm.busy) {
                    view.keepScreenOn = vm.busy
                    onDispose { }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        "تحميل الفيديوهات",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextField(
                        value = vm.url,
                        onValueChange = { vm.url = it },
                        label = { Text("لينك الفيديو") },
                        singleLine = true,
                        enabled = !vm.busy,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { clipboard.getText()?.text?.let { vm.url = it.trim() } },
                            enabled = !vm.busy
                        ) { Text("لصق") }
                        OutlinedButton(
                            onClick = { vm.url = "" },
                            enabled = !vm.busy
                        ) { Text("مسح") }
                    }

                    Text("الصيغة", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !vm.asMp3,
                            onClick = { vm.asMp3 = false },
                            enabled = !vm.busy,
                            label = { Text("MP4 فيديو") }
                        )
                        FilterChip(
                            selected = vm.asMp3,
                            onClick = { vm.asMp3 = true },
                            enabled = !vm.busy,
                            label = { Text("MP3 صوت") }
                        )
                    }

                    if (!vm.asMp3) {
                        Text("الجودة", fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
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
                                    onClick = { vm.height = h },
                                    enabled = !vm.busy,
                                    label = { Text(label) }
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { vm.download() },
                        enabled = vm.ready && !vm.busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) { Text("تحميل") }

                    if (vm.busy) {
                        if (vm.progress > 0f) {
                            LinearProgressIndicator(
                                progress = { vm.progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        TextButton(onClick = { vm.cancel() }) { Text("إلغاء") }
                    }

                    if (vm.title.isNotEmpty()) {
                        Text(vm.title, fontWeight = FontWeight.SemiBold)
                    }
                    Text(vm.status)

                    TextButton(
                        onClick = { vm.updateYtDlp() },
                        enabled = vm.ready && !vm.busy
                    ) { Text("تحديث محرك التحميل (yt-dlp)") }

                    Text(
                        "للاستخدام الشخصي فقط، وللمحتوى المسموح بتحميله.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
