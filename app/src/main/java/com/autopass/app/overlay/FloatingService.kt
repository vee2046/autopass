package com.autopass.app.overlay

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.autopass.app.AutoPassApp
import com.autopass.app.R

/**
 * 悬浮管理器的前台服务。
 *
 * 为什么用前台服务：
 * App 退到后台后，Activity 所在的进程随时可能被系统回收，
 * 悬浮窗口会一起消失。用前台服务把进程「钉住」，悬浮层才能稳定接管。
 */
class FloatingService : Service() {

    private var manager: FloatingManager? = null
    private lateinit var host: OverlayHost

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIF_ID, buildNotification())
        host = OverlayHost(applicationContext)
        host.start()
        manager = FloatingManager(applicationContext, host)
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> manager?.hidePanel()
            else -> manager?.showPanel()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        instance = null
        manager?.hidePanel()
        runCatching { host.stop() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    fun showPanel() = manager?.showPanel() ?: Unit

    /** reset=false 时保留「正在编辑哪个流程」等状态，回前台处理完输入后还能回到原界面 */
    fun hidePanel(reset: Boolean = true) = manager?.hidePanel(reset) ?: Unit

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, AutoPassApp.CHANNEL_FLOAT)
            .setSmallIcon(R.drawable.ic_stat_autopass)
            .setContentTitle("AutoPass 悬浮面板运行中")
            .setContentText("点击可回到 AutoPass 管理流程")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(
                android.app.PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, com.autopass.app.MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()

    companion object {
        const val ACTION_HIDE = "com.autopass.app.HIDE_FLOAT"
        private const val NOTIF_ID = 1002

        @Volatile
        var instance: FloatingService? = null
    }
}
