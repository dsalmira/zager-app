package com.zager.app.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FileMeta(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String
)

object FileUtils {
    fun inspectUri(context: Context, uri: Uri): FileMeta {
        var name = "tep_dinh_kem"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        val rawMime = context.contentResolver.getType(uri)
        val mime = if (rawMime.isNullOrBlank() || rawMime == "application/octet-stream") {
            when (name.substringAfterLast('.', "").ifBlank { uri.path?.substringAfterLast('.', "").orEmpty() }.lowercase()) {
                "mp4", "m4v", "mov" -> "video/mp4"
                "webm", "mkv" -> "video/webm"
                "m4a", "aac" -> "audio/mp4"
                "mp3" -> "audio/mpeg"
                "ogg", "opus" -> "audio/ogg"
                "wav" -> "audio/wav"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                else -> rawMime ?: "application/octet-stream"
            }
        } else rawMime
        return FileMeta(uri.toString(), name, size, mime)
    }

    fun openDownloadsOutputStream(context: Context, fileName: String, mimeType: String): OutputStream? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Zager")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            uri?.let { context.contentResolver.openOutputStream(it) }
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Zager")
            dir.mkdirs()
            File(dir, fileName).outputStream()
        }
    }

    fun createCameraPhotoUri(context: Context): Pair<Uri, File> {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(context.cacheDir, "ZAGER_IMG_$timestamp.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return uri to file
    }

    fun openExternalUrl(context: Context, url: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    suspend fun saveUrlToDownloads(
        context: Context,
        url: String,
        fileName: String,
        mimeType: String = "application/octet-stream"
    ): Result<Unit> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            try {
                if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
                val out = openDownloadsOutputStream(context, fileName, mimeType)
                    ?: error("Không thể mở thư mục Tải xuống")
                connection.inputStream.use { input ->
                    out.use { output -> input.copyTo(output) }
                }
            } finally {
                connection.disconnect()
            }
            Unit
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openUnknownAppSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            runCatching { context.startActivity(intent) }
        }
    }

    private const val UPDATE_APK_FILE = "zager_update.apk"
    private const val UPDATE_APK_PART_FILE = "zager_update.apk.part"

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyApkPackage(context: Context, apkFile: File, minVersionCode: Int = 0): Boolean {
        return runCatching {
            if (!apkFile.exists() || apkFile.length() < 1024L) return@runCatching false
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            } ?: return@runCatching false
            if (info.packageName != context.packageName) return@runCatching false
            val apkCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode.toInt()
            else @Suppress("DEPRECATION") info.versionCode
            if (minVersionCode > 0 && apkCode < minVersionCode) return@runCatching false
            true
        }.getOrDefault(false)
    }

    fun getCachedValidUpdateApk(
        context: Context,
        expectedVersionCode: Int,
        expectedSha256: String = ""
    ): File? {
        val file = File(context.cacheDir, UPDATE_APK_FILE)
        if (!file.exists() || file.length() < 1024L) return null
        val cleanSha = expectedSha256.trim().lowercase(Locale.US)
        if (cleanSha.length == 64) {
            val actualSha = runCatching { sha256Hex(file) }.getOrNull() ?: return null
            if (actualSha != cleanSha) {
                file.delete()
                return null
            }
        }
        if (!verifyApkPackage(context, file, expectedVersionCode)) {
            file.delete()
            return null
        }
        return file
    }

    fun clearCachedUpdateApk(context: Context) {
        runCatching { File(context.cacheDir, UPDATE_APK_FILE).delete() }
        runCatching { File(context.cacheDir, UPDATE_APK_PART_FILE).delete() }
    }

    suspend fun downloadApkToCacheWithProgress(
        context: Context,
        url: String,
        expectedSha256: String = "",
        minVersionCode: Int = 0,
        appVersionName: String = "",
        onProgress: (Float, Long, Long) -> Unit
    ): Result<File> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val tempFile = File(context.cacheDir, UPDATE_APK_PART_FILE)
        val finalFile = File(context.cacheDir, UPDATE_APK_FILE)
        if (tempFile.exists()) tempFile.delete()
        try {
            var currentUrl = url.trim()
            var connection: java.net.HttpURLConnection? = null
            for (hop in 0..6) {
                val c = (java.net.URL(currentUrl).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    instanceFollowRedirects = false
                    setRequestProperty(
                        "User-Agent",
                        if (appVersionName.isNotBlank()) "ZagerAndroid/$appVersionName" else "ZagerAndroid"
                    )
                    setRequestProperty("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                }
                val code = c.responseCode
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) error("HTTP $code")
                    currentUrl = java.net.URL(java.net.URL(currentUrl), loc).toString()
                    continue
                }
                connection = c
                break
            }
            val conn = connection ?: error("Quá nhiều chuyển hướng")
            try {
                if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                val contentType = (conn.contentType ?: "").lowercase(Locale.US)
                if (contentType.contains("text/html")) error("NOT_APK")
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    tempFile.outputStream().use { output ->
                        val buf = ByteArray(32 * 1024)
                        var copied = 0L
                        var lastReport = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read < 0) break
                            output.write(buf, 0, read)
                            copied += read
                            val now = System.currentTimeMillis()
                            if (now - lastReport >= 120L) {
                                lastReport = now
                                val p = if (total > 0L) (copied.toFloat() / total.toFloat()).coerceIn(0f, 1f) else -1f
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                    onProgress(p, copied, total)
                                }
                            }
                        }
                    }
                }
                // Verify ZIP/APK magic header (PK)
                val magic = ByteArray(2)
                val magicRead = tempFile.inputStream().use { it.read(magic) }
                if (magicRead < 2 || magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte()) {
                    tempFile.delete()
                    error("NOT_APK")
                }
                // Verify optional SHA-256 checksum
                val cleanSha = expectedSha256.trim().lowercase(Locale.US)
                if (cleanSha.length == 64) {
                    val actualSha = sha256Hex(tempFile)
                    if (actualSha != cleanSha) {
                        tempFile.delete()
                        error("CHECKSUM_MISMATCH")
                    }
                }
                // Verify Android package name and versionCode
                if (!verifyApkPackage(context, tempFile, minVersionCode)) {
                    tempFile.delete()
                    error("INVALID_APK")
                }
                if (finalFile.exists()) finalFile.delete()
                if (!tempFile.renameTo(finalFile)) {
                    tempFile.copyTo(finalFile, overwrite = true)
                    tempFile.delete()
                }
                val finalSize = finalFile.length()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onProgress(1f, finalSize, finalSize)
                }
                Result.success(finalFile)
            } finally {
                conn.disconnect()
            }
        } catch (ce: CancellationException) {
            tempFile.delete()
            throw ce
        } catch (t: Throwable) {
            tempFile.delete()
            Result.failure(t)
        }
    }

    private val videoThumbSemaphore = kotlinx.coroutines.sync.Semaphore(1)

    suspend fun getOrCreateVideoThumbnail(
        context: Context,
        videoUrl: String
    ): Pair<File, Long>? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val key = videoUrl.substringBefore("?").hashCode().toUInt().toString()
        val jpgFile = File(context.cacheDir, "vthumb_$key.jpg")
        val durFile = File(context.cacheDir, "vthumb_$key.dur")
        if (jpgFile.exists() && jpgFile.length() > 0L) {
            val cachedDur = if (durFile.exists()) durFile.readText().trim().toLongOrNull() ?: 0L else 0L
            return@withContext jpgFile to cachedDur
        }
        videoThumbSemaphore.acquire()
        try {
            if (jpgFile.exists() && jpgFile.length() > 0L) {
                val cachedDur = if (durFile.exists()) durFile.readText().trim().toLongOrNull() ?: 0L else 0L
                return@withContext jpgFile to cachedDur
            }
            runCatching {
                val retriever = android.media.MediaMetadataRetriever()
                try {
                    retriever.setDataSource(videoUrl, emptyMap())
                    val durMs = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    val rawFrame = retriever.getFrameAtTime(0L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.frameAtTime
                        ?: return@runCatching null
                    val maxW = 360f
                    val scale = minOf(1f, maxW / rawFrame.width.coerceAtLeast(1))
                    val scaled = if (scale < 1f) {
                        Bitmap.createScaledBitmap(
                            rawFrame,
                            (rawFrame.width * scale).toInt().coerceAtLeast(1),
                            (rawFrame.height * scale).toInt().coerceAtLeast(1),
                            true
                        )
                    } else rawFrame
                    jpgFile.outputStream().use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 74, out)
                    }
                    durFile.writeText(durMs.toString())
                    if (scaled !== rawFrame) scaled.recycle()
                    rawFrame.recycle()
                    jpgFile to durMs
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()
        } finally {
            videoThumbSemaphore.release()
        }
    }

    suspend fun createLocalVideoThumbnailFile(
        context: Context,
        videoUri: Uri
    ): File? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, videoUri)
                val rawFrame = retriever.getFrameAtTime(100_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                    ?: return@runCatching null
                val maxW = 400f
                val scale = minOf(1f, maxW / rawFrame.width.coerceAtLeast(1))
                val scaled = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        rawFrame,
                        (rawFrame.width * scale).toInt().coerceAtLeast(1),
                        (rawFrame.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else rawFrame
                val outFile = File(context.cacheDir, "vthumb_${System.currentTimeMillis()}.jpg")
                outFile.outputStream().use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 76, out)
                }
                if (scaled !== rawFrame) scaled.recycle()
                rawFrame.recycle()
                outFile
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull()
    }

    fun installApk(context: Context, apkFile: File): Boolean {
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    suspend fun downloadUrlToCacheFile(
        context: Context,
        url: String,
        fileName: String
    ): Result<File> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val target = File(context.cacheDir, "media_${url.hashCode().toUInt()}_$safeName")
            if (target.exists() && target.length() > 0) return@runCatching target
            val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            try {
                if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
                connection.inputStream.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            } finally {
                connection.disconnect()
            }
            target
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Không rõ dung lượng"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        val tb = gb * 1024.0
        return when {
            bytes >= tb -> String.format(Locale.US, "%.2f TB", bytes / tb)
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    private val timeHmFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    private val timeDmFormat = ThreadLocal.withInitial { SimpleDateFormat("dd/MM", Locale.getDefault()) }
    private val fullDtFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm • dd/MM/yyyy", Locale.getDefault()) }

    fun formatTimeShort(timestamp: Long): String {
        val now = System.currentTimeMillis()
        val diff = now - timestamp
        return when {
            diff < 60_000L -> "Vừa xong"
            diff < 3_600_000L -> "${diff / 60_000L} phút"
            diff < 86_400_000L -> timeHmFormat.get()!!.format(Date(timestamp))
            else -> timeDmFormat.get()!!.format(Date(timestamp))
        }
    }

    fun formatFullDateTime(timestamp: Long): String {
        return fullDtFormat.get()!!.format(Date(timestamp))
    }

    fun formatClockHm(timestamp: Long): String {
        return timeHmFormat.get()!!.format(Date(timestamp))
    }
}
