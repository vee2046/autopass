package com.autopass.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.autopass.app.update.AppVersion
import com.autopass.app.update.UpdateController
import com.autopass.app.update.UpdateState
import com.autopass.app.ui.theme.AppColors

/**
 * 检查更新的状态 → 文案。
 *
 * 悬浮设置面板和启动页都要显示同一份状态，
 * 把映射收敛在这里，避免两处文案漂移。
 */
object UpdateUi {

    /** 状态说明；null 表示当前没有需要展示的状态 */
    fun statusText(state: UpdateState, currentVersion: String): String? = when (state) {
        is UpdateState.Idle -> null
        is UpdateState.Checking -> "正在检查…"
        is UpdateState.UpToDate -> "已是最新 $currentVersion"
        is UpdateState.Available -> "发现新版本 ${state.info.versionName}"
        is UpdateState.Downloading -> "下载中 ${state.percent}%"
        is UpdateState.ReadyToInstall -> "已下载 ${state.info.versionName}"
        // 权限状态由 UI 层按实时权限覆盖，这里只负责「包已经下好了」这层事实
        is UpdateState.NeedsInstallPermission -> "已下载 ${state.info.versionName}"
        is UpdateState.Failed -> state.message
    }

    /** 主操作按钮文案；null 表示这一步不显示按钮 */
    fun actionLabel(state: UpdateState): String? = when (state) {
        is UpdateState.Idle -> "检查"
        is UpdateState.Checking -> null
        is UpdateState.UpToDate -> "重新检查"
        is UpdateState.Available -> "下载"
        is UpdateState.Downloading -> null
        is UpdateState.ReadyToInstall -> "安装"
        is UpdateState.NeedsInstallPermission -> "安装"
        is UpdateState.Failed -> "重试"
    }

    /** 状态色：失败红、可用新版本用品牌蓝、其余次要文字色 */
    fun isError(state: UpdateState): Boolean = state is UpdateState.Failed

    /** 是否有新版本可装（决定是否显示版本号对比） */
    fun hasUpdate(state: UpdateState): Boolean =
        state is UpdateState.Available ||
            state is UpdateState.ReadyToInstall ||
            state is UpdateState.NeedsInstallPermission

    /** 有新版本时的目标版本号 */
    fun targetVersion(state: UpdateState): String? = when (state) {
        is UpdateState.Available -> state.info.versionName
        is UpdateState.ReadyToInstall -> state.info.versionName
        is UpdateState.NeedsInstallPermission -> state.info.versionName
        else -> null
    }
}

/**
 * 「检查更新」一行：左边状态，右边操作按钮。
 * 悬浮设置面板和启动页共用这一份实现。
 */
@Composable
fun UpdateRow(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val state by UpdateController.state.collectAsState()
    val c = AppColors.current
    val current = remember(context) { UpdateController.currentVersion(context) }
    val currentNorm = AppVersion.normalize(current)
    val status = UpdateUi.statusText(state, currentNorm)
    val action = UpdateUi.actionLabel(state)
    val target = UpdateUi.targetVersion(state)

    // 用户可能刚从系统设置里授权完「安装未知应用」再回来，
    // 权限状态变了，按钮文案就得跟着变，否则会一直显示「去授权」把人绕进去。
    // 所以监听一次 ON_RESUME，回到前台就重新读一次权限。
    val lifecycleOwner = LocalLifecycleOwner.current
    var permRefresh by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            // Activity 回到前台会走 ON_START / ON_RESUME；
            // 悬浮层的宿主只到 STARTED，所以两个都听
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                permRefresh++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val permissionGranted = remember(state, context, permRefresh) {
        UpdateController.canInstallPackages(context)
    }
    // 包已经下好、但系统还没允许本应用安装未知来源的包：
    // 这一刻要先把用户送去授权，不能直接调安装器（会被系统静默拦掉）
    val blocked = !permissionGranted &&
        (state is UpdateState.ReadyToInstall || state is UpdateState.NeedsInstallPermission)
    val statusText = if (blocked) {
        "请先允许「安装未知应用」，再回来安装"
    } else {
        status
    }
    val actionText = if (blocked) "去授权" else action

    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                statusText ?: "当前版本 $currentNorm",
                fontSize = 12.sp,
                color = if (UpdateUi.isError(state)) c.danger else c.text2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (target != null) {
                Text(
                    "$currentNorm → $target",
                    fontSize = 11.sp,
                    color = c.text3,
                    maxLines = 1
                )
            }
        }
        if (actionText != null) {
            Box(
                Modifier
                    .heightIn(min = 32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, c.brand.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .clickable { UpdateController.act(context, state) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    actionText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.brand
                )
            }
        }
    }
}

/** 供需要背景块的地方复用（例如启动页的更新卡片） */
@Composable
fun UpdateRowSurface(modifier: Modifier = Modifier) {
    val c = AppColors.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.surface1.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        UpdateRow()
    }
}
