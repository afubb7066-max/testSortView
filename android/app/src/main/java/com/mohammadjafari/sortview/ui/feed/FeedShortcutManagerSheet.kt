package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences

internal data class FeedShortcutOption(
    val id: String,
    val titleRes: Int,
    val hintRes: Int,
)

internal val FEED_SHORTCUT_OPTIONS = listOf(
    FeedShortcutOption(
        FeedShortcutPreferences.FIRST_FILE,
        R.string.feed_go_first_file,
        R.string.feed_shortcut_first_hint,
    ),
    FeedShortcutOption(
        FeedShortcutPreferences.LAST_FILE,
        R.string.feed_go_last_file,
        R.string.feed_shortcut_last_hint,
    ),
    FeedShortcutOption(
        FeedShortcutPreferences.SEND_TO_CATEGORY,
        R.string.feed_send_title,
        R.string.feed_shortcut_send_hint,
    ),
    FeedShortcutOption(
        FeedShortcutPreferences.RANGE_FROM_START,
        R.string.feed_range_from_start,
        R.string.feed_range_from_start_hint,
    ),
    FeedShortcutOption(
        FeedShortcutPreferences.RANGE_THROUGH_END,
        R.string.feed_range_through_end,
        R.string.feed_range_through_end_hint,
    ),
    FeedShortcutOption(
        FeedShortcutPreferences.RANGE_ANCHOR,
        R.string.feed_range_anchor_action,
        R.string.feed_range_anchor_hint,
    ),
    FeedShortcutOption(
        FeedShortcutPreferences.TOGGLE_SOUND,
        R.string.feed_shortcuts_sound_title,
        R.string.feed_shortcut_sound_hint,
    ),
    FeedShortcutOption(
        FeedShortcutPreferences.TOGGLE_REVIEWED,
        R.string.feed_reviewed_title,
        R.string.feed_shortcut_reviewed_hint,
    ),
    FeedShortcutOption(
        FeedShortcutPreferences.OPEN_WITH,
        R.string.feed_open_with,
        R.string.feed_shortcut_open_with_hint,
    ),
)

internal const val FEED_SHORTCUTS_SCROLL_TEST_TAG = "feed-shortcuts-scroll"
internal fun feedShortcutPinTestTag(id: String): String = "feed-shortcut-pin-$id"

/**
 * Ordered shortcut picker shared by the rail's add button and Feed settings.
 * The destination category dock is intentionally configured in its own section.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedShortcutManagerSheet(
    pinnedActions: List<String>,
    onPinnedActionsChange: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val pins = remember(pinnedActions) { FeedShortcutPreferences.normalize(pinnedActions) }
    val optionsById = remember { FEED_SHORTCUT_OPTIONS.associateBy(FeedShortcutOption::id) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .testTag(FEED_SHORTCUTS_SCROLL_TEST_TAG)
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(stringResource(R.string.feed_shortcuts_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.feed_shortcuts_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.feed_shortcuts_navigation_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.feed_shortcuts_availability_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.feed_shortcuts_pinned_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.feed_shortcuts_count, pins.size, FeedShortcutPreferences.MAX_PINNED),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (pins.isEmpty()) {
                Text(
                    stringResource(R.string.feed_shortcuts_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                pins.forEachIndexed { index, id ->
                    val option = optionsById[id] ?: return@forEachIndexed
                    ShortcutActionRow(
                        option = option,
                        pinnedIndex = index,
                        pinCount = pins.size,
                        onPin = {
                            if (pins.size < FeedShortcutPreferences.MAX_PINNED) {
                                onPinnedActionsChange(FeedShortcutPreferences.normalize(pins + id))
                            }
                        },
                        onUnpin = { onPinnedActionsChange(pins.filterNot { it == id }) },
                        onMove = { delta ->
                            val destination = (index + delta).coerceIn(pins.indices)
                            if (destination != index) {
                                val reordered = pins.toMutableList().apply {
                                    add(destination, removeAt(index))
                                }
                                onPinnedActionsChange(reordered)
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
            Text(stringResource(R.string.feed_shortcuts_available_title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            FEED_SHORTCUT_OPTIONS.filterNot { it.id in pins }.forEach { option ->
                ShortcutActionRow(
                    option = option,
                    pinnedIndex = null,
                    pinCount = pins.size,
                    onPin = {
                        if (pins.size < FeedShortcutPreferences.MAX_PINNED) {
                            onPinnedActionsChange(FeedShortcutPreferences.normalize(pins + option.id))
                        }
                    },
                    onUnpin = {},
                    onMove = {},
                )
                Spacer(Modifier.height(8.dp))
            }
            if (pins.size >= FeedShortcutPreferences.MAX_PINNED) {
                Text(
                    stringResource(R.string.feed_shortcuts_limit_reached),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
            } else {
                Spacer(Modifier.height(12.dp))
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.feed_shortcuts_done))
            }
        }
    }
}

@Composable
private fun ShortcutActionRow(
    option: FeedShortcutOption,
    pinnedIndex: Int?,
    pinCount: Int,
    onPin: () -> Unit,
    onUnpin: () -> Unit,
    onMove: (Int) -> Unit,
) {
    val pinned = pinnedIndex != null
    val outline = if (pinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(CircleShape),
                ) {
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
            Column(modifier = Modifier.weight(1f)) {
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
                Column {
                    IconButton(
                        onClick = { onMove(-1) },
                        enabled = pinnedIndex > 0,
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowUp,
                            contentDescription = stringResource(R.string.feed_shortcuts_move_up),
                        )
                    }
                    IconButton(
                        onClick = { onMove(1) },
                        enabled = pinnedIndex < pinCount - 1,
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.feed_shortcuts_move_down),
                        )
                    }
                }
            }
            IconButton(
                onClick = if (pinned) onUnpin else onPin,
                enabled = pinned || pinCount < FeedShortcutPreferences.MAX_PINNED,
                modifier = Modifier.testTag(feedShortcutPinTestTag(option.id)),
            ) {
                Icon(
                    imageVector = when {
                        pinned -> Icons.Filled.Close
                        else -> Icons.Filled.Add
                    },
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
        FeedShortcutPreferences.RANGE_FROM_START -> Icon(Icons.Filled.KeyboardArrowLeft, contentDescription = null, tint = tint)
        FeedShortcutPreferences.RANGE_THROUGH_END -> Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null, tint = tint)
        FeedShortcutPreferences.RANGE_ANCHOR -> Text(
            text = "A→B",
            style = MaterialTheme.typography.labelSmall,
            color = tint,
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
