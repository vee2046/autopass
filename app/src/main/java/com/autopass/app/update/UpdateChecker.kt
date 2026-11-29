package com.autopass.app.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * 只用 JDK 自带的 [HttpURLConnection] 访问 GitHub Releases，
 * 不引入任何网络库（项目约定：不加第三方依赖）。
 */
object UpdateChecker {

    /** GitHub 仓库坐标，改仓库只改这一行 */
    const val GITHUB_REPO = "vee2046/autopass"

    /**
     * 用「发布列表」而不是 `/releases/latest`：
     * 仓库存在但还没有任何 Release 时，latest 会返回 404，
     * 列表接口返回 200 + 空数组，两者才能给出不同的人话提示。
     */
    private const val API_RELEASES = "https://api.github.com/repos/$GITHUB_REPO/releases"
    private const val CONNECT_TIMEOUT = 10_000
    private const val READ_TIMEOUT = 20_000
    private const val UA = "AutoPass-Android"

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 查询 GitHub 上最新的正式版 Release。
     * @return 成功时返回 UpdateInfo；已是最新或出错时抛 [UpdateException]
     */
    suspend fun fetchLatest(currentVersion: String): UpdateInfo = withContext(Dispatchers.IO) {
        val body = getText(API_RELEASES)
        val releases = try {
            json.decodeFromString<List<GhRelease>>(body)
        } catch (e: Exception) {
            throw UpdateException("GitHub 返回的数据无法解析")
        }

        // 跳过草稿和预发布，取剩下的第一个（列表按发布时间倒序）
        val release = releases.firstOrNull { !it.draft && !it.prerelease }
            ?: throw UpdateException("仓库里还没有发布正式版本")

        val asset = pickApk(release.assets)
            ?: throw UpdateException("${release.tagName} 里没有 APK 附件")

        val latestVersion = AppVersion.normalize(release.tagName)
        if (AppVersion.compare(latestVersion, currentVersion) <= 0) {
            throw UpdateException("已是最新版本（$currentVersion）", upToDate = true)
        }

        UpdateInfo(
            versionName = latestVersion,
            tagName = release.tagName,
            apkUrl = asset.browserDownloadUrl,
            releaseUrl = release.htmlUrl,
            notes = release.body?.takeIf { it.isNotBlank() },
            apkSize = asset.size,
            publishedAt = release.publishedAt
        )
    }

    /**
     * 下载 APK 到 [destDir]。
     * @param onProgress 0..100
     */
    suspend fun download(
        url: String,
        destDir: File,
        fileName: String,
        onProgress: (Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        if (!destDir.exists()) destDir.mkdirs()
        val dest = File(destDir, fileName)
        // 旧文件先删，否则断点残留会让安装失败
        if (dest.exists()) dest.delete()

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT
            readTimeout = 60_000
            setRequestProperty("User-Agent", UA)
            instanceFollowRedirects = true
        }
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw UpdateException("下载失败：${describeHttpCode(code, "下载")}")
            }
            val total = conn.contentLength
            var downloaded = 0L
            var lastPercent = -1

            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val percent = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                    output.flush()
                }
            }
            if (dest.length() <= 0L) throw UpdateException("下载得到空文件")
            dest
        } catch (e: UpdateException) {
            dest.delete()
            throw e
        } catch (e: Exception) {
            dest.delete()
            throw UpdateException(friendlyNetworkMessage(e, "下载失败"))
        } finally {
            conn.disconnect()
        }
    }

    /** 选 APK 资产：排除 debug 包，多个时取最大的那个（通常是通用包） */
    private fun pickApk(assets: List<GhAsset>): GhAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apks.isEmpty()) return null
        val release = apks.filterNot { it.name.contains("debug", ignoreCase = true) }
        val pool = if (release.isNotEmpty()) release else apks
        return pool.maxByOrNull { it.size }
    }

    /** GET 一个 URL 并返回正文；失败时抛带人话文案的 [UpdateException] */
    private fun getText(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT
            readTimeout = READ_TIMEOUT
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", UA)
        }
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw UpdateException(describeHttpCode(code, "检查更新"))
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } catch (e: UpdateException) {
            throw e
        } catch (e: Exception) {
            throw UpdateException(friendlyNetworkMessage(e, "检查更新失败"))
        } finally {
            conn.disconnect()
        }
    }

    /** 把 HTTP 状态码翻译成用户看得懂的话 */
    private fun describeHttpCode(code: Int, action: String): String = when (code) {
        404 -> "找不到 GitHub 仓库 $GITHUB_REPO（仓库可能还没建，或不是公开仓库）"
        403, 429 -> "GitHub 拒绝了这次请求（可能触发了频率限制），稍后再试"
        401 -> "GitHub 要求鉴权，请检查仓库配置"
        in 500..599 -> "$action 失败：GitHub 服务暂时异常（HTTP $code），稍后再试"
        else -> "$action 失败：GitHub 返回 HTTP $code"
    }

    /** 把底层网络异常翻译成用户看得懂的话 */
    private fun friendlyNetworkMessage(e: Exception, fallback: String): String = when (e) {
        is UnknownHostException -> "连不上 GitHub，请检查网络连接"
        is SocketTimeoutException -> "连接超时，请检查网络后重试"
        is SSLException -> "安全连接失败，请检查网络环境"
        else -> e.message?.takeIf { it.isNotBlank() } ?: fallback
    }
}

/** 检查 / 下载过程中的可读错误 */
class UpdateException(
    message: String,
    /** true 表示不是错误，而是「已是最新」 */
    val upToDate: Boolean = false
) : Exception(message)
