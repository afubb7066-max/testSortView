package com.mohammadjafari.sortview.ui.feed

import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.media.probe.IntegrityFinding
import com.mohammadjafari.sortview.media.probe.IntegrityScanState
import com.mohammadjafari.sortview.media.probe.IntegrityStatus
import com.mohammadjafari.sortview.media.probe.ProbeDepth
import com.mohammadjafari.sortview.ui.integrity.probeReasonStringRes

internal const val FEED_INTEGRITY_QUICK_CARD_TAG = "feed-integrity-quick-card"
internal const val FEED_AUTO_QUICK_SCAN_INDICATOR_TAG = "feed-auto-quick-scan-indicator"

/** Only automatic Quick Scan findings for the visible file are eligible for the compact feed card. */
internal fun autoQuickScanFindingForPath(
    state: IntegrityScanState,
    path: String?,
    enabled: Boolean,
): IntegrityFinding? {
    if (!enabled || path.isNullOrBlank() || state.depth != ProbeDepth.QUICK) return null
    return (state.definitelyCorrupt.asSequence() + state.suspect.asSequence())
        .firstOrNull { it.path == path }
}

/** A compact, tappable status chip showing background scan progress or its result count. */
@Composable
internal fun BoxScope.FeedAutoQuickScanIndicator(
    enabled: Boolean,
    state: IntegrityScanState,
    onClick: () -> Unit,
) {
    if (!enabled || (!state.running && !state.done)) return
    val findingCount = state.definitelyCorrupt.size + state.suspect.size + state.wrongExtension.size
    val label = when {
        state.running && state.paused -> stringResource(R.string.feed_auto_scan_paused, state.scanned, state.total)
        state.running -> stringResource(R.string.feed_auto_scan_running, state.scanned, state.total)
        state.failed -> stringResource(R.string.feed_auto_scan_failed)
        else -> stringResource(R.string.feed_auto_scan_complete, findingCount)
    }
    CompositionLocalProvider(LocalLayoutDirection provides localizedFeedTextDirection()) {
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 58.dp)
                .clickable(onClick = onClick)
                .testTag(FEED_AUTO_QUICK_SCAN_INDICATOR_TAG),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.94f),
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 3.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.running && !state.paused) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                }
                Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

/** Immediate per-file action card; Deep Scan and ambiguous results remain an explicit user choice. */
@Composable
internal fun BoxScope.FeedIntegrityQuickCard(
    finding: IntegrityFinding,
    bottomStackHeight: Dp,
    onSendToCategory: () -> Unit,
    onIgnore: () -> Unit,
) {
    val classification = when (finding.result.status) {
        IntegrityStatus.DEFINITELY_CORRUPT -> stringResource(R.string.feed_integrity_confirmed)
        IntegrityStatus.SUSPECT -> stringResource(R.string.feed_integrity_suspect)
        else -> return
    }
    CompositionLocalProvider(LocalLayoutDirection provides localizedFeedTextDirection()) {
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = bottomStackHeight + 8.dp)
                .testTag(FEED_INTEGRITY_QUICK_CARD_TAG),
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = stringResource(R.string.feed_integrity_quick_title),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = "$classification · ${finding.name}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(probeReasonStringRes(finding.result.reason)),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onIgnore) {
                        Text(stringResource(R.string.feed_integrity_ignore))
                    }
                    Button(onClick = onSendToCategory) {
                        Text(stringResource(R.string.feed_integrity_send))
                    }
                }
            }
        }
    }
}

@Composable
private fun localizedFeedTextDirection(): LayoutDirection =
    if (LocalContext.current.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }
