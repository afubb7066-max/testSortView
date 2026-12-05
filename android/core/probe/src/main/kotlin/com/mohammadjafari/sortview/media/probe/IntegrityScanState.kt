package com.mohammadjafari.sortview.media.probe

/** One flagged entry displayed on the Corrupt Files screen. */
data class IntegrityFinding(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val result: ProbeResult,
)

/** Live UI state emitted by [IntegrityScanner]. */
data class IntegrityScanState(
    val running: Boolean = false,
    val paused: Boolean = false,
    val done: Boolean = false,
    val cancelled: Boolean = false,
    /** The source is still enumerating candidate paths. */
    val discovering: Boolean = false,
    /** Number of paths emitted by the source so far (including skipped files). */
    val discovered: Int = 0,
    /** Candidate paths fully resolved (probed, ignored, deferred, or no longer files). */
    val processed: Int = 0,
    /** Wall-clock timestamp used by the UI to show elapsed scan time. */
    val startedAtMs: Long = 0L,
    /** True when the source failed; any findings are partial and not auto-selected. */
    val failed: Boolean = false,
    val depth: ProbeDepth = ProbeDepth.QUICK,
    /** Eligible files to probe, excluding missing, ignored, and deferred paths. */
    val total: Int = 0,
    val scanned: Int = 0,
    val deferredCount: Int = 0,
    val ignoredCount: Int = 0,
    val unsupportedCount: Int = 0,
    val definitelyCorrupt: List<IntegrityFinding> = emptyList(),
    val suspect: List<IntegrityFinding> = emptyList(),
    val wrongExtension: List<IntegrityFinding> = emptyList(),
)
