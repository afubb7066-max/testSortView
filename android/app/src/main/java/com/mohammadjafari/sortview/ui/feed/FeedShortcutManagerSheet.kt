package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences

internal data class FeedShortcutOption(
    val id: String,
    val titleRes: Int,
    val hintRes: Int,
)

internal val FEED_SHORTCUT_OPTIONS = listOf(
    FeedShortcutOption(FeedShortcutPreferences.FIRST_FILE, R.string.feed_go_first_file, R.string.feed_shortcut_first_hint),
    FeedShortcutOption(FeedShortcutPreferences.LAST_FILE, R.string.feed_go_last_file, R.string.feed_shortcut_last_hint),
    FeedShortcutOption(FeedShortcutPreferences.SEND_TO_CATEGORY, R.string.feed_send_title, R.string.feed_shortcut_send_hint),
    FeedShortcutOption(FeedShortcutPreferences.RANGE_FROM_START, R.string.feed_range_from_start, R.string.feed_range_from_start_hint),
    FeedShortcutOption(
        FeedShortcutPreferences.RANGE_THROUGH_END,
        R.string.feed_range_through_end,
        R.string.feed_range_through_end_hint,
    ),
    FeedShortcutOption(FeedShortcutPreferences.RANGE_ANCHOR, R.string.feed_range_anchor_action, R.string.feed_range_anchor_hint),
    FeedShortcutOption(FeedShortcutPreferences.TOGGLE_SOUND, R.string.feed_shortcuts_sound_title, R.string.feed_shortcut_sound_hint),
    FeedShortcutOption(FeedShortcutPreferences.TOGGLE_REVIEWED, R.string.feed_reviewed_title, R.string.feed_shortcut_reviewed_hint),
    FeedShortcutOption(FeedShortcutPreferences.OPEN_WITH, R.string.feed_open_with, R.string.feed_shortcut_open_with_hint),
)

internal const val FEED_SHORTCUTS_SCROLL_TEST_TAG = "feed-shortcuts-scroll"
internal fun feedShortcutPinTestTag(id: String): String = "feed-shortcut-pin-$id"

/** Ordered shortcut picker; destination categories and the bottom Undo control are configured separately. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedShortcutManagerSheet(
    pinnedActions: List<String>,
    onPinnedActionsChange: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val pins = remember(pinnedActions) { FeedShortcutPreferences.normalize(pinnedActions) }
    var showInfo by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .testTag(FEED_SHORTCUTS_SCROLL_TEST_TAG)
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.feed_shortcuts_title), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = { showInfo = true }) {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = stringResource(R.string.feed_shortcuts_info_button),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                stringResource(R.string.feed_shortcuts_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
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
                pins.forEach { id ->
                    val option = FEED_SHORTCUT_OPTIONS.firstOrNull { it.id == id } ?: return@forEach
                    key(id) {
                        ShortcutActionRow(
                            option = option,
                            pinnedActions = pins,
                            onPinnedActionsChange = onPinnedActionsChange,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
            Text(stringResource(R.string.feed_shortcuts_available_title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            FEED_SHORTCUT_OPTIONS.filterNot { it.id in pins }.forEach { option ->
                ShortcutActionRow(
                    option = option,
                    pinnedActions = pins,
                    onPinnedActionsChange = onPinnedActionsChange,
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

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(stringResource(R.string.feed_shortcuts_info_title)) },
            text = { Text(stringResource(R.string.feed_shortcuts_info)) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) {
                    Text(stringResource(R.string.feed_shortcuts_done))
                }
            },
        )
    }
}
