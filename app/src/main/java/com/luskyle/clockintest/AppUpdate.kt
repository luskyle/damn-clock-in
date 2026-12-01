package com.luskyle.clockintest

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal data class UpdateAsset(val version: String, val url: String, val bytes: Long, val sha256: String)

internal interface UpdateSource {
    fun check(installed: String): UpdateAsset?
    fun download(asset: UpdateAsset, directory: File, progress: (Int) -> Unit): File
}

internal object GitHubUpdates : UpdateSource {
    private const val repository = "luskyle/damn-clock-in"
    private const val maxApkBytes = 50L * 1024 * 1024
    private val digestFormat = Regex("sha256:[0-9a-f]{64}")
    private val tagFormat = Regex("""v(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)""")

    override fun check(installed: String): UpdateAsset? =
        request("https://api.github.com/repos/$repository/releases?per_page=100", "application/vnd.github+json") {
            val payload = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                if (payload.size() + count > 4 * 1024 * 1024) throw IOException("GitHub 发布列表过大")
                payload.write(buffer, 0, count)
            }
            select(JSONArray(payload.toString("UTF-8")), installed)
        }

    private data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
        override fun compareTo(other: Version): Int =
            compareValuesBy(this, other, Version::major, Version::minor, Version::patch)
    }

    private fun version(tag: String): Version? {
        val parts = tagFormat.matchEntire(tag)?.groupValues ?: return null
        return Version(parts[1].toIntOrNull() ?: return null, parts[2].toIntOrNull() ?: return null,
            parts[3].toIntOrNull() ?: return null)
    }

    internal fun select(releases: JSONArray, installed: String): UpdateAsset? {
        val current = version("v$installed") ?: throw IOException("本机版本号格式不支持在线更新")
        val latest = (0 until releases.length()).mapNotNull { index ->
            val release = releases.getJSONObject(index)
            if (release.optBoolean("draft")) return@mapNotNull null
            val tag = release.optString("tag_name")
            version(tag)?.takeIf { it > current }?.let { Triple(it, tag, release) }
        }.maxByOrNull { it.first } ?: return null
        val (_, tag, release) = latest
        val name = "damn-clock-in-${tag.drop(1)}-update.apk"
        val expectedUrl = "https://github.com/$repository/releases/download/$tag/$name"
        val assets = release.getJSONArray("assets")
        for (index in 0 until assets.length()) {
            val asset = assets.getJSONObject(index)
            if (asset.optString("name") != name || asset.optString("state") != "uploaded") continue
            val url = asset.optString("browser_download_url")
            val size = asset.optLong("size")
            val digest = asset.optString("digest")
            if (url != expectedUrl || size !in 1..maxApkBytes || !digestFormat.matches(digest)) {
                throw IOException("$tag 的安装包发布信息无效")
            }
            return UpdateAsset(tag.drop(1), url, size, digest.removePrefix("sha256:"))
        }
        throw IOException("$tag 已发布，但未提供可覆盖安装的更新包")
    }

    override fun download(asset: UpdateAsset, directory: File, progress: (Int) -> Unit): File {
        if (!directory.mkdirs() && !directory.isDirectory) throw IOException("无法创建更新缓存")
        val partial = File.createTempFile("download-", ".part", directory)
        val apk = File(directory, "${asset.sha256}.apk")
        try {
            request(asset.url, "application/octet-stream") { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    var lastPercent = -1
                    while (true) {
                        if (Thread.currentThread().isInterrupted) throw IOException("下载已取消")
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > asset.bytes) throw IOException("更新包超过发布大小")
                        output.write(buffer, 0, read)
                        val percent = (total * 100 / asset.bytes).toInt()
                        if (percent != lastPercent) {
                            progress(percent)
                            lastPercent = percent
                        }
                    }
                }
            }
            verifyDigest(partial, asset)
            Files.move(partial.toPath(), apk.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
            return apk
        } finally {
            Files.deleteIfExists(partial.toPath())
        }
    }

    private fun <T> request(address: String, accept: String, read: (java.io.InputStream) -> T): T {
        var url = URL(address)
        repeat(5) {
            if (url.protocol != "https" || url.host !in setOf(
                    "api.github.com", "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"
                ) || url.userInfo != null || url.port !in setOf(-1, 443)) {
                throw IOException("更新服务器地址不受信任")
            }
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 12_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("Accept", accept)
                connection.setRequestProperty("User-Agent", "damn-clock-in Android updater")
                when (val status = connection.responseCode) {
                    200 -> return connection.inputStream.use(read)
                    301, 302, 303, 307, 308 -> url = URL(url,
                        connection.getHeaderField("Location") ?: throw IOException("GitHub 未返回下载地址"))
                    403, 429 -> throw IOException("GitHub 暂时限制访问，请稍后再试（HTTP $status）")
                    else -> throw IOException("GitHub 请求失败（HTTP $status）")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("GitHub 重定向次数过多")
    }
}

internal fun verifyDigest(apk: File, asset: UpdateAsset) {
    if (apk.length() != asset.bytes) throw IOException("安装包大小不符，请重新下载")
    val digest = MessageDigest.getInstance("SHA-256")
    apk.inputStream().use { input ->
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    if (digest.digest().joinToString("") { "%02x".format(it) } != asset.sha256) {
        throw IOException("安装包 SHA-256 校验失败，请重新下载")
    }
}

@Suppress("DEPRECATION")
internal fun installedUpdateInfo(context: Context): PackageInfo =
    context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)

@Suppress("DEPRECATION")
internal fun verifyUpdate(context: Context, apk: File, asset: UpdateAsset) {
    verifyDigest(apk, asset)
    val installed = installedUpdateInfo(context)
    val archive = context.packageManager.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        ?: throw IOException("Android 无法识别下载的安装包")
    if (archive.packageName != installed.packageName || archive.versionName != asset.version ||
        archive.longVersionCode <= installed.longVersionCode) {
        throw IOException("安装包的应用或版本与更新不符")
    }
    val expected = installed.signingInfo?.apkContentsSigners?.toSet().orEmpty()
    if (expected.isEmpty() || archive.signingInfo?.apkContentsSigners?.toSet() != expected) {
        throw IOException("安装包签名与本机版本不同，无法覆盖；请勿卸载现有应用")
    }
}
