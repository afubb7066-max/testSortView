package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

internal const val FEED_FILTER_SHEET_TAG = "feed-quality-filter-sheet"
internal const val FEED_FILTER_ACTIVE_BAR_TAG = "feed-quality-filter-active-bar"
internal const val FEED_FILTER_PROBE_BANNER_TAG = "feed-quality-filter-probe-banner"

/** Session-backed filter editor. Edits are staged locally until the user applies them. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FeedFilterSheet(
    selection: FeedQualityFilterSelection,
    onApply: (FeedQualityFilterSelection) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(selection) { mutableStateOf(selection) }
    var showFromPicker by remember { mutableStateOf(false) }
    var showThroughPicker by remember { mutableStateOf(false) }
    val fromPickerState = rememberDatePickerState(initialSelectedDateMillis = draft.fromDate?.toUtcMillis())
    val throughPickerState = rememberDatePickerState(initialSelectedDateMillis = draft.throughDate?.toUtcMillis())
    LaunchedEffect(draft.fromDate) { fromPickerState.selectedDateMillis = draft.fromDate?.toUtcMillis() }
    LaunchedEffect(draft.throughDate) { throughPickerState.selectedDateMillis = draft.throughDate?.toUtcMillis() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(FEED_FILTER_SHEET_TAG)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.feed_filter_title), style = MaterialTheme.typography.titleLarge)
            FilterSectionTitle(R.string.feed_filter_size_title)
            PresetChips(
                options = FeedSizePreset.entries,
                selected = draft.size,
                label = { stringResource(it.labelResource()) },
                onSelect = { draft = draft.copy(size = if (draft.size == it) null else it) },
            )

            FilterSectionTitle(R.string.feed_filter_resolution_title)
            PresetChips(
                options = FeedResolutionPreset.entries,
                selected = draft.resolution,
                label = { stringResource(it.labelResource()) },
                onSelect = { draft = draft.copy(resolution = if (draft.resolution == it) null else it) },
            )

            FilterSectionTitle(R.string.feed_filter_duration_title)
            PresetChips(
                options = FeedDurationPreset.entries,
                selected = draft.duration,
                label = { stringResource(it.labelResource()) },
                onSelect = { draft = draft.copy(duration = if (draft.duration == it) null else it) },
            )

            FilterSectionTitle(R.string.feed_filter_date_title)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = { showFromPicker = true }) {
                    Text(stringResource(R.string.feed_filter_date_from, draft.fromDate.labelOrNone()))
                }
                TextButton(onClick = { showThroughPicker = true }) {
                    Text(stringResource(R.string.feed_filter_date_through, draft.throughDate.labelOrNone()))
                }
            }
            PresetChips(
                options = FeedQualityDateSource.entries,
                selected = draft.dateSource,
                label = { stringResource(it.labelResource()) },
                onSelect = { draft = draft.copy(dateSource = it) },
            )
            Text(
                text = stringResource(R.string.feed_filter_date_source_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { draft = FeedQualityFilterSelection() }) {
                    Text(stringResource(R.string.feed_filter_clear_all))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    TextButton(onClick = { onApply(draft); onDismiss() }) {
                        Text(stringResource(R.string.feed_filter_apply))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showFromPicker) {
        DatePickerDialog(
            onDismissRequest = { showFromPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    fromPickerState.selectedDateMillis?.let { millis ->
                        val date = millis.toUtcDate()
                        draft = draft.copy(
                            fromDate = date,
                            throughDate = draft.throughDate?.takeIf { !it.isBefore(date) } ?: date,
                        )
                    }
                    showFromPicker = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showFromPicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) { DatePicker(state = fromPickerState) }
    }
    if (showThroughPicker) {
        DatePickerDialog(
            onDismissRequest = { showThroughPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    throughPickerState.selectedDateMillis?.let { millis ->
                        val date = millis.toUtcDate()
                        draft = draft.copy(
                            throughDate = date,
                            fromDate = draft.fromDate?.takeIf { !it.isAfter(date) } ?: date,
                        )
                    }
                    showThroughPicker = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showThroughPicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) { DatePicker(state = throughPickerState) }
    }
}

@Composable
private fun FilterSectionTitle(resource: Int) {
    Text(stringResource(resource), style = MaterialTheme.typography.titleSmall)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> PresetChips(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = selected == option,
                onClick = { onSelect(option) },
                label = { Text(label(option)) },
            )
        }
    }
}

@Composable
internal fun BoxScope.FeedQualityFilterActiveBar(
    selection: FeedQualityFilterSelection,
    topPadding: Dp = 104.dp,
    onOpen: () -> Unit,
    onClear: () -> Unit,
) {
    if (!selection.isActive) return
    Row(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(start = 12.dp, top = topPadding, end = 12.dp)
            .testTag(FEED_FILTER_ACTIVE_BAR_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilterChip(
            selected = true,
            onClick = onOpen,
            label = { Text(stringResource(R.string.feed_filter_active_count, selection.activeGroupCount)) },
        )
        TextButton(onClick = onClear) {
            Text(stringResource(R.string.feed_filter_clear_all))
        }
    }
}

@Composable
internal fun BoxScope.FeedQualityProbeBanner(
    running: Boolean,
    paused: Boolean,
    failed: Boolean,
    cancelled: Boolean,
    scanned: Int,
    total: Int,
    pendingCount: Int,
    retryEnabled: Boolean,
    topPadding: Dp = 58.dp,
    onRetry: () -> Unit,
) {
    if (!running && !failed && !cancelled && pendingCount == 0) return
    Surface(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(start = 12.dp, top = topPadding, end = 12.dp)
            .testTag(FEED_FILTER_PROBE_BANNER_TAG),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (running && !paused) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            }
            val progressText = when {
                failed -> stringResource(R.string.feed_filter_probe_failed, pendingCount)
                cancelled -> stringResource(R.string.feed_filter_probe_cancelled, pendingCount)
                paused -> stringResource(R.string.feed_filter_probe_paused, scanned, total, pendingCount)
                total > 0 -> stringResource(R.string.feed_filter_probe_progress, scanned, total, pendingCount)
                else -> stringResource(R.string.feed_filter_probe_starting, pendingCount)
            }
            Text(
                text = progressText,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!running) {
                TextButton(onClick = onRetry, enabled = retryEnabled) {
                    Text(stringResource(R.string.feed_filter_probe_retry))
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.FeedQualityFilterEmptyState(onClear: () -> Unit) {
    Column(
        modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.feed_filter_empty_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.feed_filter_empty_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onClear) {
            Text(stringResource(R.string.feed_filter_clear_all))
        }
    }
}

private fun FeedSizePreset.labelResource(): Int = when (this) {
    FeedSizePreset.UNDER_100_KB -> R.string.feed_filter_size_under_100kb
    FeedSizePreset.UNDER_1_MB -> R.string.feed_filter_size_under_1mb
    FeedSizePreset.OVER_10_MB -> R.string.feed_filter_size_over_10mb
    FeedSizePreset.OVER_50_MB -> R.string.feed_filter_size_over_50mb
    FeedSizePreset.OVER_200_MB -> R.string.feed_filter_size_over_200mb
}

private fun FeedResolutionPreset.labelResource(): Int = when (this) {
    FeedResolutionPreset.HD_720 -> R.string.feed_filter_resolution_720p
    FeedResolutionPreset.FULL_HD_1080 -> R.string.feed_filter_resolution_1080p
    FeedResolutionPreset.UHD_4K -> R.string.feed_filter_resolution_4k
}

private fun FeedDurationPreset.labelResource(): Int = when (this) {
    FeedDurationPreset.UNDER_5_SECONDS -> R.string.feed_filter_duration_under_5s
    FeedDurationPreset.UNDER_30_SECONDS -> R.string.feed_filter_duration_under_30s
    FeedDurationPreset.OVER_5_MINUTES -> R.string.feed_filter_duration_over_5m
}

private fun FeedQualityDateSource.labelResource(): Int = when (this) {
    FeedQualityDateSource.FILE_MODIFIED -> R.string.feed_filter_date_file_modified
    FeedQualityDateSource.MEDIA_RECORDED -> R.string.feed_filter_date_media_recorded
}

@Composable
private fun LocalDate?.labelOrNone(): String = this?.toString() ?: stringResource(R.string.feed_filter_date_any)

private fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.toUtcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
