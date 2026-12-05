package com.mohammadjafari.sortview.media.probe

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * Production Android implementation of [PlatformProbeDelegate] (S23) using
 * BitmapFactory/ImageDecoder/MediaExtractor/PdfRenderer.
 *
 * Strict R7 rule: a framework decoder failure alone NEVER upgrades a structurally
 * valid file to DEFINITELY_CORRUPT — it returns SUSPECT (or UNSUPPORTED for
 * password-protected PDFs).
 */
object DefaultAndroidProbeDelegate : PlatformProbeDelegate {

    private const val MAX_DEEP_SAMPLES = 50_000
    private const val MAX_DEEP_VIDEO_MS = 10_000L

    /** Cached lowercase video decoder MIME types supported by this device. */
    private val supportedVideoMimes: Set<String>? by lazy {
        runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filterNot { it.isEncoder }
                .flatMap { it.supportedTypes.asIterable() }
                .map { it.lowercase() }
                .toSet()
        }.getOrNull()
    }

    override fun probeImage(file: File, depth: ProbeDepth): ImagePlatformOutcome {
        val ext = file.extension.lowercase()
        // Older Android builds lack native HEIC (< API 28) / AVIF (< API 31) decoders;
        // trust the structural walker instead of raising false SUSPECT noise.
        if ((ext == "heic" || ext == "heif") && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return ImagePlatformOutcome(ok = true)
        }
        if (ext == "avif" && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return ImagePlatformOutcome(ok = true)
        }
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            val w = opts.outWidth
            val h = opts.outHeight
            if (w <= 0 || h <= 0) {
                return ImagePlatformOutcome(ok = false, partialOrFailed = true)
            }
            if (depth == ProbeDepth.QUICK) {
                return ImagePlatformOutcome(ok = true, width = w, height = h)
            }
            // Deep image decode check with partial-image detection on API 28+.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val src = ImageDecoder.createSource(file)
                    val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                        // Downscale huge images so deep scan stays OOM-safe.
                        val maxDim = maxOf(info.size.width, info.size.height)
                        if (maxDim > 512) {
                            val scale = 512f / maxDim.toFloat()
                            decoder.setTargetSize(
                                maxOf(1, (info.size.width * scale).toInt()),
                                maxOf(1, (info.size.height * scale).toInt()),
                            )
                        }
                        // Returning false forces DecodeException on truncated/partial image streams.
                        decoder.setOnPartialImageListener { _ -> false }
                    }
                    bmp.recycle()
                    ImagePlatformOutcome(
                        ok = true,
                        width = w,
                        height = h,
                        partialOrFailed = false,
                        checkedCompleteDecode = true,
                    )
                } catch (_: ImageDecoder.DecodeException) {
                    ImagePlatformOutcome(
                        ok = false,
                        width = w,
                        height = h,
                        partialOrFailed = true,
                        checkedCompleteDecode = true,
                    )
                }
            } else {
                val sample = maxOf(1, maxOf(w, h) / 512)
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
                val ok = bmp != null
                bmp?.recycle()
                ImagePlatformOutcome(
                    ok = ok,
                    width = w,
                    height = h,
                    partialOrFailed = !ok,
                    checkedCompleteDecode = false,
                )
            }
        } catch (_: Throwable) {
            ImagePlatformOutcome(ok = false, partialOrFailed = true, checkedCompleteDecode = false)
        }
    }

    override fun probeVideo(file: File, depth: ProbeDepth): MediaPlatformOutcome {
        val extractor = MediaExtractor()
        var width: Int? = null
        var height: Int? = null
        var durationMs: Long? = null
        var videoTrackIdx = -1
        var videoMime: String? = null
        var isHdrVideo = false
        try {
            extractor.setDataSource(file.absolutePath)
            val trackCount = extractor.trackCount
            if (trackCount <= 0) {
                return MediaPlatformOutcome(
                    ok = false,
                    hasTracks = false,
                    reason = ProbeReason.CONTAINER_NO_TRACKS,
                )
            }
            for (i in 0 until trackCount) {
                val fmt = runCatching { extractor.getTrackFormat(i) }.getOrNull() ?: continue
                val mime = fmt.getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("video/")) {
                    videoTrackIdx = i
                    videoMime = mime
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                        fmt.containsKey(MediaFormat.KEY_COLOR_TRANSFER)
                    ) {
                        val transfer = runCatching { fmt.getInteger(MediaFormat.KEY_COLOR_TRANSFER) }.getOrNull()
                        isHdrVideo = transfer == MediaFormat.COLOR_TRANSFER_ST2084 ||
                            transfer == MediaFormat.COLOR_TRANSFER_HLG
                    }
                    break
                }
            }
            // A video extension with only audio/metadata tracks is not playable as video.
            // Keep this as SUSPECT at the FileProbe boundary: containers may still be unusual.
            if (videoTrackIdx < 0) {
                return MediaPlatformOutcome(
                    ok = false,
                    hasTracks = true,
                    reason = ProbeReason.VIDEO_TRACK_MISSING,
                )
            }
            extractor.selectTrack(videoTrackIdx)
            val hasReadableSample = extractor.sampleTime >= 0L
            val frameProbeDecision = deepVideoFrameProbeDecision(
                depth = depth,
                hasReadableSample = hasReadableSample,
                videoMime = videoMime,
                isHdrVideo = isHdrVideo,
                supportedVideoMimes = supportedVideoMimes,
            )

            var deepFrameFailed = false
            var blackFrameSignal = false
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(file.absolutePath)
                durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                width = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                height = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                // Deep mode samples frames only when a decoder is reported and the
                // stream is non-HDR (10-bit HDR often returns null on mid-range MMR).
                // The decision below keeps an unverified/unsupported codec from falling
                // through as a healthy Deep result.
                if (frameProbeDecision == DeepVideoFrameProbeDecision.SAMPLE_FRAMES) {
                    // Sample three points, including early frames: a single midpoint can miss
                    // short/cut-off clips. If duration metadata is absent, still test time zero.
                    // Only a consistent near-black signal is SUSPECT; dark scenes are not proof
                    // of corruption and are never auto-selected.
                    val duration = durationMs?.takeIf { it > 0L } ?: 0L
                    val sampleTimesMs = if (duration > 0L) {
                        listOf(0L, duration / 2L, duration - duration / 4L).distinct()
                    } else {
                        listOf(0L)
                    }
                    val frameMetrics = mutableListOf<VideoFrameLumaMetrics>()
                    for (timeMs in sampleTimesMs) {
                        val frame = runCatching {
                            mmr.getFrameAtTime(
                                timeMs.coerceAtMost(Long.MAX_VALUE / 1_000L) * 1_000L,
                                MediaMetadataRetriever.OPTION_CLOSEST,
                            )
                        }.getOrNull() ?: continue
                        try {
                            frameMetrics += frame.sampleVideoLuma()
                        } finally {
                            frame.recycle()
                        }
                    }
                    if (frameMetrics.isEmpty()) {
                        deepFrameFailed = true
                    } else {
                        blackFrameSignal = allSampledVideoFramesNearBlack(frameMetrics)
                    }
                }
            } catch (_: Throwable) {
                // If Deep was able to request frame validation, a framework
                // failure leaves playability unverified. Keep it manual-review
                // SUSPECT instead of allowing the result to fall through as OK.
                if (frameProbeDecision == DeepVideoFrameProbeDecision.SAMPLE_FRAMES) {
                    deepFrameFailed = true
                }
            } finally {
                runCatching { mmr.release() }
            }

            // Screen recordings / Live Photos sometimes report durationMs == 0 while still holding
            // valid media samples; flag ZERO_DURATION only when no readable sample exists either.
            if (durationMs != null && durationMs <= 0L && file.length() > 1024L && !hasReadableSample) {
                return MediaPlatformOutcome(
                    ok = false,
                    hasTracks = true,
                    width = width,
                    height = height,
                    durationMs = durationMs,
                    reason = ProbeReason.ZERO_DURATION,
                )
            }

            if (!hasReadableSample) {
                return MediaPlatformOutcome(
                    ok = false,
                    hasTracks = true,
                    width = width,
                    height = height,
                    durationMs = durationMs,
                    reason = ProbeReason.VIDEO_NO_SAMPLES,
                )
            }
            if (frameProbeDecision == DeepVideoFrameProbeDecision.UNSUPPORTED_CODEC) {
                return MediaPlatformOutcome(
                    ok = false,
                    hasTracks = true,
                    width = width,
                    height = height,
                    durationMs = durationMs,
                    reason = ProbeReason.VIDEO_CODEC_UNSUPPORTED,
                )
            }
            if (frameProbeDecision == DeepVideoFrameProbeDecision.CODEC_CHECK_UNAVAILABLE) {
                return MediaPlatformOutcome(
                    ok = false,
                    hasTracks = true,
                    width = width,
                    height = height,
                    durationMs = durationMs,
                    reason = ProbeReason.VIDEO_CODEC_CHECK_UNAVAILABLE,
                )
            }
            if (deepFrameFailed) {
                return MediaPlatformOutcome(
                    ok = false,
                    hasTracks = true,
                    width = width,
                    height = height,
                    durationMs = durationMs,
                    reason = ProbeReason.DECODE_FAILED,
                )
            }
            if (blackFrameSignal) {
                return MediaPlatformOutcome(
                    ok = false,
                    hasTracks = true,
                    width = width,
                    height = height,
                    durationMs = durationMs,
                    reason = ProbeReason.VIDEO_BLACK_FRAMES,
                )
            }

            if (depth == ProbeDepth.DEEP) {
                val startMs = System.currentTimeMillis()
                var samples = 0
                while (samples < MAX_DEEP_SAMPLES &&
                    System.currentTimeMillis() - startMs < MAX_DEEP_VIDEO_MS
                ) {
                    if (!extractor.advance()) break
                    samples++
                }
            }
            return MediaPlatformOutcome(
                ok = true,
                hasTracks = true,
                width = width,
                height = height,
                durationMs = durationMs,
            )
        } catch (_: Throwable) {
            return MediaPlatformOutcome(ok = false, reason = ProbeReason.DECODE_FAILED)
        } finally {
            runCatching { extractor.release() }
        }
    }

    override fun probeAudio(file: File): MediaPlatformOutcome {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            if (extractor.trackCount <= 0) {
                return MediaPlatformOutcome(
                    ok = false,
                    hasTracks = false,
                    reason = ProbeReason.CONTAINER_NO_TRACKS,
                )
            }
            extractor.selectTrack(0)
            val hasReadableSample = extractor.sampleTime >= 0L
            val mmr = MediaMetadataRetriever()
            var durationMs: Long? = null
            try {
                mmr.setDataSource(file.absolutePath)
                durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } catch (_: Throwable) {
                // Ignore metadata failure when extractor found valid audio track.
            } finally {
                runCatching { mmr.release() }
            }
            if (durationMs != null && durationMs <= 0L && file.length() > 1024L && !hasReadableSample) {
                return MediaPlatformOutcome(
                    ok = false,
                    durationMs = durationMs,
                    reason = ProbeReason.ZERO_DURATION,
                )
            }
            return MediaPlatformOutcome(ok = true, durationMs = durationMs)
        } catch (_: Throwable) {
            return MediaPlatformOutcome(ok = false, reason = ProbeReason.DECODE_FAILED)
        } finally {
            runCatching { extractor.release() }
        }
    }

    override fun probePdf(file: File): PdfPlatformOutcome = probePdf(file, ProbeDepth.QUICK)

    override fun probePdf(file: File, depth: ProbeDepth): PdfPlatformOutcome {
        val pfd = try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (_: Throwable) {
            return PdfPlatformOutcome.RENDER_FAILED
        }
        return try {
            val renderer = try {
                PdfRenderer(pfd)
            } catch (_: SecurityException) {
                // PdfRenderer(pfd) throws SecurityException specifically when password-protected (R7).
                return PdfPlatformOutcome.PASSWORD_PROTECTED
            }
            try {
                val pages = renderer.pageCount
                if (pages <= 0) return PdfPlatformOutcome.RENDER_FAILED
                if (depth == ProbeDepth.DEEP) {
                    renderer.openPage(0).close()
                    if (pages > 1) {
                        renderer.openPage(pages - 1).close()
                    }
                }
                PdfPlatformOutcome.OK
            } finally {
                runCatching { renderer.close() }
            }
        } catch (_: Throwable) {
            PdfPlatformOutcome.RENDER_FAILED
        } finally {
            runCatching { pfd.close() }
        }
    }
}
