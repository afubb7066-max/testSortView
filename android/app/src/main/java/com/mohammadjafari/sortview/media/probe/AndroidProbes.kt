package com.mohammadjafari.sortview.media.probe

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.MediaExtractor
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * Android framework probe callbacks (S23), isolated behind [PlatformProbeDelegate]
 * so pure JVM unit tests can run cleanly with a no-op or fake delegate.
 *
 * Strict R7 rule: a framework decoder failure alone NEVER upgrades a structurally
 * valid file to DEFINITELY_CORRUPT — it returns SUSPECT (or UNSUPPORTED for
 * password-protected PDFs).
 */
data class ImagePlatformOutcome(
    val ok: Boolean,
    val width: Int? = null,
    val height: Int? = null,
    val partialOrFailed: Boolean = false,
)

data class MediaPlatformOutcome(
    val ok: Boolean,
    val hasTracks: Boolean = true,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val reason: ProbeReason = ProbeReason.OK,
)

enum class PdfPlatformOutcome {
    OK,
    PASSWORD_PROTECTED,
    RENDER_FAILED,
}

interface PlatformProbeDelegate {
    fun probeImage(file: File, depth: ProbeDepth): ImagePlatformOutcome
    fun probeVideo(file: File, depth: ProbeDepth): MediaPlatformOutcome
    fun probeAudio(file: File): MediaPlatformOutcome
    fun probePdf(file: File): PdfPlatformOutcome
}

/** Pure JVM no-op delegate used by unit tests unless overridden. */
object NoOpPlatformProbeDelegate : PlatformProbeDelegate {
    override fun probeImage(file: File, depth: ProbeDepth) = ImagePlatformOutcome(ok = true)
    override fun probeVideo(file: File, depth: ProbeDepth) = MediaPlatformOutcome(ok = true)
    override fun probeAudio(file: File) = MediaPlatformOutcome(ok = true)
    override fun probePdf(file: File) = PdfPlatformOutcome.OK
}

/** Production Android delegate using BitmapFactory/ImageDecoder/MediaExtractor/PdfRenderer. */
object DefaultAndroidProbeDelegate : PlatformProbeDelegate {

    private const val MAX_DEEP_SAMPLES = 50_000
    private const val MAX_DEEP_VIDEO_MS = 10_000L

    override fun probeImage(file: File, depth: ProbeDepth): ImagePlatformOutcome {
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
                var partial = false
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
                    decoder.setOnPartialImageListener { _ ->
                        partial = true
                        false
                    }
                }
                bmp.recycle()
                ImagePlatformOutcome(ok = !partial, width = w, height = h, partialOrFailed = partial)
            } else {
                val sample = maxOf(1, maxOf(w, h) / 512)
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
                val ok = bmp != null
                bmp?.recycle()
                ImagePlatformOutcome(ok = ok, width = w, height = h, partialOrFailed = !ok)
            }
        } catch (_: Throwable) {
            ImagePlatformOutcome(ok = false, partialOrFailed = true)
        }
    }

    override fun probeVideo(file: File, depth: ProbeDepth): MediaPlatformOutcome {
        val extractor = MediaExtractor()
        var width: Int? = null
        var height: Int? = null
        var durationMs: Long? = null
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
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(file.absolutePath)
                durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                width = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                height = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            } catch (_: Throwable) {
                // Non-fatal: codec metadata may fail on exotic streams.
            } finally {
                runCatching { mmr.release() }
            }

            if (durationMs != null && durationMs <= 0L && file.length() > 1024L) {
                return MediaPlatformOutcome(
                    ok = false,
                    hasTracks = true,
                    width = width,
                    height = height,
                    durationMs = durationMs,
                    reason = ProbeReason.ZERO_DURATION,
                )
            }

            if (depth == ProbeDepth.DEEP) {
                extractor.selectTrack(0)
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
            if (durationMs != null && durationMs <= 0L && file.length() > 1024L) {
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

    override fun probePdf(file: File): PdfPlatformOutcome {
        return try {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                val renderer = PdfRenderer(pfd)
                try {
                    if (renderer.pageCount > 0) PdfPlatformOutcome.OK else PdfPlatformOutcome.RENDER_FAILED
                } finally {
                    runCatching { renderer.close() }
                }
            } finally {
                runCatching { pfd.close() }
            }
        } catch (_: SecurityException) {
            // Password-protected PDF is NEVER corrupt (rule R7).
            PdfPlatformOutcome.PASSWORD_PROTECTED
        } catch (_: Throwable) {
            PdfPlatformOutcome.RENDER_FAILED
        }
    }
}
