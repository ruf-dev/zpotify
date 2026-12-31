package ru.zpotify

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject

private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 60_000
private const val BUFFER_SIZE = 64 * 1024
private const val PERCENT_MAX = 100
private const val SHA256_HEX_LENGTH = 64
private const val SHA256_PREFIX_LENGTH = 12
private const val BYTE_MASK = 0xff
private val HTTP_SUCCESS_RANGE = 200..299

data class ApkRelease(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
)

internal fun parseApkReleaseJson(raw: String): ApkRelease {
    val json = JSONObject(raw)
    val versionCode = json.optInt("versionCode", 0)
    val apkUrl = json.optString("apkUrl", "").trim()
    require(versionCode > 0) { "Manifest versionCode must be positive" }
    require(apkUrl.startsWith("http://") || apkUrl.startsWith("https://")) { "Manifest apkUrl must be http(s)" }
    val sha256 = json.optString("sha256", "").trim().lowercase()
    require(sha256.isEmpty() || sha256.length == SHA256_HEX_LENGTH) { "Manifest sha256 malformed" }
    return ApkRelease(
        versionCode = versionCode,
        versionName = json.optString("versionName", "0.0.0"),
        apkUrl = apkUrl,
        sha256 = sha256,
        sizeBytes = json.optLong("sizeBytes", 0L),
    )
}

interface DevUpdateClient {
    suspend fun fetchRelease(): ApkRelease

    suspend fun downloadApk(
        release: ApkRelease,
        targetDir: File,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File

    fun findCachedApk(
        release: ApkRelease,
        targetDir: File,
    ): File?
}

class HttpDevUpdateClient
    @Inject
    constructor() : DevUpdateClient {
        override suspend fun fetchRelease(): ApkRelease =
            withContext(Dispatchers.IO) {
                val manifestUrl = BuildConfig.UPDATE_MANIFEST_URL
                val separator = if ('?' in manifestUrl) '&' else '?'
                val connection = openConnection("$manifestUrl${separator}t=${System.currentTimeMillis()}")
                try {
                    connection.setRequestProperty("Cache-Control", "no-cache")
                    val code = connection.responseCode
                    if (code !in HTTP_SUCCESS_RANGE) throw IOException("Manifest HTTP $code")
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    parseApkReleaseJson(body)
                } finally {
                    connection.disconnect()
                }
            }

        override suspend fun downloadApk(
            release: ApkRelease,
            targetDir: File,
            onProgress: (Int, Long, Long) -> Unit,
        ): File =
            withContext(Dispatchers.IO) {
                targetDir.mkdirs()
                cleanupPartFiles(targetDir)
                val target = targetFile(release, targetDir)
                val part = File(targetDir, target.name + ".part")
                if (part.exists()) part.delete()
                val connection = openConnection(release.apkUrl)
                try {
                    val code = connection.responseCode
                    if (code !in HTTP_SUCCESS_RANGE) throw IOException("APK HTTP $code")
                    val total = connection.contentLengthLong.takeIf { it > 0L } ?: release.sizeBytes
                    val digest = MessageDigest.getInstance("SHA-256")
                    val downloaded =
                        connection.inputStream.use { input ->
                            writeStream(input, part, digest, total, onProgress)
                        }
                    val hex = digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and BYTE_MASK) }
                    if (release.sha256.isNotEmpty() && !hex.equals(release.sha256, ignoreCase = true)) {
                        part.delete()
                        throw IOException("APK checksum mismatch")
                    }
                    if (target.exists()) target.delete()
                    if (!part.renameTo(target)) throw IOException("Failed to finalize APK file")
                    cleanupOldApks(targetDir, keep = target)
                    onProgress(PERCENT_MAX, downloaded, total)
                    target
                } catch (e: CancellationException) {
                    part.delete()
                    throw e
                } catch (e: IOException) {
                    part.delete()
                    throw e
                } finally {
                    connection.disconnect()
                }
            }

        override fun findCachedApk(
            release: ApkRelease,
            targetDir: File,
        ): File? {
            val candidate = targetFile(release, targetDir)
            return if (isCachedFileValid(candidate, release.sha256)) candidate else null
        }

        private fun isCachedFileValid(
            file: File,
            expectedSha256: String,
        ): Boolean {
            if (!file.isFile || file.length() <= 0L) return false
            if (expectedSha256.isEmpty()) return true
            return runCatching { sha256Of(file).equals(expectedSha256, ignoreCase = true) }.getOrDefault(false)
        }

        private suspend fun writeStream(
            input: InputStream,
            part: File,
            digest: MessageDigest,
            total: Long,
            onProgress: (Int, Long, Long) -> Unit,
        ): Long {
            var downloaded = 0L
            var lastPercent = -1
            FileOutputStream(part).use { output ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    downloaded += read
                    val percent =
                        if (total > 0L) {
                            ((downloaded * PERCENT_MAX) / total).toInt().coerceIn(0, PERCENT_MAX)
                        } else {
                            0
                        }
                    if (percent != lastPercent) {
                        lastPercent = percent
                        onProgress(percent, downloaded, total)
                    }
                }
                output.fd.sync()
            }
            return downloaded
        }

        private fun targetFile(
            release: ApkRelease,
            dir: File,
        ): File {
            val suffix =
                if (release.sha256.length >= SHA256_PREFIX_LENGTH) {
                    release.sha256.take(SHA256_PREFIX_LENGTH)
                } else {
                    "unsigned"
                }
            return File(dir, "zpotify-dev-${release.versionCode}-$suffix.apk")
        }

        private fun openConnection(url: String): HttpURLConnection {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.requestMethod = "GET"
            return connection
        }

        private fun cleanupPartFiles(dir: File) {
            dir.listFiles()?.forEach { file -> if (file.name.endsWith(".part")) file.delete() }
        }

        private fun cleanupOldApks(
            dir: File,
            keep: File,
        ) {
            dir.listFiles()?.forEach { file -> if (file != keep && file.extension == "apk") file.delete() }
        }

        private fun sha256Of(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and BYTE_MASK) }
        }
    }
