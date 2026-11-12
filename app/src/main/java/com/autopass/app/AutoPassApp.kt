package com.autopass.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.autopass.app.data.Settings
import com.autopass.app.data.Store

class AutoPassApp : Application() {

    val store: Store by lazy { Store(this) }
    val settings: Settings by lazy { Settings(this) }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_RUN,
            "运行状态",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "显示自动流程的运行状态"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)

        // 悬浮面板常驻通知（前台服务需要）
        val floatChannel = NotificationChannel(
            CHANNEL_FLOAT,
            "悬浮面板",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "悬浮面板运行时常驻通知"
            setShowBadge(false)
        }
        nm.createNotificationChannel(floatChannel)
    }

    companion object {
        const val CHANNEL_RUN = "autopass_run"
        const val CHANNEL_FLOAT = "autopass_float"
    }
}
