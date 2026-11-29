package com.autopass.app.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * 检查更新的状态中枢。
 *
 * 悬浮面板和启动页共用同一份状态：任一处发起检查，两边都能看到进度和结果。
 * 只有用户主动点「检查更新」时才会发起网络请求，App 平时不做任何联网动作。
 */
object UpdateController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** 查 GitHub Releases，比对版本号 */
    fun check(context: Context) {
        val cur = _state.value
        if (cur is UpdateState.Checking || cur is UpdateState.Downloading) return
        _state.value = UpdateState.Checking
        val app = context.applicationContext
        scope.launch {
            try {
                val current = currentVersion(app)
                val info = UpdateChecker.fetchLatest(current)
                _state.value = UpdateState.Available(info)
            } catch (e: UpdateException) {
                _state.value = if (e.upToDate) {
                    UpdateState.UpToDate(currentVersion(app))
                } else {
                    UpdateState.Failed(e.message ?: "检查失败")
                }
            } catch (e: Exception) {
                _state.value = UpdateState.Failed(e.message ?: "检查失败")
            }
        }
    }

    /** 下载 APK，progress 回调在 [UpdateState.Downloading] 里 */
    fun download(context: Context, info: UpdateInfo) {
        if (_state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Downloading(0)
        val app = context.applicationContext
        scope.launch {
            try {
                val dir = File(app.filesDir, "updates")
                val name = "autopass-${info.versionName}.apk"
                val file = UpdateChecker.download(info.apkUrl, dir, name) { percent ->
                    _state.value = UpdateState.Downloading(percent)
                }
                _state.value = UpdateState.ReadyToInstall(info, file.absolutePath)
            } catch (e: Exception) {
                _state.value = UpdateState.Failed(e.message ?: "下载失败")
            }
        }
    }

    /**
     * 调起系统安装器。
     * @return true = 已打开安装界面；false = 需要用户先去授权「安装未知应用」
     */
    fun install(context: Context, apkPath: String, info: UpdateInfo): Boolean {
        val file = File(apkPath)
        if (!file.exists()) {
            _state.value = UpdateState.Failed("安装包不存在，请重新下载")
            return false
        }
        val app = context.applicationContext

        // Android 8+ 需要用户先授权「安装未知应用」
        if (!canInstallPackages(app)) {
            // 说清楚要去哪、回来怎么继续，别把用户扔进设置页就不管了
            _state.value = UpdateState.NeedsInstallPermission(info, apkPath)
            val i = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${app.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try {
                app.startActivity(i)
                false
            } catch (e: Exception) {
                false
            }
        }

        val uri = try {
            FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        } catch (e: Exception) {
            _state.value = UpdateState.Failed("无法读取安装包")
            return false
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            app.startActivity(intent)
            true
        } catch (e: Exception) {
            _state.value = UpdateState.Failed("无法打开安装界面")
            false
        }
    }

    /** 回到初始状态（关闭提示时调用） */
    fun reset() {
        _state.value = UpdateState.Idle
    }

    /**
     * 状态机上的「主操作」：UI 只要把当前状态丢进来就行，
     * 不用自己判断该检查、该下载还是该安装。
     */
    fun act(context: Context, state: UpdateState) {
        when (state) {
            is UpdateState.Available -> download(context, state.info)
            is UpdateState.ReadyToInstall -> install(context, state.apkPath, state.info)
            // 已经授权过一次了；没授权的话 install() 会再把状态设回 NeedsInstallPermission
            is UpdateState.NeedsInstallPermission -> install(context, state.apkPath, state.info)
            else -> check(context)
        }
    }

    /**
     * 系统是否允许本应用安装未知来源的包。
     * Android 8 以下没有这个限制，一律视为允许。
     */
    fun canInstallPackages(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return try {
            context.applicationContext.packageManager.canRequestPackageInstalls()
        } catch (e: Exception) {
            true
        }
    }

    /** 当前版本号（debug 包会带 -debug 后缀，比对时会自动去掉） */
    fun currentVersion(context: Context): String {
        return try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName ?: "0"
        } catch (e: Exception) {
            "0"
        }
    }
}
