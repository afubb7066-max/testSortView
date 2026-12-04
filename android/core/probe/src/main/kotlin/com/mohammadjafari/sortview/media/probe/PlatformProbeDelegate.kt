package com.mohammadjafari.sortview.media.probe

import java.io.File

/**
 * Pure-JVM platform decoder boundary (S23), isolated behind [PlatformProbeDelegate]
 * so `:core:probe` and its JVM unit tests never depend on Android framework APIs.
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
    val checkedCompleteDecode: Boolean = false,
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
    fun probePdf(file: File, depth: ProbeDepth): PdfPlatformOutcome = probePdf(file)
}

/** Pure JVM no-op delegate used by unit tests unless overridden. */
object NoOpPlatformProbeDelegate : PlatformProbeDelegate {
    override fun probeImage(file: File, depth: ProbeDepth) = ImagePlatformOutcome(ok = true)
    override fun probeVideo(file: File, depth: ProbeDepth) = MediaPlatformOutcome(ok = true)
    override fun probeAudio(file: File) = MediaPlatformOutcome(ok = true)
    override fun probePdf(file: File) = PdfPlatformOutcome.OK
}
