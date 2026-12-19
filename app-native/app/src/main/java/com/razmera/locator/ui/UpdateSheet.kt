package com.razmera.locator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.razmera.locator.data.UpdateInfo
import com.razmera.locator.data.Updater
import kotlinx.coroutines.delay

private enum class Step { Ask, Downloading, Permission, Broken }

/**
 * Update flow: ask, download inside the app with a percentage, then hand over to Android's
 * installer. Android cannot install silently, so the installer screen always appears.
 */
@Composable
fun UpdateDialog(info: UpdateInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var step by remember { mutableStateOf(Step.Ask) }
    var percent by remember { mutableStateOf(0) }
    var downloadId by remember { mutableStateOf<Long?>(null) }
    var message by remember { mutableStateOf("") }

    fun launchInstaller() {
        if (Updater.install(context, info.versionCode)) {
            onDismiss()
        } else {
            message = "مش قادر يفتح شاشة التثبيت — جرّب تقفل التطبيق وتفتحه تاني"
            step = Step.Broken
        }
    }

    // Poll the download until it lands.
    LaunchedEffect(downloadId) {
        val id = downloadId ?: return@LaunchedEffect
        while (true) {
            val (value, done, failed) = Updater.progress(context, id)
            percent = value
            if (failed) {
                // Never sit on 0%: say it failed and offer the browser.
                message = "التحميل فشل — اتأكد من النت وجرّب تاني، أو نزّل النسخة من المتصفح"
                step = Step.Broken
                return@LaunchedEffect
            }
            if (done) {
                if (Updater.canInstall(context)) launchInstaller() else step = Step.Permission
                return@LaunchedEffect
            }
            delay(400)
        }
    }

    // Waiting for him to switch the permission on, then continue by itself.
    LaunchedEffect(step) {
        if (step != Step.Permission) return@LaunchedEffect
        while (true) {
            delay(800)
            if (Updater.canInstall(context)) {
                launchInstaller()
                return@LaunchedEffect
            }
        }
    }

    Dialog(onDismissRequest = { if (step != Step.Downloading) onDismiss() }) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(palette.card)
                .padding(Space.gutter)
        ) {
            Text(
                "فيه نسخة جديدة ${info.versionName}",
                style = MaterialTheme.typography.titleLarge,
                color = palette.ink
            )
            Spacer(Modifier.height(Space.s))
            when (step) {
                Step.Ask, Step.Downloading -> {
                    info.notes.split("\n").filter { it.isNotBlank() }.take(3).forEach { line ->
                        Text(
                            "• " + line.trim().removePrefix("-").trim(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.ink2
                        )
                        Spacer(Modifier.height(2.dp))
                    }
                    if (info.size > 0) {
                        Spacer(Modifier.height(Space.xs))
                        Text(
                            "الحجم ${String.format("%.1f", info.size / 1048576.0)} ميجا",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.ink2
                        )
                    }
                    Spacer(Modifier.height(Space.m))
                    if (step == Step.Downloading) {
                        Text(
                            "بيحمّل… $percent٪",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.ink
                        )
                        Spacer(Modifier.height(Space.s))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.searchBg)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(percent / 100f)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(palette.ink)
                            )
                        }
                        Spacer(Modifier.height(Space.m))
                        GhostButton("إلغاء") {
                            downloadId?.let { Updater.cancel(context, it) }
                            onDismiss()
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            Box(Modifier.weight(1f)) {
                                PrimaryButton("حدّث دلوقت") {
                                    val id = Updater.download(context, info)
                                    if (id == null) {
                                        message = "التحميل مش بدأ — اتأكد من النت وجرّب تاني"
                                        step = Step.Broken
                                    } else {
                                        downloadId = id
                                        step = Step.Downloading
                                    }
                                }
                            }
                            Box(Modifier.weight(1f)) {
                                GhostButton("بعدين") { onDismiss() }
                            }
                        }
                    }
                }
                Step.Permission -> {
                    Text(
                        "أندرويد محتاج إذنك مرة واحدة عشان يثبّت التحديث. هفتح لك صفحة الإذن على طول، وترجع هنا وهي هتكمّل لوحدها.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.ink2
                    )
                    Spacer(Modifier.height(Space.m))
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        Box(Modifier.weight(1f)) {
                            PrimaryButton("افتح الإذن") { Updater.openInstallPermission(context) }
                        }
                        Box(Modifier.weight(1f)) {
                            GhostButton("بعدين") { onDismiss() }
                        }
                    }
                }
                Step.Broken -> {
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = NotDoneRed)
                    Spacer(Modifier.height(Space.m))
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        Box(Modifier.weight(1f)) {
                            PrimaryButton("افتح في المتصفح") {
                                Updater.openInBrowser(context, info.apkUrl)
                                onDismiss()
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            GhostButton("تمام") { onDismiss() }
                        }
                    }
                }
            }
        }
    }
}
