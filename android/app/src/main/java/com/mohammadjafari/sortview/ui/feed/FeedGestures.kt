package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.getDistance
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import com.mohammadjafari.sortview.core.model.Category
import kotlinx.coroutines.withTimeoutOrNull

/** Double-tap seek step (YouTube-style). */
internal const val FEED_SEEK_STEP_S = 10

/** Existing edge hold-to-2x behavior remains unchanged. */
internal const val FEED_HOLD_2X_MS = 400L

/** Hold duration for the temporary UI-free Peek mode. */
internal const val FEED_PEEK_HOLD_MS = 350L
private const val FEED_DOUBLE_TAP_WINDOW_MS = 260L

internal enum class FeedLongPressAction { Peek, Speed2x }
internal enum class FeedMediaTapAction { TogglePlayback, SeekBackward, SeekForward }

internal fun feedMediaDoubleTapAction(x: Float, width: Float): FeedMediaTapAction {
    if (width <= 0f) return FeedMediaTapAction.TogglePlayback
    return when {
        x < width / 3f -> FeedMediaTapAction.SeekBackward
        x > width * 2f / 3f -> FeedMediaTapAction.SeekForward
        else -> FeedMediaTapAction.TogglePlayback
    }
}

/** Center-third media holds Peek; media edge holds keep their original 2x behavior. */
internal fun feedLongPressAction(isMedia: Boolean, x: Float, width: Float): FeedLongPressAction {
    if (!isMedia) return FeedLongPressAction.Peek
    if (width <= 0f) return FeedLongPressAction.Speed2x
    return if (x in (width / 3f)..(width * 2f / 3f)) {
        FeedLongPressAction.Peek
    } else {
        FeedLongPressAction.Speed2x
    }
}

/**
 * Media tap/hold handling: single tap toggles playback; edge hold is 2x;
 * center hold is Peek; a quick second tap seeks ±10 seconds on left/right.
 */
internal fun Modifier.feedMediaGestures(
    currentIsMedia: Boolean,
    zoomed: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Int) -> Unit,
    onSeekHint: (String) -> Unit,
    onSpeed2xChange: (Boolean) -> Unit,
    onPeekChange: (Boolean) -> Unit,
): Modifier = pointerInput(currentIsMedia, zoomed) {
    if (!currentIsMedia || zoomed) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val action = feedLongPressAction(true, down.position.x, size.width.toFloat())
        val holdDuration = if (action == FeedLongPressAction.Peek) FEED_PEEK_HOLD_MS else FEED_HOLD_2X_MS
        val firstEnd = withTimeoutOrNull(holdDuration) { awaitPressEnd(down.id, down.position) }
        when (firstEnd) {
            null -> performLongPress(action, down, onPeekChange, onSpeed2xChange)
            is PressEnd.Released -> {
                val second = withTimeoutOrNull(FEED_DOUBLE_TAP_WINDOW_MS) {
                    awaitFirstDown(requireUnconsumed = false)
                }
                if (second == null) {
                    onTogglePlay()
                    return@awaitEachGesture
                }
                val secondAction = feedLongPressAction(true, second.position.x, size.width.toFloat())
                val secondHold = if (secondAction == FeedLongPressAction.Peek) FEED_PEEK_HOLD_MS else FEED_HOLD_2X_MS
                when (val secondEnd = withTimeoutOrNull(secondHold) {
                    awaitPressEnd(second.id, second.position)
                }) {
                    null -> performLongPress(secondAction, second, onPeekChange, onSpeed2xChange)
                    is PressEnd.Released -> when (feedMediaDoubleTapAction(secondEnd.position.x, size.width.toFloat())) {
                        FeedMediaTapAction.SeekBackward -> {
                            onSeek(-FEED_SEEK_STEP_S)
                            onSeekHint("-${FEED_SEEK_STEP_S}s")
                        }
                        FeedMediaTapAction.SeekForward -> {
                            onSeek(FEED_SEEK_STEP_S)
                            onSeekHint("+${FEED_SEEK_STEP_S}s")
                        }
                        FeedMediaTapAction.TogglePlayback -> onTogglePlay()
                    }
                    PressEnd.Cancelled -> onTogglePlay()
                }
            }
            PressEnd.Cancelled -> Unit
        }
    }
}

/** Image tap arbitration: preserve double-tap zoom and use a hold anywhere for Peek. */
internal fun Modifier.feedImageGestures(
    allowPeek: Boolean,
    onPeekChange: (Boolean) -> Unit,
    onDoubleTap: (Offset, IntSize) -> Unit,
): Modifier = pointerInput(allowPeek) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        when (val firstEnd = withTimeoutOrNull(FEED_PEEK_HOLD_MS) {
            awaitPressEnd(down.id, down.position)
        }) {
            null -> if (allowPeek) performLongPress(FeedLongPressAction.Peek, down, onPeekChange) { }
            else awaitPressEnd(down.id, down.position)
            is PressEnd.Released -> {
                val second = withTimeoutOrNull(FEED_DOUBLE_TAP_WINDOW_MS) {
                    awaitFirstDown(requireUnconsumed = false)
                } ?: return@awaitEachGesture
                when (withTimeoutOrNull(FEED_PEEK_HOLD_MS) {
                    awaitPressEnd(second.id, second.position)
                }) {
                    null -> if (allowPeek) {
                        performLongPress(FeedLongPressAction.Peek, second, onPeekChange) { }
                    } else {
                        awaitPressEnd(second.id, second.position)
                    }
                    is PressEnd.Released -> onDoubleTap(second.position, size)
                    PressEnd.Cancelled -> Unit
                }
            }
            PressEnd.Cancelled -> Unit
        }
    }
}

/** Long-press Peek for non-media pages that do not own image zoom gestures. */
internal fun Modifier.feedPeekOnlyGesture(
    enabled: Boolean,
    zoomed: Boolean,
    onPeekChange: (Boolean) -> Unit,
): Modifier = pointerInput(enabled, zoomed) {
    if (!enabled || zoomed) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val held = withTimeoutOrNull(FEED_PEEK_HOLD_MS) { awaitPressEnd(down.id, down.position) }
        if (held == null) {
            onPeekChange(true)
            try {
                awaitPressEnd(down.id, down.position)
            } finally {
                onPeekChange(false)
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitPressEnd(
    pointerId: PointerId,
    downPosition: Offset,
): PressEnd {
    val slop = viewConfiguration.touchSlop
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.size > 1) return PressEnd.Cancelled
        val change = event.changes.firstOrNull { it.id == pointerId } ?: return PressEnd.Cancelled
        if (change.isConsumed || (change.position - downPosition).getDistance() > slop) {
            return PressEnd.Cancelled
        }
        if (!change.pressed) return PressEnd.Released(change.position)
    }
}

private suspend fun AwaitPointerEventScope.performLongPress(
    action: FeedLongPressAction,
    down: PointerInputChange,
    onPeekChange: (Boolean) -> Unit,
    onSpeed2xChange: (Boolean) -> Unit,
) {
    when (action) {
        FeedLongPressAction.Peek -> {
            onPeekChange(true)
            try {
                awaitPressEnd(down.id, down.position)
            } finally {
                onPeekChange(false)
            }
        }
        FeedLongPressAction.Speed2x -> {
            onSpeed2xChange(true)
            try {
                while (true) {
                    val changes = awaitPointerEvent().changes
                    if (changes.none { it.id == down.id && it.pressed }) break
                }
            } finally {
                onSpeed2xChange(false)
            }
        }
    }
}

/**
 * Horizontal drag-to-send gesture on the feed pager. A drag toward an unbound
 * side never accumulates offset so nothing fires; dragging past 35% of the
 * width commits the send to [leftCat] or [rightCat].
 */
internal fun Modifier.feedHorizontalSendSwipe(
    leftCat: Category?,
    rightCat: Category?,
    zoomed: Boolean,
    getSwipeX: () -> Float,
    onSwipeXChange: (Float) -> Unit,
    onSwipingChange: (Boolean) -> Unit,
    onCommitSend: (Category) -> Unit,
): Modifier = pointerInput(leftCat?.path, rightCat?.path, zoomed) {
    val leftOn = leftCat != null
    val rightOn = rightCat != null
    if ((!leftOn && !rightOn) || zoomed) return@pointerInput
    detectHorizontalDragGestures(
        onDragStart = {
            onSwipingChange(true)
            onSwipeXChange(0f)
        },
        onDragEnd = {
            onSwipingChange(false)
            val threshold = size.width * 0.35f
            val x = getSwipeX()
            val cat = when {
                x <= -threshold && leftOn -> leftCat
                x >= threshold && rightOn -> rightCat
                else -> null
            }
            if (cat != null) onCommitSend(cat)
            onSwipeXChange(0f)
        },
        onDragCancel = {
            onSwipingChange(false)
            onSwipeXChange(0f)
        },
    ) { change, dragAmount ->
        val next = getSwipeX() + dragAmount
        val blocked = (next < 0f && !leftOn) || (next > 0f && !rightOn)
        if (blocked) {
            onSwipeXChange(0f)
        } else {
            onSwipeXChange(next)
            change.consume()
        }
    }
}

private sealed interface PressEnd {
    data class Released(val position: Offset) : PressEnd
    data object Cancelled : PressEnd
}
