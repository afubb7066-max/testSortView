package com.mohammadjafari.sortview.integrity

import com.mohammadjafari.sortview.core.controller.FolderScanLifecycle
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.probe.IntegrityScanState
import com.mohammadjafari.sortview.media.probe.IntegrityScanner
import com.mohammadjafari.sortview.media.probe.ProbeDepth
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Starts one opt-in Quick Scan only after the matching folder listing is ready. */
internal class AutoQuickScanCoordinator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val prefs: StateFlow<FeedPrefs>,
    private val scanner: IntegrityScanner,
) : FolderScanLifecycle {

    val scanState: StateFlow<IntegrityScanState> = scanner.state

    fun removePaths(paths: Set<String>) = scanner.removePaths(paths)

    private val events = Channel<Event>(Channel.UNLIMITED)
    private var enabled = false
    private var currentFolder = ""
    private var listingReady = false
    private var scanJob: Job? = null

    init {
        scope.launch { for (event in events) handle(event) }
        scope.launch {
            prefs.map { it.autoQuickScanEnabled }.distinctUntilChanged().collect { enabled ->
                events.send(Event.EnabledChanged(enabled))
            }
        }
    }

    override fun onScanStarted(folderPath: String) {
        events.trySend(Event.ScanStarted(folderPath))
    }

    override fun onListingReady(folderPath: String) {
        events.trySend(Event.ListingReady(folderPath))
    }

    private fun handle(event: Event) {
        when (event) {
            is Event.EnabledChanged -> {
                enabled = event.enabled
                if (enabled) startIfReady() else cancelCurrentScan()
            }
            is Event.ScanStarted -> {
                cancelCurrentScan()
                scanner.reset()
                currentFolder = event.folderPath
                listingReady = false
            }
            is Event.ListingReady -> {
                currentFolder = event.folderPath
                listingReady = true
                startIfReady()
            }
        }
    }

    private fun startIfReady() {
        if (!enabled || !listingReady || currentFolder.isBlank()) return
        val current = state.value
        if (current.candidateFolder != currentFolder || current.scanning) return
        val filePaths = current.files.map { it.path }
        if (filePaths.isEmpty()) return

        cancelCurrentScan()
        scanner.reset()
        val volumeId = runCatching { Paths.storageVolumeId(File(currentFolder)) }.getOrDefault("default")
        scanJob = scope.launch {
            scanner.scan(filePaths = filePaths, depth = ProbeDepth.QUICK, volumeId = volumeId)
        }
    }

    private fun cancelCurrentScan() {
        scanJob?.cancel()
        scanJob = null
    }

    private sealed interface Event {
        data class EnabledChanged(val enabled: Boolean) : Event
        data class ScanStarted(val folderPath: String) : Event
        data class ListingReady(val folderPath: String) : Event
    }
}
