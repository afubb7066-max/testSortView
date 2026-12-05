package com.mohammadjafari.sortview.media.probe

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

/**
 * Bounded-parallel corrupt-file scanner (S24).
 *
 * - Runs on [ioDispatcher] with max [parallelism] concurrent probes (default 2)
 *   so mobile storage/CPU never overheats.
 * - Supports streaming discovery: the running state is published before the
 *   source starts, and a bounded queue lets probing overlap with enumeration.
 * - Defers in-progress downloads: `.crdownload`, `.part`, `.tmp`, `.download`,
 *   `.partial`, or files modified within [RECENT_MODIFICATION_WINDOW_MS] (2 min).
 * - Skips files marked "It's fine — ignore" in [ignoreStore].
 * - Supports live progress, pause/resume, and cooperative cancellation.
 */
class IntegrityScanner(
    private val fileProbe: FileProbe,
    private val ignoreStore: IgnoreLookup? = null,
    private val cache: ProbeCache? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val parallelism: Int = 2,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(IntegrityScanState())
    val state: StateFlow<IntegrityScanState> = _state.asStateFlow()

    private val generation = AtomicInteger(0)

    @Volatile
    private var pausedFlag = false

    fun pause() {
        pausedFlag = true
        _state.update { if (it.running) it.copy(paused = true) else it }
    }

    fun resume() {
        pausedFlag = false
        _state.update { if (it.running) it.copy(paused = false) else it }
    }

    fun reset() {
        // Prevent a just-cancelled scan from overwriting a newer folder's state.
        generation.incrementAndGet()
        pausedFlag = false
        _state.value = IntegrityScanState()
    }

    /** Removes moved or newly ignored paths from the current findings without rescanning. */
    fun removePaths(paths: Set<String>) {
        if (paths.isEmpty()) return
        _state.update { cur ->
            cur.copy(
                definitelyCorrupt = cur.definitelyCorrupt.filterNot { it.path in paths },
                suspect = cur.suspect.filterNot { it.path in paths },
                wrongExtension = cur.wrongExtension.filterNot { it.path in paths },
            )
        }
    }

    /**
     * Scans an already-known list of paths. The list is treated as a source,
     * rather than preflighted serially, so progress starts immediately and
     * candidate checks overlap with probing.
     */
    suspend fun scan(
        filePaths: List<String>,
        depth: ProbeDepth = ProbeDepth.QUICK,
        volumeId: String = "default",
    ): IntegrityScanState = scanDiscovered(depth, volumeId) { emit ->
        for (path in filePaths) {
            currentCoroutineContext().ensureActive()
            emit(File(path))
        }
    }

    /**
     * Scans files emitted by [discoverFiles]. The suspending [emit] callback
     * applies back-pressure, keeping the pending-path queue bounded while
     * allowing the source and up to [parallelism] probes to run together.
     *
     * Useful for large folders: findings can appear before the complete tree
     * has been enumerated, and the UI can show activity from the first read.
     */
    suspend fun scanDiscovered(
        depth: ProbeDepth = ProbeDepth.QUICK,
        volumeId: String = "default",
        discoverFiles: suspend (suspend (File) -> Unit) -> Unit,
    ): IntegrityScanState = withContext(ioDispatcher) {
        val scanGeneration = generation.incrementAndGet()
        val startedAtMs = clockMs()
        pausedFlag = false

        fun publish(transform: (IntegrityScanState) -> IntegrityScanState) {
            _state.update { current ->
                if (generation.get() == scanGeneration) transform(current) else current
            }
        }

        publish {
            IntegrityScanState(
                running = true,
                discovering = true,
                depth = depth,
                startedAtMs = startedAtMs,
            )
        }

        val workerCount = parallelism.coerceIn(1, 4)
        val queue = Channel<File>(capacity = workerCount * 2)
        val totalCounter = AtomicInteger(0)
        val scannedCounter = AtomicInteger(0)
        val deferredCounter = AtomicInteger(0)
        val ignoredCounter = AtomicInteger(0)
        val unsupportedCounter = AtomicInteger(0)
        val discoveredCounter = AtomicInteger(0)
        val processedCounter = AtomicInteger(0)
        val findingLock = Any()
        val corruptAcc = mutableListOf<IntegrityFinding>()
        val suspectAcc = mutableListOf<IntegrityFinding>()
        val wrongExtAcc = mutableListOf<IntegrityFinding>()

        fun publishCounts() {
            publish { current ->
                current.copy(
                    discovered = discoveredCounter.get(),
                    processed = processedCounter.get(),
                    total = totalCounter.get(),
                    scanned = scannedCounter.get(),
                    deferredCount = deferredCounter.get(),
                    ignoredCount = ignoredCounter.get(),
                    unsupportedCount = unsupportedCounter.get(),
                )
            }
        }

        fun markProcessed() {
            val processed = processedCounter.incrementAndGet()
            if (processed == 1 || processed % PROGRESS_UI_STRIDE == 0) publishCounts()
        }

        suspend fun waitUntilResumed() {
            while (pausedFlag) {
                currentCoroutineContext().ensureActive()
                delay(PAUSE_POLL_MS)
            }
        }

        try {
            coroutineScope {
                val workers = List(workerCount) {
                    launch(ioDispatcher) {
                        for (file in queue) {
                            currentCoroutineContext().ensureActive()
                            waitUntilResumed()
                            currentCoroutineContext().ensureActive()

                            // The source can race with deletes or may emit a
                            // directory whose name has a known media suffix.
                            if (!file.exists() || !file.isFile) {
                                markProcessed()
                                continue
                            }

                            val beforeSize = file.length()
                            val beforeMtime = file.lastModified()
                            if (isDeferredInProgress(file.extension, beforeMtime, clockMs())) {
                                deferredCounter.incrementAndGet()
                                markProcessed()
                                continue
                            }
                            if (ignoreStore?.isIgnored(file) == true) {
                                ignoredCounter.incrementAndGet()
                                markProcessed()
                                continue
                            }

                            val total = totalCounter.incrementAndGet()
                            if (total == 1 || total % PROGRESS_UI_STRIDE == 0) publishCounts()

                            val result = fileProbe.probe(file, depth = depth, volumeId = volumeId)

                            // A file that changed during probing is not a
                            // reliable corruption result. Defer it rather
                            // than cache/report a partial download or write.
                            if (file.length() != beforeSize || file.lastModified() != beforeMtime) {
                                totalCounter.decrementAndGet()
                                deferredCounter.incrementAndGet()
                                markProcessed()
                                continue
                            }

                            val count = scannedCounter.incrementAndGet()
                            val processed = processedCounter.incrementAndGet()
                            if (processed == 1 || processed % PROGRESS_UI_STRIDE == 0) publishCounts()
                            val finding = when (result.status) {
                                IntegrityStatus.DEFINITELY_CORRUPT,
                                IntegrityStatus.SUSPECT,
                                IntegrityStatus.WRONG_EXTENSION,
                                -> IntegrityFinding(
                                    path = file.absolutePath,
                                    name = file.name,
                                    sizeBytes = file.length(),
                                    lastModified = file.lastModified(),
                                    result = result,
                                )
                                else -> null
                            }
                            if (result.status == IntegrityStatus.UNSUPPORTED) {
                                unsupportedCounter.incrementAndGet()
                            }

                            if (finding != null ||
                                result.status == IntegrityStatus.UNSUPPORTED ||
                                processed % PROGRESS_UI_STRIDE == 0
                            ) {
                                synchronized(findingLock) {
                                    if (finding != null) {
                                        when (result.status) {
                                            IntegrityStatus.DEFINITELY_CORRUPT -> corruptAcc.add(finding)
                                            IntegrityStatus.SUSPECT -> suspectAcc.add(finding)
                                            IntegrityStatus.WRONG_EXTENSION -> wrongExtAcc.add(finding)
                                            else -> Unit
                                        }
                                    }
                                    publish { current ->
                                        current.copy(
                                            discovered = discoveredCounter.get(),
                                            processed = processedCounter.get(),
                                            total = totalCounter.get(),
                                            scanned = count,
                                            deferredCount = deferredCounter.get(),
                                            ignoredCount = ignoredCounter.get(),
                                            unsupportedCount = unsupportedCounter.get(),
                                            definitelyCorrupt = corruptAcc.toList(),
                                            suspect = suspectAcc.toList(),
                                            wrongExtension = wrongExtAcc.toList(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                try {
                    discoverFiles { file ->
                        currentCoroutineContext().ensureActive()
                        waitUntilResumed()
                        val discovered = discoveredCounter.incrementAndGet()
                        if (discovered == 1 || discovered % DISCOVERY_UI_STRIDE == 0) publishCounts()
                        queue.send(file)
                    }
                } finally {
                    queue.close()
                }
                publish {
                    it.copy(
                        discovering = false,
                        discovered = discoveredCounter.get(),
                        processed = processedCounter.get(),
                    )
                }
                workers.joinAll()
            }

            runCatching { cache?.flush() }
            publish { current ->
                current.copy(
                    running = false,
                    paused = false,
                    done = true,
                    cancelled = false,
                    discovering = false,
                    discovered = discoveredCounter.get(),
                    processed = processedCounter.get(),
                    total = totalCounter.get(),
                    scanned = scannedCounter.get(),
                    deferredCount = deferredCounter.get(),
                    ignoredCount = ignoredCounter.get(),
                    unsupportedCount = unsupportedCounter.get(),
                    definitelyCorrupt = synchronized(findingLock) { corruptAcc.toList() },
                    suspect = synchronized(findingLock) { suspectAcc.toList() },
                    wrongExtension = synchronized(findingLock) { wrongExtAcc.toList() },
                )
            }
            _state.value
        } catch (ce: CancellationException) {
            runCatching { cache?.flush() }
            publish { current ->
                current.copy(
                    running = false,
                    paused = false,
                    discovering = false,
                    cancelled = true,
                    discovered = discoveredCounter.get(),
                    processed = processedCounter.get(),
                    total = totalCounter.get(),
                    scanned = scannedCounter.get(),
                    deferredCount = deferredCounter.get(),
                    ignoredCount = ignoredCounter.get(),
                    unsupportedCount = unsupportedCounter.get(),
                    definitelyCorrupt = synchronized(findingLock) { corruptAcc.toList() },
                    suspect = synchronized(findingLock) { suspectAcc.toList() },
                    wrongExtension = synchronized(findingLock) { wrongExtAcc.toList() },
                )
            }
            throw ce
        } catch (_: Exception) {
            runCatching { cache?.flush() }
            publish { current ->
                current.copy(
                    running = false,
                    paused = false,
                    done = true,
                    discovering = false,
                    failed = true,
                    discovered = discoveredCounter.get(),
                    processed = processedCounter.get(),
                    total = totalCounter.get(),
                    scanned = scannedCounter.get(),
                    deferredCount = deferredCounter.get(),
                    ignoredCount = ignoredCounter.get(),
                    unsupportedCount = unsupportedCounter.get(),
                )
            }
            _state.value
        }
    }

    companion object {
        const val RECENT_MODIFICATION_WINDOW_MS: Long = 2L * 60L * 1000L
        private const val PROGRESS_UI_STRIDE = 8
        private const val DISCOVERY_UI_STRIDE = 64
        private const val PAUSE_POLL_MS = 120L
        private val IN_PROGRESS_EXTS = setOf("crdownload", "part", "tmp", "download", "partial")

        fun isDeferredInProgress(file: File, nowMs: Long): Boolean =
            isDeferredInProgress(file.extension, file.lastModified(), nowMs)

        private fun isDeferredInProgress(extension: String, lastModifiedMs: Long, nowMs: Long): Boolean {
            if (extension.lowercase() in IN_PROGRESS_EXTS) return true
            val ageMs = nowMs - lastModifiedMs
            // Allow up to 5s of minor clock skew without permanently deferring far-future timestamps.
            return ageMs in -5_000L until RECENT_MODIFICATION_WINDOW_MS
        }
    }
}
