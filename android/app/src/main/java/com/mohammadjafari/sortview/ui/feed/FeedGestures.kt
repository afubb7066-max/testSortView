package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import com.mohammadjafari.sortview.core.model.Category
import kotlinx.coroutines.withTimeoutOrNull

/** Double-tap seek step (YouTube-style). */
internal const val FEED_SEEK_STEP_S = 10

/** A press longer than this is a hold-to-2x, never a pause tap. */
internal const val FEED_HOLD_2X_MS = 400L

/**
 * Media tap & hold gestures on the feed pager:
 *  - single tap flips play/pause immediately;
 *  - hold past [FEED_HOLD_2X_MS] switches to 2x playback until all fingers lift;
 *  - quick second tap within 260 ms undoes the pause toggle and seeks ±10 s
 *    on the left/right thirds of the viewport.
 */
internal fun Modifier.feedMediaGestures(
    currentIsMedia: Boolean,
    zoomed: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Int) -> Unit,
    onSeekHint: (String) -> Unit,
    onSpeed2xChange: (Boolean) -> Unit,
): Modifier = pointerInput(currentIsMedia, zoomed) {
    if (!currentIsMedia || zoomed) return@pointerInput
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        val downAt = System.currentTimeMillis()
        var hold = false
        var upPos: Offset? = null
        while (true) {
            val remaining = FEED_HOLD_2X_MS - (System.currentTimeMillis() - downAt)
            if (remaining <= 0) {
                hold = true
                break
            }
            val ev = withTimeoutOrNull(remaining) { awaitPointerEvent() }
            if (ev == null) {
                hold = true
                break
            }
            if (ev.changes.any { it.isConsumed }) break
            if (ev.changes.none { it.pressed }) {
                upPos = ev.changes.first().position
                break
            }
        }
        if (hold) {
            onSpeed2xChange(true)
            while (true) {
                val ev = awaitPointerEvent()
                if (ev.changes.all { !it.pressed }) break
            }
            onSpeed2xChange(false)
            return@awaitEachGesture
        }
        if (upPos == null) return@awaitEachGesture
        onTogglePlay()
        val second = withTimeoutOrNull(260) {
            awaitFirstDown(requireUnconsumed = false)
        }
        if (second != null) {
            val up2 = waitForUpOrCancellation()
            if (up2 != null) {
                onTogglePlay()
                val w = size.width.toFloat()
                val x = up2.position.x
                if (x < w / 3f) {
                    onSeek(-FEED_SEEK_STEP_S)
                    onSeekHint("-${FEED_SEEK_STEP_S}s")
                } else if (x > w * 2f / 3f) {
                    onSeek(FEED_SEEK_STEP_S)
                    onSeekHint("+${FEED_SEEK_STEP_S}s")
                }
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
