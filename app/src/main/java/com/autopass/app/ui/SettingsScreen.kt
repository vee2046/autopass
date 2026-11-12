@file:OptIn(ExperimentalMaterial3Api::class)

package com.autopass.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.autopass.app.data.Settings as AppSettings

@Composable
fun SettingsScreen(
    settings: AppSettings,
    serviceEnabled: Boolean,
    overlayGranted: Boolean,
    onBack: () -> Unit,
    onExportAll: () -> Unit,
    onImport: () -> Unit,
    onClearRuns: () -> Unit
) {
    val context = LocalContext.current
    var batteryIgnored by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        batteryIgnored = runCatching {
            context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)
    }

    fun openAccessibilitySettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openOverlaySettings() {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } else {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun openAppDetails() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionCard("权限状态") {
                PermissionRow(
                    title = "无障碍服务",
                    description = "用于模拟点击、长按与滑动，必需",
                    ok = serviceEnabled,
                    onOpen = { openAccessibilitySettings() }
                )
                PermissionRow(
                    title = "悬浮窗",
                    description = "用于运行控制条与准星取点，必需",
                    ok = overlayGranted,
                    onOpen = { openOverlaySettings() }
                )
                PermissionRow(
                    title = "电池优化",
                    description = "建议设为「不优化」，否则长任务可能被系统杀死",
                    ok = batteryIgnored,
                    onOpen = { openAppDetails() }
                )
                if (Build.VERSION.SDK_INT >= 35) {
                    Text(
                        "侧载安装提示：如果无障碍开关是灰色的，请在「应用详情 → 右上角 ⋮ → 允许受限设置」打开后重试。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SectionCard("执行参数") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumberField(
                        label = "默认间隔",
                        value = settings.defaultIntervalMs,
                        modifier = Modifier.weight(1f),
                        onChange = { settings.defaultIntervalMs = it }
                    )
                    NumberField(
                        label = "默认抖动",
                        value = settings.defaultJitterMs,
                        max = 5000,
                        modifier = Modifier.weight(1f),
                        onChange = { settings.defaultJitterMs = it }
                    )
                }
                NumberField(
                    label = "手势最小间隔",
                    value = settings.gestureGapMs,
                    min = 0,
                    max = 1000,
                    onChange = { settings.gestureGapMs = it }
                )
                Text(
                    "手势最小间隔用于规避 Android 15 的输入注入缺陷，建议 40ms 左右，不要调成 0。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SwitchRow(
                    title = "运行时保持屏幕常亮",
                    subtitle = "避免息屏导致手势中断",
                    checked = settings.keepScreenOn,
                    onCheckedChange = { settings.keepScreenOn = it }
                )
                SwitchRow(
                    title = "结束后通知",
                    checked = settings.notifyOnFinish,
                    onCheckedChange = { settings.notifyOnFinish = it }
                )
            }

            SectionCard("数据") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onExportAll) { Text("导出全部流程") }
                    TextButton(onClick = onImport) { Text("导入流程") }
                    TextButton(onClick = onClearRuns) { Text("清空运行记录") }
                }
                Text(
                    "流程与记录都保存在本机 App 私有目录，不联网、不上传。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionCard("使用提示") {
                Text(
                    """
                    1. 开启无障碍服务后，在系统设置里找到 AutoPass 并开启。
                    2. 授予悬浮窗权限，用于显示控制条。
                    3. 在「编辑流程」里点「录制」，然后在目标应用里正常操作，回到 AutoPass 点「完成录制」。
                    4. 如果录制不准，可用「准星取点」手动指定坐标。
                    5. Android 15 及以上如果无法开启无障碍，请到应用详情页右上角菜单开启「允许受限设置」。
                    """.trimIndent(),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("AutoPass v0.1.0", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "开源的自用自动化工具 · 无广告 · 无网络权限",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "仅供个人学习与自用。自动化操作可能违反目标应用的用户协议，请自行承担风险。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
