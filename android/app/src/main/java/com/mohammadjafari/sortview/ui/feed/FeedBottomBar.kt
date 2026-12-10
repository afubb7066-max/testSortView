package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup

internal const val FEED_UNDO_PILL_TEST_TAG = "feed-undo-pill"

/** Centre/top transient status overlays: paused play icon, ±10s seek badge, 2x badge, swipe sticker. */
@Composable
internal fun BoxScope.FeedCenterIndicators(
    pausedNow: Boolean,
    currentIsMedia: Boolean,
    playerFailed: Boolean,
    hasFiles: Boolean,
    seekHint: String?,
    speed2x: Boolean,
    swiping: Boolean,
    swipeX: Float,
    boxWidthPx: Int,
    leftCat: Category?,
    rightCat: Category?,
    categoryAvatars: Map<String, String>,
) {
    if (pausedNow && currentIsMedia && !playerFailed && hasFiles) {
        Icon(
            Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.align(Alignment.Center).size(72.dp),
        )
    }
    seekHint?.let { hint ->
        Text(
            text = hint,
            color = Color.White,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier
                .align(Alignment.Center)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    if (speed2x) {
        Text(
            text = stringResource(R.string.feed_speed_2x),
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 56.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
    if (swiping && swipeX != 0f) {
        val cat = if (swipeX < 0) leftCat else rightCat
        if (cat != null) FeedSwipeSticker(cat, categoryAvatars[cat.path], swipeX, boxWidthPx)
    }
}

/** Bottom stack: snackbar, caption/media controls, swipe hints, the conditional undo pill, and destination dock. */
@Composable
internal fun BoxScope.FeedBottomOverlay(
    snackbar: SnackbarHostState,
    player: Player?,
    playerFailed: Boolean,
    currentIsMedia: Boolean,
    currentFile: SortFile?,
    leftCat: Category?,
    rightCat: Category?,
    feedUndoDepth: Int,
    onUndoLast: () -> Unit,
    showQuickDock: Boolean,
    quickCats: List<Category>,
    categoryAvatars: Map<String, String>,
    onSendCategory: (Category) -> Unit,
    onLongPressCategory: (Category) -> Unit,
    onHeightMeasured: (Int) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .imePadding()
            .onSizeChanged { onHeightMeasured(it.height) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SnackbarHost(hostState = snackbar, modifier = Modifier.padding(horizontal = 12.dp))
        if (playerFailed && currentIsMedia && currentFile != null) {
            Text(
                text = stringResource(
                    if (currentFile.group == MediaGroup.AUDIO) R.string.err_audio_playback_failed
                    else R.string.err_video_playback_failed,
                ),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        FeedCaptionRow(currentFile)
        FeedSeekbar(player = player, visible = currentIsMedia && !playerFailed)
        if (leftCat != null || rightCat != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                leftCat?.let { SwipeHintPill(it, categoryAvatars, leading = true) }
                    ?: Spacer(Modifier.width(8.dp))
                rightCat?.let { SwipeHintPill(it, categoryAvatars, leading = false) }
                    ?: Spacer(Modifier.width(8.dp))
            }
        }
        if (feedUndoDepth > 0) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.Start,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onUndoLast)
                        .testTag(FEED_UNDO_PILL_TEST_TAG)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = remember { undoPainter(Color.White) },
                        contentDescription = stringResource(R.string.btn_undo_move),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        stringResource(R.string.btn_undo_move),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (feedUndoDepth > 1) {
                        Text(
                            feedUndoDepth.toString(),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
        if (showQuickDock) {
            QuickDock(
                cats = quickCats,
                avatars = categoryAvatars,
                onSend = onSendCategory,
                onLongPress = onLongPressCategory,
            )
        }
    }
}
