package com.mohammadjafari.sortview.ui.feed

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.probe.IntegrityScanState
import com.mohammadjafari.sortview.scan.FileMeta
import com.mohammadjafari.sortview.ui.SortViewModel
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class FeedQualityFilterUiState(
    val selection: FeedQualityFilterSelection,
    val filteredFiles: List<SortFile>,
    val probeFiles: List<SortFile>,
    val volumeId: String?,
    val metadataLoading: Boolean,
    val pendingProbeCount: Int,
    val probeState: IntegrityScanState,
    val probeComplete: Boolean,
    val probeCanRetry: Boolean,
)

/** Loads selected filter inputs on IO and reapplies the pure S37 engine as probes finish. */
@Composable
internal fun rememberFeedQualityFilterState(
    vm: SortViewModel,
    allFiles: List<SortFile>,
    hidden: Set<String>,
    typeFilter: List<String>,
    showReviewed: Boolean,
    reviewedPaths: Set<String>,
    checkedReviewedPaths: Set<String>,
    serializedFilter: String?,
    volumeId: String?,
    folderScanning: Boolean,
    refreshGeneration: Int,
): FeedQualityFilterUiState {
    val files = rememberFeedSourceFiles(
        allFiles, hidden, typeFilter, showReviewed, reviewedPaths, checkedReviewedPaths,
    )
    val selection = remember(serializedFilter) { FeedQualityFilterSelectionCodec.decode(serializedFilter) }
    val spec = remember(selection) { selection.toSpec() }
    val probeFiles = remember(files, selection) {
        when {
            selection.duration != null -> files.filter { it.group == MediaGroup.VIDEO }
            selection.resolution != null -> files.filter { it.group == MediaGroup.VIDEO || it.group == MediaGroup.IMAGE }
            else -> emptyList()
        }
    }
    val scannerSnapshot by vm.feedQuality.probeState.collectAsState()
    val probeState = remember(probeFiles, volumeId, scannerSnapshot) {
        vm.feedQuality.probeStateFor(probeFiles, volumeId)
    }
    val probeComplete = vm.feedQuality.isProbeComplete(probeFiles, volumeId)
    var fileMetadata by remember(files, selection, refreshGeneration) {
        mutableStateOf<Map<String, FileMeta>>(emptyMap())
    }
    var mediaDates by remember(files, selection, refreshGeneration) {
        mutableStateOf<Map<String, LocalDate>>(emptyMap())
    }
    var metadataLoading by remember(files, selection, refreshGeneration) { mutableStateOf(selection.isActive) }
    var result by remember(files, selection, volumeId, refreshGeneration) {
        mutableStateOf(FeedQualityFilterResult(files, pendingProbeCount = 0, excludedCount = 0))
    }

    LaunchedEffect(files, selection, volumeId, refreshGeneration, folderScanning) {
        if (!selection.isActive || folderScanning) {
            fileMetadata = emptyMap()
            mediaDates = emptyMap()
            metadataLoading = false
            result = FeedQualityFilterResult(files, 0, 0)
            return@LaunchedEffect
        }

        metadataLoading = true
        try {
            val needsFileMetadata = spec.minimumSizeBytesExclusive != null ||
                spec.maximumSizeBytesExclusive != null ||
                (spec.hasDateRange && spec.dateSource == FeedQualityDateSource.FILE_MODIFIED) ||
                spec.needsProbeData
            val metadataFiles = if (spec.needsProbeData && spec.minimumSizeBytesExclusive == null &&
                spec.maximumSizeBytesExclusive == null &&
                !(spec.hasDateRange && spec.dateSource == FeedQualityDateSource.FILE_MODIFIED)
            ) probeFiles else files
            fileMetadata = if (needsFileMetadata) vm.fileMetadataForSort(metadataFiles) else emptyMap()
            mediaDates = if (spec.hasDateRange && spec.dateSource == FeedQualityDateSource.MEDIA_RECORDED) {
                vm.feedQuality.mediaRecordedDates(files)
            } else {
                emptyMap()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            fileMetadata = emptyMap()
            mediaDates = emptyMap()
        } finally {
            metadataLoading = false
        }
    }

    LaunchedEffect(probeFiles, selection.needsProbeData, volumeId, folderScanning) {
        if (selection.needsProbeData && !folderScanning && probeFiles.isNotEmpty() && !volumeId.isNullOrBlank()) {
            vm.feedQuality.requestProbe(probeFiles, volumeId)
        } else {
            vm.feedQuality.cancelProbe()
        }
    }

    LaunchedEffect(
        files,
        selection,
        volumeId,
        fileMetadata,
        mediaDates,
        metadataLoading,
        folderScanning,
        refreshGeneration,
        probeState,
        probeComplete,
    ) {
        if (!selection.isActive) {
            result = FeedQualityFilterResult(files, 0, 0)
            return@LaunchedEffect
        }
        if (metadataLoading || folderScanning) {
            result = FeedQualityFilterResult(files, 0, 0)
            return@LaunchedEffect
        }

        try {
            val completedResults = if (spec.needsProbeData && !volumeId.isNullOrBlank()) {
                vm.feedQuality.readProbeResults(probeFiles, fileMetadata, volumeId)
            } else {
                emptyMap()
            }
            result = withContext(Dispatchers.Default) {
                val probePaths = probeFiles.mapTo(HashSet()) { it.path }
                val snapshots = if (spec.needsProbeData) {
                    files.associate { file ->
                        val snapshot = when {
                            file.path !in probePaths -> FeedQualityProbeSnapshot.Completed(null)
                            completedResults[file.path] != null ->
                                FeedQualityProbeSnapshot.Completed(completedResults.getValue(file.path))
                            probeComplete -> FeedQualityProbeSnapshot.Completed(null)
                            else -> FeedQualityProbeSnapshot.Pending
                        }
                        file.path to snapshot
                    }
                } else {
                    emptyMap()
                }
                FeedQualityFilter.apply(
                    files = files,
                    spec = spec,
                    fileMetadata = fileMetadata,
                    mediaRecordedDates = mediaDates,
                    probeSnapshots = snapshots,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            result = withContext(Dispatchers.Default) {
                FeedQualityFilter.apply(
                    files = files,
                    spec = spec,
                    fileMetadata = fileMetadata,
                    mediaRecordedDates = mediaDates,
                )
            }
        }
    }

    return FeedQualityFilterUiState(
        selection = selection,
        filteredFiles = result.files,
        probeFiles = probeFiles,
        volumeId = volumeId,
        metadataLoading = metadataLoading,
        pendingProbeCount = result.pendingProbeCount,
        probeState = probeState,
        probeComplete = probeComplete,
        probeCanRetry = !volumeId.isNullOrBlank() && probeFiles.isNotEmpty(),
    )
}
