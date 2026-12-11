package com.mohammadjafari.sortview.integrity

import com.mohammadjafari.sortview.media.probe.IntegrityScanState
import com.mohammadjafari.sortview.media.probe.IntegrityScanner
import com.mohammadjafari.sortview.media.probe.ProbeCache
import com.mohammadjafari.sortview.media.probe.ProbeDepth
import com.mohammadjafari.sortview.media.probe.ProbeResult
import com.mohammadjafari.sortview.scan.FileMeta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** On-demand Quick probes for filter criteria, separate from the opt-in integrity scan. */
internal class FeedQualityProbeCoordinator(
    private val scope: CoroutineScope,
    private val scanner: IntegrityScanner,
    private val cache: ProbeCache,
) {
    val state = scanner.state

    private val lock = Any()
    private var activeRequest: RequestKey? = null
    private var scanJob: Job? = null

    fun request(filePaths: List<String>, volumeId: String) {
        val key = requestKey(filePaths, volumeId) ?: return
        synchronized(lock) {
            val currentState = scanner.state.value
            val alreadyComplete = activeRequest == key && isSuccessfulComplete(currentState)
            val stillRunning = scanJob?.isActive == true && !currentState.done &&
                !currentState.failed && !currentState.cancelled
            if (activeRequest == key && (stillRunning || alreadyComplete)) return

            scanJob?.cancel()
            scanner.reset()
            activeRequest = key
            scanJob = scope.launch {
                scanner.scan(key.paths, depth = ProbeDepth.QUICK, volumeId = key.volumeId)
            }
        }
    }

    fun cancel() {
        synchronized(lock) {
            scanJob?.cancel()
            scanJob = null
            activeRequest = null
            scanner.reset()
        }
    }

    fun stateFor(filePaths: List<String>, volumeId: String?): IntegrityScanState {
        val key = volumeId?.let { requestKey(filePaths, it) } ?: return IntegrityScanState()
        return synchronized(lock) {
            if (activeRequest == key) scanner.state.value else IntegrityScanState()
        }
    }

    fun isCompleteFor(filePaths: List<String>, volumeId: String?): Boolean {
        val key = volumeId?.let { requestKey(filePaths, it) } ?: return false
        return synchronized(lock) {
            val current = scanner.state.value
            activeRequest == key && isSuccessfulComplete(current)
        }
    }

    suspend fun readCachedResults(
        filePaths: List<String>,
        fileMetadata: Map<String, FileMeta>,
        volumeId: String,
    ): Map<String, ProbeResult> = withContext(Dispatchers.IO) {
        require(volumeId.isNotBlank()) { "volumeId must not be blank" }
        buildMap(filePaths.size) {
            filePaths.forEach { path ->
                val metadata = fileMetadata[path] ?: return@forEach
                val key = cache.keyFor(
                    volumeId = volumeId,
                    canonicalPath = metadata.canonicalPath,
                    size = metadata.sizeBytes,
                    mtime = metadata.lastModifiedMillis,
                    depth = ProbeDepth.QUICK,
                )
                cache.get(key)?.let { put(path, it) }
            }
        }
    }

    private fun isSuccessfulComplete(state: IntegrityScanState): Boolean =
        state.done && !state.running && !state.failed && !state.cancelled && state.deferredCount == 0

    private fun requestKey(filePaths: List<String>, volumeId: String): RequestKey? {
        val stableVolumeId = volumeId.trim()
        if (stableVolumeId.isEmpty()) return null
        val paths = filePaths.distinct().sorted()
        if (paths.isEmpty()) return null
        return RequestKey(stableVolumeId, paths)
    }

    private data class RequestKey(val volumeId: String, val paths: List<String>)
}
