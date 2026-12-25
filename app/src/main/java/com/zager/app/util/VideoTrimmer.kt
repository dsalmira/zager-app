package com.zager.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

object VideoTrimmer {

    fun getDurationMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Lossless native MP4 trim + optional mute using MediaExtractor/MediaMuxer (no re-encoding, <1s, 0 extra APK size).
     * Returns null on error so callers can safely fall back to sending the original URI.
     */
    suspend fun trimAndMute(
        context: Context,
        sourceUri: Uri,
        startMs: Long,
        endMs: Long,
        muteAudio: Boolean,
        extraRotationDeg: Int = 0
    ): File? = withContext(Dispatchers.IO) {
        val outFile = File(context.cacheDir, "zager_trim_${System.currentTimeMillis()}.mp4")
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            val retriever = MediaMetadataRetriever()
            var rotation = 0
            try {
                retriever.setDataSource(context, sourceUri)
                rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            } finally {
                runCatching { retriever.release() }
            }

            extractor.setDataSource(context, sourceUri, null)
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val finalRotation = ((rotation + extraRotationDeg) % 360 + 360) % 360
            if (finalRotation != 0) muxer.setOrientationHint(finalRotation)

            val trackMap = mutableMapOf<Int, Int>()
            var maxBufferSize = 512 * 1024

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                val isVideo = mime.startsWith("video/")
                val isAudio = mime.startsWith("audio/")
                if (isVideo || (isAudio && !muteAudio)) {
                    extractor.selectTrack(i)
                    trackMap[i] = muxer.addTrack(format)
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        maxBufferSize = maxOf(maxBufferSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                    }
                }
            }

            if (trackMap.isEmpty()) return@withContext null

            muxer.start()
            val startUs = (startMs.coerceAtLeast(0L)) * 1000L
            val endUs = if (endMs > startMs) endMs * 1000L else Long.MAX_VALUE

            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            val buf = ByteBuffer.allocate(maxBufferSize.coerceIn(256 * 1024, 4 * 1024 * 1024))
            val info = MediaCodec.BufferInfo()

            var basePtsUs = -1L
            while (true) {
                info.offset = 0
                info.size = extractor.readSampleData(buf, 0)
                if (info.size < 0) break

                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs > endUs) break

                val srcTrack = extractor.sampleTrackIndex
                val dstTrack = trackMap[srcTrack]
                if (dstTrack != null) {
                    if (basePtsUs < 0L) basePtsUs = sampleTimeUs
                    info.presentationTimeUs = (sampleTimeUs - basePtsUs).coerceAtLeast(0L)
                    info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_SYNC_FRAME
                    } else 0
                    muxer.writeSampleData(dstTrack, buf, info)
                }
                extractor.advance()
            }

            muxer.stop()
            muxer.release()
            muxer = null

            if (outFile.exists() && outFile.length() > 1024L) outFile else {
                outFile.delete()
                null
            }
        } catch (_: Throwable) {
            runCatching { outFile.delete() }
            null
        } finally {
            runCatching { extractor.release() }
            runCatching { muxer?.release() }
        }
    }

    /**
     * Generates a 0ms JPEG thumbnail from the trimmed start position with the chosen filter,
     * brightness/contrast adjustments, and overlay text baked right into the thumbnail.
     */
    suspend fun buildEditedVideoThumbnail(
        context: Context,
        videoUri: Uri,
        startMs: Long,
        filterMatrix: ColorMatrix?,
        overlayText: String
    ): File? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, videoUri)
            val frame = retriever.getFrameAtTime(
                (startMs.coerceAtLeast(0L) + 100L) * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            ) ?: retriever.frameAtTime ?: return@withContext null

            val maxW = 480f
            val scale = minOf(1f, maxW / frame.width.coerceAtLeast(1))
            val w = (frame.width * scale).toInt().coerceAtLeast(1)
            val h = (frame.height * scale).toInt().coerceAtLeast(1)
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (filterMatrix != null) {
                paint.colorFilter = ColorMatrixColorFilter(filterMatrix)
            }
            canvas.drawBitmap(Bitmap.createScaledBitmap(frame, w, h, true), 0f, 0f, paint)
            frame.recycle()

            val cleanText = overlayText.trim()
            if (cleanText.isNotEmpty()) {
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = (w * 0.08f).coerceIn(22f, 44f)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                    setShadowLayer(6f, 0f, 2f, Color.argb(200, 0, 0, 0))
                }
                canvas.drawText(cleanText.take(60), w / 2f, h * 0.85f, tp)
            }

            val file = File(context.cacheDir, "vthumb_ed_${System.currentTimeMillis()}.jpg")
            file.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 78, it) }
            out.recycle()
            file
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
