package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.data.integrity.IntegrityIgnoreStore
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
    val depth: ProbeDepth = ProbeDepth.QUICK,
    val total: Int = 0,
    val scanned: Int = 0,
    val deferredCount: Int = 0,
    val ignoredCount: Int = 0,
    val definitelyCorrupt: List<IntegrityFinding> = emptyList(),
    val suspect: List<IntegrityFinding> = emptyList(),
    val wrongExtension: List<IntegrityFinding> = emptyList(),
)

/**
 * Bounded-parallel corrupt-file scanner (S24).
 *
 * - Runs on [ioDispatcher] with max [parallelism] concurrent probes (default 2)
 *   so mobile storage/CPU never overheats.
 * - Defers in-progress downloads: `.crdownload`, `.part`, `.tmp`, `.download`,
 *   `.partial`, or files modified within [RECENT_MODIFICATION_WINDOW_MS] (2 min).
 * - Skips files marked "It's fine — ignore" in [ignoreStore].
 * - Supports live progress, pause/resume, and cooperative cancellation.
 */
class IntegrityScanner(
    private val fileProbe: FileProbe,
    private val ignoreStore: IntegrityIgnoreStore? = null,
    private val cache: ProbeCache? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val parallelism: Int = 2,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(IntegrityScanState())
    val state: StateFlow<IntegrityScanState> = _state.asStateFlow()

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
     * Scans [filePaths] with [depth]. Returns the final [IntegrityScanState].
     * Caller should run inside a cancellable coroutine scope.
     */
    suspend fun scan(
        filePaths: List<String>,
        depth: ProbeDepth = ProbeDepth.QUICK,
        volumeId: String = "default",
    ): IntegrityScanState = withContext(ioDispatcher) {
        pausedFlag = false
        val nowMs = clockMs()
        val candidates = ArrayList<File>(filePaths.size)
        var deferred = 0
        var ignored = 0

        for (p in filePaths) {
            ensureActive()
            val f = File(p)
            if (!f.exists() || !f.isFile) continue
            if (isDeferredInProgress(f, nowMs)) {
                deferred++
                continue
            }
            if (ignoreStore?.isIgnored(f) == true) {
                ignored++
                continue
            }
            candidates.add(f)
        }

        _state.value = IntegrityScanState(
            running = true,
            paused = false,
            done = false,
            cancelled = false,
            depth = depth,
            total = candidates.size,
            scanned = 0,
            deferredCount = deferred,
            ignoredCount = ignored,
        )

        if (candidates.isEmpty()) {
            val emptyFinal = _state.value.copy(running = false, done = true)
            _state.value = emptyFinal
            return@withContext emptyFinal
        }

        val sem = Semaphore(parallelism.coerceIn(1, 4))
        val scannedCounter = AtomicInteger(0)
        val corruptLock = Any()
        val corruptAcc = mutableListOf<IntegrityFinding>()
        val suspectAcc = mutableListOf<IntegrityFinding>()
        val wrongExtAcc = mutableListOf<IntegrityFinding>()

        try {
            coroutineScope {
                candidates.map { file ->
                    async(ioDispatcher) {
                        sem.withPermit {
                            while (pausedFlag) {
                                ensureActive()
                                delay(120L)
                            }
                            ensureActive()
                            val res = fileProbe.probe(file, depth = depth, volumeId = volumeId)
                            val count = scannedCounter.incrementAndGet()
                            val finding = when (res.status) {
                                IntegrityStatus.DEFINITELY_CORRUPT,
                                IntegrityStatus.SUSPECT,
                                IntegrityStatus.WRONG_EXTENSION,
                                -> IntegrityFinding(
                                    path = file.absolutePath,
                                    name = file.name,
                                    sizeBytes = file.length(),
                                    lastModified = file.lastModified(),
                                    result = res,
                                )
                                else -> null
                            }
                            if (finding != null || count % PROGRESS_UI_STRIDE == 0 || count == candidates.size) {
                                synchronized(corruptLock) {
                                    if (finding != null) {
                                        when (res.status) {
                                            IntegrityStatus.DEFINITELY_CORRUPT -> corruptAcc.add(finding)
                                            IntegrityStatus.SUSPECT -> suspectAcc.add(finding)
                                            IntegrityStatus.WRONG_EXTENSION -> wrongExtAcc.add(finding)
                                            else -> Unit
                                        }
                                    }
                                    _state.update { cur ->
                                        cur.copy(
                                            scanned = count,
                                            definitelyCorrupt = corruptAcc.toList(),
                                            suspect = suspectAcc.toList(),
                                            wrongExtension = wrongExtAcc.toList(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
            cache?.flush()
            val finalState = _state.value.copy(
                running = false,
                paused = false,
                done = true,
                scanned = candidates.size,
            )
            _state.value = finalState
            finalState
        } catch (ce: CancellationException) {
            cache?.flush()
            _state.update { it.copy(running = false, paused = false, cancelled = true) }
            throw ce
        }
    }

    companion object {
        const val RECENT_MODIFICATION_WINDOW_MS: Long = 2L * 60L * 1000L
        private const val PROGRESS_UI_STRIDE = 8
        private val IN_PROGRESS_EXTS = setOf("crdownload", "part", "tmp", "download", "partial")

        fun isDeferredInProgress(file: File, nowMs: Long): Boolean {
            if (file.extension.lowercase() in IN_PROGRESS_EXTS) return true
            val ageMs = nowMs - file.lastModified()
            // Allow up to 5s of minor clock skew without permanently deferring far-future timestamps.
            return ageMs in -5_000L until RECENT_MODIFICATION_WINDOW_MS
        }
    }
}
