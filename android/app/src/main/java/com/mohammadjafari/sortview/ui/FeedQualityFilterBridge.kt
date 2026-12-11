package com.mohammadjafari.sortview.ui

import com.mohammadjafari.sortview.core.controller.FeedSessionCoordinator
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.fs.DateExtractor
import com.mohammadjafari.sortview.integrity.FeedQualityProbeCoordinator
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.probe.IntegrityScanState
import com.mohammadjafari.sortview.media.probe.ProbeResult
import com.mohammadjafari.sortview.scan.FileMeta
import com.mohammadjafari.sortview.ui.feed.FeedQualityFilterSelection
import com.mohammadjafari.sortview.ui.feed.FeedQualityFilterSelectionCodec
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Thin app-boundary bridge for filter persistence, metadata dates, and on-demand probes. */
internal class FeedQualityFilterBridge(
    private val sessions: FeedSessionCoordinator,
    private val probes: FeedQualityProbeCoordinator,
) {
    val probeState: StateFlow<IntegrityScanState> get() = probes.state

    fun setFilter(selection: FeedQualityFilterSelection) {
        sessions.session.value?.let { session ->
            sessions.updateFilter(session, FeedQualityFilterSelectionCodec.encode(selection))
        }
    }

    fun requestProbe(files: List<SortFile>, volumeId: String) =
        probes.request(files.map { it.path }, volumeId)

    fun cancelProbe() = probes.cancel()

    fun probeStateFor(files: List<SortFile>, volumeId: String?) =
        probes.stateFor(files.map { it.path }, volumeId)

    fun isProbeComplete(files: List<SortFile>, volumeId: String?) =
        probes.isCompleteFor(files.map { it.path }, volumeId)

    suspend fun readProbeResults(
        files: List<SortFile>,
        fileMetadata: Map<String, FileMeta>,
        volumeId: String,
    ): Map<String, ProbeResult> = probes.readCachedResults(
        filePaths = files.map { it.path },
        fileMetadata = fileMetadata,
        volumeId = volumeId,
    )

    suspend fun mediaRecordedDates(files: List<SortFile>): Map<String, LocalDate> = withContext(Dispatchers.IO) {
        val dates = LinkedHashMap<String, LocalDate>(files.size)
        val context = currentCoroutineContext()
        files.forEach { file ->
            context.ensureActive()
            val candidates = DateExtractor.extract(File(file.path), file.group)
            val recordedDate = when (file.group) {
                MediaGroup.IMAGE -> candidates.exifDateTimeOriginal
                MediaGroup.VIDEO, MediaGroup.AUDIO -> candidates.mediaMetadataDate
                else -> null
            }
            if (recordedDate != null) dates[file.path] = recordedDate
        }
        dates
    }
}
