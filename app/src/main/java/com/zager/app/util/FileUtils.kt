package com.zager.app.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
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
    fun compressImageForSending(context: Context, source: Uri): Uri {
        val bitmap = context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it) }
            ?: error("Không đọc được ảnh")
        val maxDimension = 1920f
        val scale = minOf(1f, maxDimension / maxOf(bitmap.width, bitmap.height))
        val output = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true) else bitmap
        val file = File(context.cacheDir, "zager_compressed_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { stream -> output.compress(Bitmap.CompressFormat.JPEG, 80, stream) }
        if (output !== bitmap) output.recycle()
        bitmap.recycle()
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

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
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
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
