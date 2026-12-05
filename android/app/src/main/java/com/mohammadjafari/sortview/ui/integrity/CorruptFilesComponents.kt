package com.mohammadjafari.sortview.ui.integrity

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.media.probe.IntegrityFinding
import com.mohammadjafari.sortview.media.probe.IntegrityScanState
import com.mohammadjafari.sortview.media.probe.IntegrityStatus
import com.mohammadjafari.sortview.media.probe.ProbeDepth
import java.util.Locale
import kotlinx.coroutines.delay

/** Reusable UI subcomponents for [CorruptFilesScreen]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScanControlHeader(
    selectedDepth: ProbeDepth,
    scanState: IntegrityScanState,
    hasSourceFolder: Boolean,
    onStart: (ProbeDepth) -> Unit,
    onTogglePause: () -> Unit,
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(scanState.running, scanState.startedAtMs) {
        nowMs = System.currentTimeMillis()
        if (scanState.running) {
            while (true) {
                delay(1_000L)
                nowMs = System.currentTimeMillis()
            }
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = selectedDepth == ProbeDepth.QUICK,
                    onClick = { if (hasSourceFolder) onStart(ProbeDepth.QUICK) },
                    label = { Text(stringResource(R.string.corrupt_mode_quick)) },
                )
                FilterChip(
                    selected = selectedDepth == ProbeDepth.DEEP,
                    onClick = { if (hasSourceFolder) onStart(ProbeDepth.DEEP) },
                    label = { Text(stringResource(R.string.corrupt_mode_deep)) },
                )
                Spacer(Modifier.weight(1f))
                if (scanState.running) {
                    OutlinedButton(onClick = onTogglePause) {
                        Text(
                            if (scanState.paused) {
                                stringResource(R.string.corrupt_resume)
                            } else {
                                stringResource(R.string.corrupt_pause)
                            },
                        )
                    }
                } else if (hasSourceFolder) {
                    OutlinedButton(onClick = { onStart(selectedDepth) }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.corrupt_start_scan))
                    }
                }
            }

            if (scanState.running || scanState.done) {
                val successful = scanState.done && !scanState.failed && !scanState.cancelled
                val frac = when {
                    successful -> 1f
                    scanState.discovered > 0 ->
                        (scanState.processed.toFloat() / scanState.discovered.toFloat()).coerceIn(0f, 1f)
                    else -> 0f
                }
                if (scanState.running) {
                    if (scanState.discovering) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                    }
                }
                Text(
                    text = if (scanState.running && scanState.discovering) {
                        stringResource(
                            R.string.corrupt_discovery_summary,
                            scanState.discovered,
                            scanState.scanned,
                            scanState.definitelyCorrupt.size,
                            scanState.suspect.size,
                        )
                    } else {
                        stringResource(
                            R.string.corrupt_progress_summary,
                            scanState.scanned,
                            scanState.total,
                            scanState.definitelyCorrupt.size,
                            scanState.suspect.size,
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val elapsedMs = (nowMs - scanState.startedAtMs).coerceAtLeast(0L)
                val percent = if (successful) {
                    100
                } else if (scanState.discovered > 0) {
                    ((scanState.processed.toLong() * 100L) / scanState.discovered)
                        .toInt()
                        .coerceIn(0, 100)
                } else {
                    0
                }
                val eta = when {
                    scanState.failed || scanState.cancelled -> stringResource(R.string.corrupt_eta_unavailable)
                    scanState.discovering || (scanState.processed == 0 && scanState.discovered > 0) ->
                        stringResource(R.string.corrupt_eta_calculating)
                    successful -> formatScanDuration(0L)
                    scanState.processed > 0 -> {
                        val remaining = (scanState.discovered - scanState.processed).coerceAtLeast(0)
                        formatScanDuration((elapsedMs.toDouble() / scanState.processed * remaining).toLong())
                    }
                    else -> stringResource(R.string.corrupt_eta_calculating)
                }
                Text(
                    text = stringResource(
                        if (scanState.discovering) {
                            R.string.corrupt_metrics_discovering
                        } else {
                            R.string.corrupt_metrics_scanning
                        },
                        percent,
                        formatScanDuration(elapsedMs),
                        eta,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun ScanInfoBanner(
    wrongExtCount: Int,
    deferredCount: Int,
    ignoredCount: Int,
    unsupportedCount: Int,
    failed: Boolean,
) {
    if (!failed && wrongExtCount <= 0 && deferredCount <= 0 && ignoredCount <= 0 && unsupportedCount <= 0) return
    val noteColor = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            if (failed) Icons.Filled.Warning else Icons.Filled.Info,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = noteColor,
        )
        val parts = mutableListOf<String>()
        if (failed) parts.add(stringResource(R.string.corrupt_scan_failed))
        if (wrongExtCount > 0) {
            parts.add(stringResource(R.string.corrupt_wrong_ext_note, wrongExtCount))
        }
        if (deferredCount > 0) {
            parts.add(stringResource(R.string.corrupt_deferred_note, deferredCount))
        }
        if (ignoredCount > 0) {
            parts.add(stringResource(R.string.corrupt_ignored_note, ignoredCount))
        }
        if (unsupportedCount > 0) {
            parts.add(stringResource(R.string.corrupt_unsupported_note, unsupportedCount))
        }
        Text(
            text = parts.joinToString(" • "),
            style = MaterialTheme.typography.bodySmall,
            color = noteColor,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TypeFilterBar(
    current: IntegrityTypeFilter,
    onSelect: (IntegrityTypeFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val options = listOf(
            IntegrityTypeFilter.ALL to R.string.corrupt_filter_all,
            IntegrityTypeFilter.IMAGE to R.string.corrupt_filter_image,
            IntegrityTypeFilter.VIDEO to R.string.corrupt_filter_video,
            IntegrityTypeFilter.AUDIO to R.string.corrupt_filter_audio,
            IntegrityTypeFilter.DOC_ARCHIVE to R.string.corrupt_filter_doc,
        )
        for ((filter, labelRes) in options) {
            FilterChip(
                selected = current == filter,
                onClick = { onSelect(filter) },
                label = { Text(stringResource(labelRes)) },
            )
        }
    }
}

@Composable
internal fun FindingRow(
    finding: IntegrityFinding,
    checked: Boolean,
    onToggle: () -> Unit,
    onIgnore: () -> Unit,
    allowIgnore: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(finding.result.kind.topColor)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = finding.result.kind.cardLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = finding.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val wrongExtension = finding.result.status == IntegrityStatus.WRONG_EXTENSION
                Icon(
                    if (wrongExtension) Icons.Filled.Info else Icons.Filled.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = if (wrongExtension) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                )
                Text(
                    text = "${stringResource(probeReasonStringRes(finding.result.reason))} • ${formatByteSize(finding.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (allowIgnore) {
            TextButton(onClick = onIgnore) {
                Text(stringResource(R.string.corrupt_ignore_btn))
            }
        }
    }
}

@Composable
internal fun EmptyCenterNote(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatScanDuration(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1_000L)
    val seconds = totalSeconds % 60L
    val minutes = (totalSeconds / 60L) % 60L
    val hours = totalSeconds / 3_600L
    return if (hours > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60L, seconds)
    }
}
