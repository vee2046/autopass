@file:OptIn(ExperimentalMaterial3Api::class)

package com.autopass.app.ui

import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.autopass.app.data.Settings as AppSettings
import com.autopass.app.util.Permissions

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
    var notificationsOn by remember { mutableStateOf(Permissions.isNotificationEnabled(context)) }

    // 从系统设置返回时刷新权限状态
    LifecycleResumeEffect(Unit) {
        batteryIgnored = runCatching {
            context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)
        notificationsOn = Permissions.isNotificationEnabled(context)
        onPauseOrDispose { }
    }

    // Android 13+ 通知需要运行时授权；拒绝后引导到系统通知设置页
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsOn = granted || Permissions.isNotificationEnabled(context)
        if (!notificationsOn) {
            Permissions.openNotificationSettings(context)
        }
    }

    fun requestNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            Permissions.openNotificationSettings(context)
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
                    description = "用于模拟点击、长按与滑动，必需。跳转后在列表里找到 AutoPass 开启。",
                    ok = serviceEnabled,
                    onOpen = { Permissions.openAccessibilitySettings(context) }
                )
                PermissionRow(
                    title = "悬浮窗",
                    description = "用于运行控制条与准星取点，必需",
                    ok = overlayGranted,
                    onOpen = { Permissions.openOverlaySettings(context) }
                )
                PermissionRow(
                    title = "通知",
                    description = "运行结束提醒，可选",
                    ok = notificationsOn,
                    onOpen = { requestNotification() },
                    secondaryText = "通知设置",
                    onSecondary = { Permissions.openNotificationSettings(context) }
                )
                PermissionRow(
                    title = "电池优化",
                    description = "建议设为「不优化」，否则长任务可能被系统杀死",
                    ok = batteryIgnored,
                    onOpen = { Permissions.openBatteryOptimizationSettings(context) },
                    secondaryText = "应用详情页",
                    onSecondary = { Permissions.openAppDetails(context) }
                )
                if (Build.VERSION.SDK_INT >= 35 && !serviceEnabled) {
                    PermissionRow(
                        title = "受限设置",
                        description = "侧载安装后无障碍开关可能是灰的。点此进应用详情页，右上角 ⋮ → 允许受限设置。",
                        ok = false,
                        onOpen = { Permissions.openAppDetails(context) }
                    )
                }
                Text(
                    "所有权限都需要在系统设置里手动开启，AutoPass 不会也不能代替你操作。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                SwitchRow(
                    title = "运行时显示点击位置",
                    subtitle = "在屏幕上用一个橙色准星标出当前自动点击的位置",
                    checked = settings.showStepMarker,
                    onCheckedChange = { settings.showStepMarker = it }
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
