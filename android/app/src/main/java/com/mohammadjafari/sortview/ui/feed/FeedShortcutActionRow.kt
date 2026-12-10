package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences

@Composable
internal fun ShortcutActionRow(
    option: FeedShortcutOption,
    pinnedActions: List<String>,
    onPinnedActionsChange: (List<String>) -> Unit,
) {
    val pinnedIndex = pinnedActions.indexOf(option.id).takeIf { it >= 0 }
    val pinned = pinnedIndex != null
    val pinCount = pinnedActions.size
    val outline = if (pinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    val dragTint = MaterialTheme.colorScheme.onSurfaceVariant
    val currentPins = rememberUpdatedState(pinnedActions)
    val updatePins = rememberUpdatedState(onPinnedActionsChange)
    val reorderDescription = stringResource(
        R.string.feed_shortcuts_reorder,
        stringResource(option.titleRes),
    )
    val moveUpDescription = stringResource(R.string.feed_shortcuts_move_up)
    val moveDownDescription = stringResource(R.string.feed_shortcuts_move_down)
    var rowHeightPx by remember(option.id) { mutableIntStateOf(72) }

    Surface(
        modifier = Modifier.fillMaxWidth().onSizeChanged { rowHeightPx = it.height },
        shape = RoundedCornerShape(16.dp),
        color = if (pinned) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(if (pinned) 1.dp else 0.5.dp, outline),
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (pinnedIndex != null) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                    Text(
                        text = (pinnedIndex + 1).toString(),
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    )
                }
            } else {
                FeedShortcutOptionIcon(option.id, MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(option.titleRes),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(option.hintRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (pinnedIndex != null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .pointerInput(option.id, rowHeightPx) {
                            var orderDuringDrag = currentPins.value
                            var draggedDistance = 0f
                            detectDragGestures(
                                onDragStart = {
                                    orderDuringDrag = currentPins.value
                                    draggedDistance = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    draggedDistance += dragAmount.y
                                    val threshold = (rowHeightPx / 2f).coerceAtLeast(1f)
                                    while (kotlin.math.abs(draggedDistance) >= threshold) {
                                        val step = if (draggedDistance > 0f) 1 else -1
                                        val from = orderDuringDrag.indexOf(option.id)
                                        if (from < 0) break
                                        val to = (from + step).coerceIn(orderDuringDrag.indices)
                                        if (to == from) {
                                            draggedDistance = 0f
                                            break
                                        }
                                        orderDuringDrag = FeedShortcutPreferences.move(orderDuringDrag, from, to)
                                        updatePins.value(orderDuringDrag)
                                        draggedDistance -= step * threshold
                                    }
                                },
                            )
                        }
                        .semantics(mergeDescendants = true) {
                            contentDescription = reorderDescription
                            customActions = buildList {
                                if (pinnedIndex > 0) {
                                    add(CustomAccessibilityAction(moveUpDescription) {
                                        onPinnedActionsChange(
                                            FeedShortcutPreferences.move(pinnedActions, pinnedIndex, pinnedIndex - 1),
                                        )
                                        true
                                    })
                                }
                                if (pinnedIndex < pinCount - 1) {
                                    add(CustomAccessibilityAction(moveDownDescription) {
                                        onPinnedActionsChange(
                                            FeedShortcutPreferences.move(pinnedActions, pinnedIndex, pinnedIndex + 1),
                                        )
                                        true
                                    })
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = remember(dragTint) { dragHandlePainter(dragTint) },
                        contentDescription = null,
                    )
                }
            }
            IconButton(
                onClick = {
                    if (pinned) onPinnedActionsChange(pinnedActions.filterNot { it == option.id })
                    else if (pinCount < FeedShortcutPreferences.MAX_PINNED) {
                        onPinnedActionsChange(FeedShortcutPreferences.normalize(pinnedActions + option.id))
                    }
                },
                enabled = pinned || pinCount < FeedShortcutPreferences.MAX_PINNED,
                modifier = Modifier.testTag(feedShortcutPinTestTag(option.id)),
            ) {
                Icon(
                    imageVector = if (pinned) Icons.Filled.Close else Icons.Filled.Add,
                    contentDescription = stringResource(
                        if (pinned) R.string.feed_shortcuts_unpin else R.string.feed_shortcuts_pin,
                    ),
                    tint = if (pinned) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun FeedShortcutOptionIcon(id: String, tint: Color) {
    when (id) {
        FeedShortcutPreferences.FIRST_FILE -> Icon(
            painter = remember(tint) { jumpToFirstPainter(tint) },
            contentDescription = null,
        )
        FeedShortcutPreferences.LAST_FILE -> Icon(
            painter = remember(tint) { jumpToLastPainter(tint) },
            contentDescription = null,
        )
        FeedShortcutPreferences.SEND_TO_CATEGORY -> Icon(Icons.Filled.Send, contentDescription = null, tint = tint)
        FeedShortcutPreferences.RANGE_FROM_START -> Icon(
            painter = remember(tint) { jumpToFirstPainter(tint) },
            contentDescription = null,
        )
        FeedShortcutPreferences.RANGE_THROUGH_END -> Icon(
            painter = remember(tint) { jumpToLastPainter(tint) },
            contentDescription = null,
        )
        FeedShortcutPreferences.RANGE_ANCHOR -> Icon(
            painter = remember(tint) { rangeAnchorPainter(tint) },
            contentDescription = null,
        )
        FeedShortcutPreferences.TOGGLE_SOUND -> Icon(
            painter = remember(tint) { mutePainter(muted = false, color = tint) },
            contentDescription = null,
        )
        FeedShortcutPreferences.TOGGLE_REVIEWED -> Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = tint)
        FeedShortcutPreferences.OPEN_WITH -> Icon(
            painter = remember(tint) { openWithPainter(tint) },
            contentDescription = null,
        )
        else -> Unit
    }
}
