package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.SortFile

/** Stable IDs stored in android_prefs.json. An empty selection adds no UI to the feed. */
internal enum class FeedQuickShortcut(val id: String, val labelRes: Int) {
    OPEN_WITH("open_with", R.string.feed_shortcut_open_with),
    FIND_CORRUPT("find_corrupt", R.string.feed_shortcut_corrupt),
    SELECT_RANGE("select_range", R.string.feed_shortcut_range),
    TOGGLE_REVIEWED("toggle_reviewed", R.string.feed_shortcut_reviewed),
    SHOW_REVIEWED("show_reviewed", R.string.feed_shortcut_show_reviewed),
    SOUND("sound", R.string.feed_shortcut_sound),
    AUTOPLAY("autoplay", R.string.feed_shortcut_autoplay),
    LOOP("loop", R.string.feed_shortcut_loop),
    QUICK_DOCK("quick_dock", R.string.feed_shortcut_quick_dock),
    SETTINGS("settings", R.string.feed_shortcut_settings),
}

internal fun resolveFeedQuickShortcuts(ids: List<String>): List<FeedQuickShortcut> =
    FeedQuickShortcut.values().filter { it.id in ids }

internal const val FEED_SHORTCUT_BAR_TEST_TAG = "feed-quick-shortcut-bar"
internal const val FEED_SHORTCUT_CHIP_TEST_TAG_PREFIX = "feed-shortcut-choice-"
internal const val FEED_SHORTCUT_BUTTON_TEST_TAG_PREFIX = "feed-shortcut-action-"

/** Selection section inside Feed settings. Users may pick any combination of the ten actions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FeedShortcutsSettings(
    selectedIds: List<String>,
    onToggle: (String) -> Unit,
) {
    Text(stringResource(R.string.feed_shortcuts_title), style = MaterialTheme.typography.labelLarge)
    Text(
        stringResource(R.string.feed_shortcuts_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FeedQuickShortcut.values().forEach { shortcut ->
            FilterChip(
                selected = shortcut.id in selectedIds,
                onClick = { onToggle(shortcut.id) },
                label = { Text(stringResource(shortcut.labelRes), maxLines = 1) },
                modifier = Modifier.testTag(FEED_SHORTCUT_CHIP_TEST_TAG_PREFIX + shortcut.id),
            )
        }
    }
}

/**
 * Optional, horizontally scrollable action row immediately below the feed header.
 * It is omitted entirely when the user has not selected any shortcuts.
 */
@Composable
internal fun BoxScope.FeedQuickShortcutBar(
    selectedIds: List<String>,
    currentFile: SortFile?,
    currentReviewed: Boolean,
    reviewedReady: Boolean,
    showReviewed: Boolean,
    soundOn: Boolean,
    autoplay: Boolean,
    loop: Boolean,
    quickDockShown: Boolean,
    onOpenWith: (SortFile) -> Unit,
    onFindCorrupt: () -> Unit,
    onSelectRange: () -> Unit,
    onToggleReviewed: (SortFile) -> Unit,
    onToggleShowReviewed: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onToggleLoop: () -> Unit,
    onToggleQuickDock: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val visible = resolveFeedQuickShortcuts(selectedIds).filter { shortcut ->
        when (shortcut) {
            FeedQuickShortcut.OPEN_WITH -> currentFile != null
            FeedQuickShortcut.TOGGLE_REVIEWED -> currentFile != null && reviewedReady
            else -> true
        }
    }
    if (visible.isEmpty()) return

    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .padding(start = 8.dp, end = 72.dp, top = 56.dp)
            .horizontalScroll(rememberScrollState())
            .testTag(FEED_SHORTCUT_BAR_TEST_TAG),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        visible.forEach { shortcut ->
            val label = when (shortcut) {
                FeedQuickShortcut.OPEN_WITH -> R.string.feed_open_with
                FeedQuickShortcut.FIND_CORRUPT -> R.string.feed_tools_corrupt
                FeedQuickShortcut.SELECT_RANGE -> R.string.feed_tools_range
                FeedQuickShortcut.TOGGLE_REVIEWED ->
                    if (currentReviewed) R.string.feed_reviewed_unmark else R.string.feed_reviewed_mark
                FeedQuickShortcut.SHOW_REVIEWED ->
                    if (showReviewed) R.string.feed_hide_reviewed else R.string.feed_show_reviewed
                FeedQuickShortcut.SOUND -> if (soundOn) R.string.feed_mute else R.string.feed_unmute
                FeedQuickShortcut.AUTOPLAY ->
                    if (autoplay) R.string.feed_autoplay_off else R.string.feed_autoplay_on
                FeedQuickShortcut.LOOP ->
                    if (loop) R.string.feed_loop_off else R.string.feed_loop_on
                FeedQuickShortcut.QUICK_DOCK ->
                    if (quickDockShown) R.string.feed_dock_hide else R.string.feed_dock_show
                FeedQuickShortcut.SETTINGS -> R.string.feed_settings_title
            }
            Surface(
                onClick = {
                    when (shortcut) {
                        FeedQuickShortcut.OPEN_WITH -> currentFile?.let(onOpenWith)
                        FeedQuickShortcut.FIND_CORRUPT -> onFindCorrupt()
                        FeedQuickShortcut.SELECT_RANGE -> onSelectRange()
                        FeedQuickShortcut.TOGGLE_REVIEWED -> currentFile?.let(onToggleReviewed)
                        FeedQuickShortcut.SHOW_REVIEWED -> onToggleShowReviewed()
                        FeedQuickShortcut.SOUND -> onToggleSound()
                        FeedQuickShortcut.AUTOPLAY -> onToggleAutoplay()
                        FeedQuickShortcut.LOOP -> onToggleLoop()
                        FeedQuickShortcut.QUICK_DOCK -> onToggleQuickDock()
                        FeedQuickShortcut.SETTINGS -> onOpenSettings()
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(FEED_SHORTCUT_BUTTON_TEST_TAG_PREFIX + shortcut.id),
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.48f),
                contentColor = Color.White,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
            ) {
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
    }
}
