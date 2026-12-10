package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.FeedRailPosition
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.core.model.SortFile

internal const val FEED_RIGHT_RAIL_LAYOUT_TEST_TAG = "feed-right-rail-layout"
private val RAIL_TOP_GUARD = 64.dp
private val RAIL_BOTTOM_GAP = 8.dp

/** Optional pinned actions scroll above fixed Send and Undo controls on the feed rail. */
@androidx.compose.runtime.Composable
internal fun BoxScope.FeedRightRail(
    currentFile: SortFile?,
    currentIsMedia: Boolean,
    soundOn: Boolean,
    reviewedReady: Boolean,
    currentReviewed: Boolean,
    pinnedActions: List<String>,
    railPosition: String = FeedRailPosition.RIGHT,
    bottomStackHeight: androidx.compose.ui.unit.Dp = 0.dp,
    onGoToFirst: () -> Unit,
    onGoToLast: () -> Unit,
    onRangeFromStart: () -> Unit,
    onRangeThroughEnd: () -> Unit,
    onBeginRange: () -> Unit,
    onOpenSend: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleReviewed: (SortFile) -> Unit,
    onOpenWith: (SortFile) -> Unit,
    onCustomizeShortcuts: () -> Unit,
    feedUndoDepth: Int = 0,
    onUndoLast: () -> Unit = {},
) {
    val firstDescription = stringResource(R.string.feed_go_first_file)
    val lastDescription = stringResource(R.string.feed_go_last_file)
    val sendDescription = stringResource(R.string.feed_send_title)
    val fromStartDescription = stringResource(R.string.feed_range_rail_start)
    val throughEndDescription = stringResource(R.string.feed_range_rail_end)
    val anchorDescription = stringResource(R.string.feed_range_rail_anchor)
    val fromStartLabel = stringResource(R.string.feed_range_rail_start_label)
    val throughEndLabel = stringResource(R.string.feed_range_rail_end_label)
    val anchorLabel = stringResource(R.string.feed_range_rail_anchor_label)
    val firstLabel = stringResource(R.string.feed_shortcut_first_label)
    val lastLabel = stringResource(R.string.feed_shortcut_last_label)
    val sendLabel = stringResource(R.string.feed_shortcut_send_label)
    val undoDescription = stringResource(R.string.btn_undo_move)
    val undoLabel = stringResource(R.string.feed_shortcut_undo_label)
    val openWithLabel = stringResource(R.string.feed_shortcut_open_with_label)
    val selectedActions = androidx.compose.runtime.remember(pinnedActions) {
        FeedShortcutPreferences.normalize(pinnedActions)
    }
    val isPhysicalLeft = FeedRailPosition.normalize(railPosition) == FeedRailPosition.LEFT

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().testTag(FEED_RIGHT_RAIL_LAYOUT_TEST_TAG),
    ) {
        val railHeight = (maxHeight - bottomStackHeight - RAIL_TOP_GUARD - RAIL_BOTTOM_GAP)
            .coerceAtLeast(0.dp)
        val compact = railHeight < 420.dp
        if (railHeight >= 48.dp) {
            Column(
                modifier = Modifier
                    .align(
                        if (isPhysicalLeft) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight,
                    )
                    .absolutePadding(
                        left = if (isPhysicalLeft) 6.dp else 0.dp,
                        right = if (isPhysicalLeft) 0.dp else 6.dp,
                    )
                    .padding(bottom = bottomStackHeight + RAIL_BOTTOM_GAP)
                    .height(railHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
                ) {
                    selectedActions.forEach { action ->
                        when (action) {
                            FeedShortcutPreferences.FIRST_FILE -> if (currentFile != null) {
                                RailButton(
                                    onClick = onGoToFirst,
                                    icon = {
                                        Icon(
                                            painter = androidx.compose.runtime.remember { jumpToFirstPainter(Color.White) },
                                            contentDescription = firstDescription,
                                        )
                                    },
                                    label = firstLabel,
                                    showLabel = !compact,
                                )
                            }
                            FeedShortcutPreferences.LAST_FILE -> if (currentFile != null) {
                                RailButton(
                                    onClick = onGoToLast,
                                    icon = {
                                        Icon(
                                            painter = androidx.compose.runtime.remember { jumpToLastPainter(Color.White) },
                                            contentDescription = lastDescription,
                                        )
                                    },
                                    label = lastLabel,
                                    showLabel = !compact,
                                )
                            }
                            FeedShortcutPreferences.RANGE_FROM_START -> if (currentFile != null) {
                                RailButton(
                                    onClick = onRangeFromStart,
                                    icon = {
                                        Icon(
                                            painter = androidx.compose.runtime.remember { jumpToFirstPainter(Color.White) },
                                            contentDescription = fromStartDescription,
                                        )
                                    },
                                    label = fromStartLabel,
                                    showLabel = !compact,
                                )
                            }
                            FeedShortcutPreferences.RANGE_THROUGH_END -> if (currentFile != null) {
                                RailButton(
                                    onClick = onRangeThroughEnd,
                                    icon = {
                                        Icon(
                                            painter = androidx.compose.runtime.remember { jumpToLastPainter(Color.White) },
                                            contentDescription = throughEndDescription,
                                        )
                                    },
                                    label = throughEndLabel,
                                    showLabel = !compact,
                                )
                            }
                            FeedShortcutPreferences.RANGE_ANCHOR -> if (currentFile != null) {
                                RailButton(
                                    onClick = onBeginRange,
                                    icon = {
                                        Icon(
                                            painter = androidx.compose.runtime.remember { rangeAnchorPainter(Color.White) },
                                            contentDescription = anchorDescription,
                                        )
                                    },
                                    label = anchorLabel,
                                    showLabel = !compact,
                                )
                            }
                            FeedShortcutPreferences.TOGGLE_SOUND -> if (currentIsMedia) {
                                RailButton(
                                    onClick = onToggleSound,
                                    icon = {
                                        Icon(
                                            painter = androidx.compose.runtime.remember(soundOn) {
                                                mutePainter(!soundOn, Color.White)
                                            },
                                            contentDescription = stringResource(
                                                if (soundOn) R.string.feed_mute else R.string.feed_unmute,
                                            ),
                                        )
                                    },
                                    label = stringResource(if (soundOn) R.string.feed_mute else R.string.feed_unmute),
                                    showLabel = !compact,
                                )
                            }
                            FeedShortcutPreferences.TOGGLE_REVIEWED -> if (currentFile != null && reviewedReady) {
                                RailButton(
                                    onClick = { onToggleReviewed(currentFile) },
                                    icon = {
                                        Icon(
                                            imageVector = if (currentReviewed) Icons.Filled.CheckCircle else Icons.Filled.Check,
                                            contentDescription = stringResource(
                                                if (currentReviewed) R.string.feed_reviewed_unmark
                                                else R.string.feed_reviewed_mark,
                                            ),
                                            tint = if (currentReviewed) MaterialTheme.colorScheme.primary else Color.White,
                                        )
                                    },
                                    label = stringResource(R.string.feed_reviewed_title),
                                    showLabel = !compact,
                                )
                            }
                            FeedShortcutPreferences.OPEN_WITH -> if (currentFile != null) {
                                RailButton(
                                    onClick = { onOpenWith(currentFile) },
                                    icon = {
                                        Icon(
                                            painter = androidx.compose.runtime.remember { openWithPainter(Color.White) },
                                            contentDescription = stringResource(R.string.feed_open_with),
                                        )
                                    },
                                    label = openWithLabel,
                                    showLabel = !compact,
                                )
                            }
                            else -> Unit
                        }
                    }
                }
                RailButton(
                    onClick = onOpenSend,
                    icon = {
                        Icon(Icons.Filled.Send, contentDescription = sendDescription, tint = Color.White)
                    },
                    label = sendLabel,
                    showLabel = !compact,
                    enabled = currentFile != null,
                )
                RailButton(
                    onClick = onUndoLast,
                    icon = {
                        Icon(
                            painter = androidx.compose.runtime.remember { undoPainter(Color.White) },
                            contentDescription = undoDescription,
                        )
                    },
                    label = undoLabel,
                    badge = feedUndoDepth.takeIf { it > 1 },
                    showLabel = !compact,
                    enabled = feedUndoDepth > 0,
                )
                RailButton(
                    onClick = onCustomizeShortcuts,
                    icon = {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = stringResource(R.string.feed_shortcuts_customize),
                            tint = Color.White.copy(alpha = 0.72f),
                        )
                    },
                    label = stringResource(R.string.feed_shortcuts_customize_label),
                    showLabel = false,
                    compact = true,
                )
            }
        }
    }
}
