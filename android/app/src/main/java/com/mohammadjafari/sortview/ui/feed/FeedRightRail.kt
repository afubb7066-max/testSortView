package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.core.model.SortFile

/** Only user-pinned operational actions appear on the rail; destination categories stay in QuickDock. */
@Composable
internal fun BoxScope.FeedRightRail(
    currentFile: SortFile?,
    currentIsMedia: Boolean,
    soundOn: Boolean,
    reviewedReady: Boolean,
    currentReviewed: Boolean,
    pinnedActions: List<String>,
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
    val openWithLabel = stringResource(R.string.feed_shortcut_open_with_label)
    val customizeLabel = stringResource(R.string.feed_shortcuts_customize_label)
    val selectedActions = remember(pinnedActions) { FeedShortcutPreferences.normalize(pinnedActions) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val compact = maxHeight < 680.dp
        val tight = maxHeight < 760.dp
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 6.dp, bottom = if (tight) 112.dp else 132.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (tight) 4.dp else 8.dp),
        ) {
            selectedActions.forEach { action ->
                when (action) {
                    FeedShortcutPreferences.FIRST_FILE -> if (currentFile != null) {
                        RailButton(
                            onClick = onGoToFirst,
                            icon = {
                                Icon(
                                    painter = remember { jumpToFirstPainter(Color.White) },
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
                                    painter = remember { jumpToLastPainter(Color.White) },
                                    contentDescription = lastDescription,
                                )
                            },
                            label = lastLabel,
                            showLabel = !compact,
                        )
                    }
                    FeedShortcutPreferences.SEND_TO_CATEGORY -> if (currentFile != null) {
                        RailButton(
                            onClick = onOpenSend,
                            icon = {
                                Icon(Icons.Filled.Send, contentDescription = sendDescription, tint = Color.White)
                            },
                            label = sendLabel,
                            showLabel = !compact,
                        )
                    }
                    FeedShortcutPreferences.RANGE_FROM_START -> if (currentFile != null) {
                        RailButton(
                            onClick = onRangeFromStart,
                            icon = {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Filled.KeyboardArrowLeft,
                                        contentDescription = fromStartDescription,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = fromStartLabel,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                    )
                                }
                            },
                            label = fromStartLabel,
                            showLabel = false,
                        )
                    }
                    FeedShortcutPreferences.RANGE_THROUGH_END -> if (currentFile != null) {
                        RailButton(
                            onClick = onRangeThroughEnd,
                            icon = {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Filled.KeyboardArrowRight,
                                        contentDescription = throughEndDescription,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = throughEndLabel,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                    )
                                }
                            },
                            label = throughEndLabel,
                            showLabel = false,
                        )
                    }
                    FeedShortcutPreferences.RANGE_ANCHOR -> if (currentFile != null) {
                        RailButton(
                            onClick = onBeginRange,
                            icon = {
                                Text(
                                    text = anchorLabel,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.semantics { contentDescription = anchorDescription },
                                )
                            },
                            label = anchorLabel,
                            showLabel = false,
                        )
                    }
                    FeedShortcutPreferences.TOGGLE_SOUND -> if (currentIsMedia) {
                        RailButton(
                            onClick = onToggleSound,
                            icon = {
                                Icon(
                                    painter = remember(soundOn) { mutePainter(!soundOn, Color.White) },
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
                                    painter = remember { openWithPainter(Color.White) },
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
            RailButton(
                onClick = onCustomizeShortcuts,
                icon = {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = stringResource(R.string.feed_shortcuts_customize),
                        tint = Color.White,
                    )
                },
                label = customizeLabel,
                showLabel = !compact,
            )
        }
    }
}
