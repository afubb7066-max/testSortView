package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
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
import com.mohammadjafari.sortview.core.model.SortFile

/** Three range actions sit above the five existing send, undo, sound, reviewed, and tools actions. */
@Composable
internal fun BoxScope.FeedRightRail(
    currentFile: SortFile?,
    currentIsMedia: Boolean,
    soundOn: Boolean,
    feedUndoDepth: Int,
    reviewedReady: Boolean,
    currentReviewed: Boolean,
    onRangeFromStart: () -> Unit,
    onRangeThroughEnd: () -> Unit,
    onBeginRange: () -> Unit,
    onOpenSend: () -> Unit,
    onUndoLast: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleReviewed: (SortFile) -> Unit,
    onOpenTools: () -> Unit,
) {
    val fromStartDescription = stringResource(R.string.feed_range_rail_start)
    val throughEndDescription = stringResource(R.string.feed_range_rail_end)
    val anchorDescription = stringResource(R.string.feed_range_rail_anchor)
    val fromStartLabel = stringResource(R.string.feed_range_rail_start_label)
    val throughEndLabel = stringResource(R.string.feed_range_rail_end_label)
    val anchorLabel = stringResource(R.string.feed_range_rail_anchor_label)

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
            if (currentFile != null) {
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
            RailButton(
                onClick = onOpenSend,
                icon = {
                    Icon(
                        Icons.Filled.Send,
                        contentDescription = stringResource(R.string.feed_send_title),
                        tint = Color.White,
                    )
                },
                label = stringResource(R.string.feed_send_title),
                showLabel = !compact,
            )
            if (feedUndoDepth > 0) {
                RailButton(
                    onClick = onUndoLast,
                    icon = {
                        Icon(
                            painter = remember { undoPainter(Color.White) },
                            contentDescription = stringResource(R.string.btn_undo_move),
                        )
                    },
                    label = stringResource(R.string.btn_undo_move),
                    badge = feedUndoDepth.takeIf { it > 1 },
                    showLabel = !compact,
                )
            }
            if (currentIsMedia) {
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
            if (currentFile != null && reviewedReady) {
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
            RailButton(
                onClick = onOpenTools,
                icon = {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.feed_tools_title),
                        tint = Color.White,
                    )
                },
                label = stringResource(R.string.feed_tools_title),
                showLabel = !compact,
            )
        }
    }
}
