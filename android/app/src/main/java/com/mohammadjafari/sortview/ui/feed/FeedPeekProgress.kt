package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal const val FEED_PEEK_PROGRESS_TEST_TAG = "feed-peek-progress"

/** Minimal 2 dp video progress line that remains visible during the Peek gesture. */
@Composable
internal fun BoxScope.FeedPeekProgress(player: Player?, visible: Boolean) {
    val activePlayer = player
    var progress by remember(activePlayer) { mutableFloatStateOf(0f) }
    LaunchedEffect(activePlayer, visible) {
        if (!visible || activePlayer == null) return@LaunchedEffect
        while (isActive) {
            val duration = activePlayer.duration
            progress = if (duration > 0L) {
                (activePlayer.currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            delay(100)
        }
    }
    if (visible) {
        Canvas(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(2.dp)
                .testTag(FEED_PEEK_PROGRESS_TEST_TAG),
        ) {
            drawRect(Color.White.copy(alpha = 0.32f))
            if (progress > 0f) {
                drawRect(color = Color.White, size = androidx.compose.ui.geometry.Size(size.width * progress, size.height))
            }
        }
    }
}
