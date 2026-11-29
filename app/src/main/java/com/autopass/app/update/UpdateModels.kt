package com.autopass.app.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GitHub Releases API（`/releases`）返回体里我们用得到的字段。
 * 其余字段一律忽略，所以服务器加字段不会让 App 崩。
 */
@Serializable
data class GhRelease(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    val body: String? = null,
    val assets: List<GhAsset> = emptyList(),
    /** 草稿：不参与更新检查 */
    val draft: Boolean = false,
    /** 预发布：不参与更新检查 */
    val prerelease: Boolean = false
)

@Serializable
data class GhAsset(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0
)

/** 一个可以安装的新版本 */
data class UpdateInfo(
    /** 归一化后的版本号，例如 0.3.0 */
    val versionName: String,
    /** 原始 tag，例如 v0.3.0 */
    val tagName: String,
    /** APK 下载地址 */
    val apkUrl: String,
    /** Release 页面地址 */
    val releaseUrl: String,
    /** Release 说明（Markdown 原文） */
    val notes: String?,
    /** APK 字节数 */
    val apkSize: Long,
    /** 发布时间 */
    val publishedAt: String
)

/** 检查 / 下载更新的状态机，UI 直接按这个渲染 */
sealed interface UpdateState {
    /** 还没查过 */
    data object Idle : UpdateState

    /** 正在查 GitHub Releases */
    data object Checking : UpdateState

    /** 有新版可装 */
    data class Available(val info: UpdateInfo) : UpdateState

    /** 已是最新 */
    data class UpToDate(val current: String) : UpdateState

    /** 检查失败（网络问题 / 仓库不存在 / 没有 APK 资产） */
    data class Failed(val message: String) : UpdateState

    /** 正在下载 APK */
    data class Downloading(val percent: Int) : UpdateState

    /** 下载完成，等待用户点「安装」 */
    data class ReadyToInstall(val info: UpdateInfo, val apkPath: String) : UpdateState

    /**
     * APK 已下载，但系统还没允许本应用安装未知来源的包。
     *
     * Android 8+ 必须先由用户在系统设置里给「安装未知应用」授权，
     * 否则调起安装器会直接被系统拦掉，用户会看到一个空白的失败页。
     * 单独建模是为了把这一步说清楚，而不是当成「安装失败」。
     */
    data class NeedsInstallPermission(val info: UpdateInfo, val apkPath: String) : UpdateState
}

/** 版本号比较 */
object AppVersion {

    /**
     * 归一化：去掉前缀 `v`、去掉 `-debug` 之类的后缀，只留数字段。
     * `"v0.3.0"` → `"0.3.0"`，`"0.2.0-debug"` → `"0.2.0"`
     */
    fun normalize(raw: String): String {
        var s = raw.trim().removePrefix("v").removePrefix("V")
        val cut = s.indexOf('-')
        if (cut > 0) s = s.substring(0, cut)
        return s
    }

    /**
     * 比较两个版本号：a 比 b 新返回正数，一样返回 0，旧返回负数。
     * 按数字段逐段比，缺省段按 0 处理（`0.3` 与 `0.3.0` 视为相同）。
     */
    fun compare(a: String, b: String): Int {
        val pa = normalize(a).split('.')
        val pb = normalize(b).split('.')
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val va = pa.getOrNull(i)?.trim()?.toIntOrNull() ?: 0
            val vb = pb.getOrNull(i)?.trim()?.toIntOrNull() ?: 0
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
