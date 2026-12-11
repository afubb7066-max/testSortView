package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.ui.resolveStatus
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.FeedRailPosition
import com.mohammadjafari.sortview.core.model.FeedShortcutPreferences
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.core.model.toggleFeedTypeFilter
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.Paths
import java.io.File

/** The four file-type filter groups offered in the feed settings dialog. */
private val FEED_TYPE_OPTIONS = listOf(
    "IMAGE" to R.string.feed_filter_image,
    "VIDEO" to R.string.feed_filter_video,
    "AUDIO" to R.string.feed_filter_audio,
    "OTHER" to R.string.feed_filter_other,
)

/** Long-press action menu for one category: swipe targets, dock pin, avatar. */
@Composable
internal fun FeedCategoryActionDialog(
    cat: Category,
    prefs: FeedPrefs,
    onDismiss: () -> Unit,
    onSetSwipeRight: (String) -> Unit,
    onSetSwipeLeft: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onPickAvatar: (String) -> Unit,
    onClearAvatar: (String) -> Unit,
) {
    val pinned = prefs.quickCategories.any { Paths.samePath(File(it), File(cat.path)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(cat.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                TextButton(onClick = { onDismiss(); onSetSwipeRight(cat.path) }) {
                    Text(stringResource(R.string.feed_action_swipe_right))
                }
                TextButton(onClick = { onDismiss(); onSetSwipeLeft(cat.path) }) {
                    Text(stringResource(R.string.feed_action_swipe_left))
                }
                TextButton(onClick = { onTogglePin(cat.path); onDismiss() }) {
                    Text(stringResource(if (pinned) R.string.feed_action_unpin else R.string.feed_action_pin))
                }
                TextButton(onClick = { onDismiss(); onPickAvatar(cat.path) }) {
                    Text(stringResource(R.string.feed_action_set_avatar))
                }
                if (prefs.categoryAvatars[cat.path] != null) {
                    TextButton(onClick = { onDismiss(); onClearAvatar(cat.path) }) {
                        Text(stringResource(R.string.feed_action_remove_avatar))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** Executable open confirmation dialog (desktop `EXECUTABLE_OPEN_EXTS` parity). */
@Composable
internal fun FeedConfirmExeDialog(
    path: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.feed_run_confirm_title)) },
        text = {
            Text(context.resolveStatus(statusOf(R.string.feed_run_confirm_body, "name" to File(path).name)))
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.feed_run_confirm_yes)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** One-time swipe-quick-send onboarding dialog. */
@Composable
internal fun FeedSwipeGuideDialog(
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.feed_swipe_guide_title)) },
        text = { Text(stringResource(R.string.feed_swipe_guide_body)) },
        confirmButton = {
            TextButton(onClick = onOpenSettings) {
                Text(stringResource(R.string.feed_swipe_guide_cta))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
        },
    )
}

/** Feed settings dialog: playback, action pins, filters, destination dock, and swipe targets. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun FeedSettingsDialog(
    prefs: FeedPrefs,
    categories: List<Category>,
    onDismiss: () -> Unit,
    onSetSoundOn: (Boolean) -> Unit,
    onSetAutoplay: (Boolean) -> Unit,
    onSetLoop: (Boolean) -> Unit,
    onSetShowQuickDock: (Boolean) -> Unit,
    onSetRailPosition: (String) -> Unit,
    onCustomizeShortcuts: () -> Unit,
    onSetTypeFilter: (List<String>) -> Unit,
    onSetDefaultDateSubfolderFormat: (String) -> Unit = {},
    onSetCategoryDateSubfolderFormat: (String, String?) -> Unit = { _, _ -> },
    onToggleQuickCategory: (String) -> Unit,
    onSetSwipeLeft: (String?) -> Unit,
    onSetSwipeRight: (String?) -> Unit,
    onSetAutoQuickScanEnabled: (Boolean) -> Unit = {},
) {
    val allGroups = remember { FEED_TYPE_OPTIONS.map { it.first } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.feed_settings_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.feed_sound), style = MaterialTheme.typography.labelLarge)
                SwitchRow(prefs.soundOn, onChecked = onSetSoundOn)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.feed_autoplay), style = MaterialTheme.typography.labelLarge)
                SwitchRow(prefs.autoplay, onChecked = onSetAutoplay)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.feed_loop), style = MaterialTheme.typography.labelLarge)
                SwitchRow(prefs.loop, onChecked = onSetLoop)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.feed_show_quick_dock), style = MaterialTheme.typography.labelLarge)
                SwitchRow(prefs.showQuickDock, onChecked = onSetShowQuickDock)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.feed_auto_quick_scan), style = MaterialTheme.typography.labelLarge)
                SwitchRow(prefs.autoQuickScanEnabled, onChecked = onSetAutoQuickScanEnabled)
                Text(
                    stringResource(R.string.feed_auto_quick_scan_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.feed_rail_position), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val railPosition = FeedRailPosition.normalize(prefs.feedRailPosition)
                    FilterChip(
                        selected = railPosition == FeedRailPosition.LEFT,
                        onClick = { onSetRailPosition(FeedRailPosition.LEFT) },
                        label = { Text(stringResource(R.string.feed_rail_position_left)) },
                    )
                    FilterChip(
                        selected = railPosition == FeedRailPosition.RIGHT,
                        onClick = { onSetRailPosition(FeedRailPosition.RIGHT) },
                        label = { Text(stringResource(R.string.feed_rail_position_right)) },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.feed_shortcuts_title), style = MaterialTheme.typography.labelLarge)
                    Text(
                        stringResource(
                            R.string.feed_shortcuts_count,
                            FeedShortcutPreferences.normalize(prefs.pinnedFeedActions).size,
                            FeedShortcutPreferences.MAX_PINNED,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    stringResource(R.string.feed_shortcuts_settings_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onCustomizeShortcuts, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.feed_shortcuts_customize))
                }
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.feed_type_filter), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FEED_TYPE_OPTIONS.forEach { (group, labelRes) ->
                        val selected = prefs.typeFilter.isEmpty() || group in prefs.typeFilter
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onSetTypeFilter(toggleFeedTypeFilter(prefs.typeFilter, group, allGroups))
                            },
                            label = { Text(stringResource(labelRes), maxLines = 1) },
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.feed_type_filter_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.feed_quick_dock), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = cat.path in prefs.quickCategories,
                            onClick = { onToggleQuickCategory(cat.path) },
                            label = { Text(cat.name, maxLines = 1) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                FeedDateSubfolderSettings(
                    prefs = prefs,
                    categories = categories,
                    onSetDefaultFormat = onSetDefaultDateSubfolderFormat,
                    onSetCategoryFormat = onSetCategoryDateSubfolderFormat,
                )
                Spacer(Modifier.height(12.dp))
                SwipeTargetRow(
                    label = stringResource(R.string.feed_swipe_left),
                    current = prefs.swipeLeftPath,
                    categories = categories,
                    onSelect = onSetSwipeLeft,
                )
                Spacer(Modifier.height(8.dp))
                SwipeTargetRow(
                    label = stringResource(R.string.feed_swipe_right),
                    current = prefs.swipeRightPath,
                    categories = categories,
                    onSelect = onSetSwipeRight,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
        },
    )
}

@Composable
private fun SwitchRow(checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = checked, onCheckedChange = onChecked)
        Spacer(Modifier.width(8.dp))
    }
}
