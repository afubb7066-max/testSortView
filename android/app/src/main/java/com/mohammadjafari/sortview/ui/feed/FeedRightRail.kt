package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.SortFile

/** Right rail is intentionally capped at five actions: send, undo, sound, reviewed, and tools. */
@Composable
internal fun BoxScope.FeedRightRail(
    currentFile: SortFile?,
    currentIsMedia: Boolean,
    soundOn: Boolean,
    feedUndoDepth: Int,
    reviewedReady: Boolean,
    currentReviewed: Boolean,
    onOpenSend: () -> Unit,
    onUndoLast: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleReviewed: (SortFile) -> Unit,
    onOpenTools: () -> Unit,
) {
    Column(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 6.dp, bottom = 132.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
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
        )
    }
}
