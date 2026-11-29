package com.autopass.app.util

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/**
 * 系统设置跳转封装。
 *
 * 说明：
 * - 无障碍没有「按包名直达」的公开 Intent，只能跳到系统无障碍服务列表页，由用户找到 AutoPass 开启。
 * - 悬浮窗有按包名直达的 Intent（API 23+）。
 * - 电池优化的「一键忽略」需要 REQUEST_IGNORE_BATTERY_OPTIMIZATIONS 权限，失败时降级到系统列表页。
 * - Android 15+ 侧载应用的「允许受限设置」没有公开 Intent，只能跳到本应用详情页后由用户点右上角 ⋮ 开启。
 */
object Permissions {

    fun openAccessibilitySettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openOverlaySettings(context: Context) {
        val uri = Uri.parse("package:${context.packageName}")
        runCatching {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, uri)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
            }
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openAppDetails(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** 电池优化：优先弹系统「直接忽略」对话框（一步到位），失败降级到系统列表页 */
    fun openBatteryOptimizationSettings(context: Context) {
        val pkg = context.packageName
        val direct = runCatching {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
        if (!direct) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    /** 通知设置页 */
    fun openNotificationSettings(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                intent.putExtra(Settings.EXTRA_CHANNEL_ID, "autopass_run")
            }
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            openAppDetails(context)
        }
    }

    /** 通知是否可用（API 33+ 需运行时权限，这里统一用兼容性判断） */
    fun isNotificationEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** 是否已被列入「忽略电池优化」名单 */
    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }

    /**
     * AppOpsManager.OPSTRICT_ENABLE 是隐藏 API 常量，公开 SDK 里取不到，
     * 这里直接用它的字面量值（等于 "android:enable_restricted_settings"）。
     */
    private const val OP_ENABLE_RESTRICTED_SETTINGS = "android:enable_restricted_settings"

    /**
     * Android 15+ 侧载应用的「允许受限设置」是否已开启。
     * 未开启时无障碍开关是灰的，用户必须在系统设置的 App 详情页里手动放行。
     */
    fun isRestrictedSettingAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return true
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return true
        return runCatching {
            val mode = appOps.unsafeCheckOpNoThrow(
                OP_ENABLE_RESTRICTED_SETTINGS,
                Process.myUid(),
                context.packageName
            )
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(true)
    }
}
