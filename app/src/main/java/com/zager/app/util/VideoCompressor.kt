package com.zager.app.util

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

object VideoCompressor {
    const val COMPRESS_PROMPT_THRESHOLD_BYTES = 20L * 1024L * 1024L // 20 MB

    fun getFileSizeBytes(context: Context, uri: Uri): Long {
        if (uri.scheme == "file") return uri.path?.let { File(it).length() } ?: 0L
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && c.moveToFirst() && !c.isNull(idx)) c.getLong(idx) else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    fun getVideoMime(context: Context, uri: Uri): String? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount)
                .mapNotNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
                .firstOrNull { it.startsWith("video/") }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    fun needsH264Transcode(context: Context, uri: Uri): Boolean {
        val mime = getVideoMime(context, uri)?.lowercase() ?: return false
        return mime.startsWith("video/") && mime != MediaFormat.MIMETYPE_VIDEO_AVC.lowercase()
    }

    private fun copyImageYuv(src: android.media.Image, dst: android.media.Image): Boolean {
        return try {
            val sW = src.width
            val sH = src.height
            val dW = dst.width
            val dH = dst.height
            if (src.planes.size < 3 || dst.planes.size < 3 || sW <= 0 || sH <= 0 || dW <= 0 || dH <= 0) return false
            val sameSize = (sW == dW && sH == dH)
            for (p in 0..2) {
                val sp = src.planes[p]
                val dp = dst.planes[p]
                val spW = if (p == 0) sW else sW / 2
                val spH = if (p == 0) sH else sH / 2
                val dpW = if (p == 0) dW else dW / 2
                val dpH = if (p == 0) dH else dH / 2
                val sBuf = sp.buffer
                val dBuf = dp.buffer
                val sRow = sp.rowStride
                val dRow = dp.rowStride
                val sPix = sp.pixelStride
                val dPix = dp.pixelStride
                if (sameSize && sPix == 1 && dPix == 1) {
                    val rowBytes = ByteArray(dpW)
                    for (r in 0 until dpH) {
                        sBuf.position(r * sRow)
                        sBuf.get(rowBytes, 0, minOf(dpW, sBuf.remaining()))
                        dBuf.position(r * dRow)
                        dBuf.put(rowBytes, 0, minOf(dpW, dBuf.remaining()))
                    }
                } else {
                    for (r in 0 until dpH) {
                        val sr = if (sameSize) r else ((r.toLong() * spH) / dpH).toInt().coerceIn(0, spH - 1)
                        val sBase = sr * sRow
                        val dBase = r * dRow
                        for (c in 0 until dpW) {
                            val sc = if (sameSize) c else ((c.toLong() * spW) / dpW).toInt().coerceIn(0, spW - 1)
                            val si = sBase + sc * sPix
                            val di = dBase + c * dPix
                            if (si < sBuf.limit() && di < dBuf.limit()) {
                                dBuf.put(di, sBuf.get(si))
                            }
                        }
                    }
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Native Android MediaCodec/MediaMuxer transcode to H.264 with audio passthrough.
     * Automatically converts non-AVC codecs (HEVC/H.265, VP9, AV1) so videos play on desktop Chrome/Web.
     * Falls back safely to returning null on any unsupported hardware encoder or error so caller can send original.
     */
    suspend fun compressTo720p(
        context: Context,
        sourceUri: Uri,
        forceH264: Boolean = false,
        onProgress: (Float) -> Unit = {}
    ): File? = withContext(Dispatchers.Default) {
        val outputFile = File(context.cacheDir, "zager_720p_${System.currentTimeMillis()}.mp4")
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null

        try {
            val retriever = MediaMetadataRetriever()
            var durationUs = 0L
            var rotation = 0
            try {
                retriever.setDataSource(context, sourceUri)
                durationUs = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
                rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            } finally {
                runCatching { retriever.release() }
            }

            videoExtractor.setDataSource(context, sourceUri, null)
            val videoTrackIndex = (0 until videoExtractor.trackCount).firstOrNull {
                videoExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return@withContext null

            val srcVideoFormat = videoExtractor.getTrackFormat(videoTrackIndex)
            val srcMime = srcVideoFormat.getString(MediaFormat.KEY_MIME) ?: return@withContext null
            val isNonAvc = !srcMime.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true)
            val mustTranscode = forceH264 || isNonAvc
            val srcWidth = srcVideoFormat.getInteger(MediaFormat.KEY_WIDTH)
            val srcHeight = srcVideoFormat.getInteger(MediaFormat.KEY_HEIGHT)
            val maxDim = if (isNonAvc || forceH264) 1920 else 1280
            val scale = minOf(1f, maxDim.toFloat() / maxOf(srcWidth, srcHeight).coerceAtLeast(1))
            val targetW = ((srcWidth * scale).toInt() / 2).coerceAtLeast(1) * 2
            val targetH = ((srcHeight * scale).toInt() / 2).coerceAtLeast(1) * 2

            // Skip only when already H.264 AND <= 720p-class AND under size threshold.
            if (!mustTranscode && maxOf(srcWidth, srcHeight) <= 1280 && getFileSizeBytes(context, sourceUri) <= COMPRESS_PROMPT_THRESHOLD_BYTES) {
                return@withContext null
            }

            videoExtractor.selectTrack(videoTrackIndex)

            val encMime = MediaFormat.MIMETYPE_VIDEO_AVC
            val bitrate = if (isNonAvc || forceH264) 3_500_000 else 1_800_000
            val encFormat = MediaFormat.createVideoFormat(encMime, targetW, targetH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }

            encoder = MediaCodec.createEncoderByType(encMime)
            encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            decoder = MediaCodec.createDecoderByType(srcMime)
            decoder.configure(srcVideoFormat, null, null, 0)
            decoder.start()

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (rotation != 0) muxer.setOrientationHint(rotation)

            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            runCatching {
                audioExtractor.setDataSource(context, sourceUri, null)
                audioTrackIndex = (0 until audioExtractor.trackCount).firstOrNull {
                    audioExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: -1
                if (audioTrackIndex >= 0) {
                    audioExtractor.selectTrack(audioTrackIndex)
                    audioFormat = audioExtractor.getTrackFormat(audioTrackIndex)
                }
            }

            var muxerVideoTrack = -1
            var muxerAudioTrack = -1
            var muxerStarted = false

            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var decodeDone = false
            var encodeDone = false

            val timeoutUs = 10_000L

            while (!encodeDone) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(timeoutUs)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx) ?: continue
                        val sampleSize = videoExtractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, videoExtractor.sampleTime, 0)
                            videoExtractor.advance()
                        }
                    }
                }

                if (!decodeDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, timeoutUs)
                    if (outIdx >= 0) {
                        val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (decInfo.size > 0) {
                            val encInIdx = encoder.dequeueInputBuffer(timeoutUs)
                            if (encInIdx >= 0) {
                                val srcImg = runCatching { decoder.getOutputImage(outIdx) }.getOrNull()
                                val dstImg = runCatching { encoder.getInputImage(encInIdx) }.getOrNull()
                                val copiedByImage = srcImg != null && dstImg != null && copyImageYuv(srcImg, dstImg)
                                runCatching { srcImg?.close() }
                                runCatching { dstImg?.close() }
                                if (copiedByImage) {
                                    val approxSize = targetW * targetH * 3 / 2
                                    encoder.queueInputBuffer(encInIdx, 0, approxSize, decInfo.presentationTimeUs, if (isEos) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                                } else {
                                    val decBuf = decoder.getOutputBuffer(outIdx)
                                    val encInBuf = encoder.getInputBuffer(encInIdx)
                                    if (decBuf != null && encInBuf != null) {
                                        encInBuf.clear()
                                        val copySize = minOf(decInfo.size, encInBuf.remaining())
                                        decBuf.position(decInfo.offset)
                                        decBuf.limit(decInfo.offset + copySize)
                                        encInBuf.put(decBuf)
                                        encoder.queueInputBuffer(encInIdx, 0, copySize, decInfo.presentationTimeUs, if (isEos) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                                    } else {
                                        encoder.queueInputBuffer(encInIdx, 0, 0, decInfo.presentationTimeUs, if (isEos) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                                    }
                                }
                            }
                        } else if (isEos) {
                            val encInIdx = encoder.dequeueInputBuffer(timeoutUs)
                            if (encInIdx >= 0) {
                                encoder.queueInputBuffer(encInIdx, 0, 0, decInfo.presentationTimeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (isEos) decodeDone = true
                    }
                }

                val encOutIdx = encoder.dequeueOutputBuffer(encInfo, timeoutUs)
                when {
                    encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            muxerVideoTrack = muxer.addTrack(encoder.outputFormat)
                            if (audioFormat != null) {
                                muxerAudioTrack = runCatching { muxer.addTrack(audioFormat!!) }.getOrDefault(-1)
                            }
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    encOutIdx >= 0 -> {
                        val encBuf = encoder.getOutputBuffer(encOutIdx)
                        if (encBuf != null && encInfo.size > 0 && muxerStarted && (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            encBuf.position(encInfo.offset)
                            encBuf.limit(encInfo.offset + encInfo.size)
                            muxer.writeSampleData(muxerVideoTrack, encBuf, encInfo)
                            if (durationUs > 0L) {
                                onProgress((encInfo.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 0.95f))
                            }
                        }
                        val isEos = (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        encoder.releaseOutputBuffer(encOutIdx, false)
                        if (isEos) encodeDone = true
                    }
                }
            }

            // Copy audio track straight through if present
            if (muxerStarted && muxerAudioTrack >= 0) {
                val audioBuf = ByteBuffer.allocate(256 * 1024)
                val audioInfo = MediaCodec.BufferInfo()
                while (true) {
                    val sampleSize = audioExtractor.readSampleData(audioBuf, 0)
                    if (sampleSize < 0) break
                    audioInfo.offset = 0
                    audioInfo.size = sampleSize
                    audioInfo.presentationTimeUs = audioExtractor.sampleTime
                    audioInfo.flags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_SYNC_FRAME else 0
                    runCatching { muxer.writeSampleData(muxerAudioTrack, audioBuf, audioInfo) }
                    audioExtractor.advance()
                }
            }

            onProgress(1f)
            muxer.stop()
            muxer.release()
            muxer = null

            val origSize = getFileSizeBytes(context, sourceUri)
            // Keep H.264 output always when converting non-AVC codecs (even if slightly larger than HEVC)
            val validSize = outputFile.exists() && outputFile.length() > 1024L
            val smallerEnough = origSize <= 0L || outputFile.length() < origSize * 9 / 10
            if (validSize && (isNonAvc || forceH264 || smallerEnough)) {
                outputFile
            } else {
                outputFile.delete()
                null
            }
        } catch (_: Throwable) {
            runCatching { outputFile.delete() }
            null
        } finally {
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
            runCatching { decoder?.stop(); decoder?.release() }
            runCatching { encoder?.stop(); encoder?.release() }
            runCatching { muxer?.release() }
        }
    }
}
