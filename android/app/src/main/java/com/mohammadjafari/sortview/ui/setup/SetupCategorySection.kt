package com.mohammadjafari.sortview.ui.setup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.formatCategoryChipLabel
import com.mohammadjafari.sortview.core.model.resolveSwipeTargetCategory
import com.mohammadjafari.sortview.ui.CategoryAvatar

/** Section heading row shared across [HomeSetupScreen] groups. */
@Composable
internal fun SectionHeader(title: String, trailing: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/** Category management row: circular avatar, digit-badged name, path, overflow menu. */
@Composable
internal fun SetupCategoryRow(
    idx: Int,
    cat: Category,
    avatarPath: String?,
    invalidDestination: Boolean = false,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSetAvatar: () -> Unit,
    onClearAvatar: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.clickable(onClick = onSetAvatar)) {
                CategoryAvatar(
                    categoryPath = cat.path,
                    name = cat.name,
                    avatarPath = avatarPath,
                    size = 36.dp,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formatCategoryChipLabel(idx, cat.name),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = cat.path,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (invalidDestination) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (invalidDestination) {
                    Text(
                        text = stringResource(R.string.err_invalid_category_destination),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box {
                IconButton(onClick = { open = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.tools_menu))
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_edit)) },
                        onClick = { open = false; onEdit() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_remove)) },
                        onClick = { open = false; onRemove() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_move_up)) },
                        onClick = { open = false; onMoveUp() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_move_down)) },
                        onClick = { open = false; onMoveDown() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.feed_action_set_avatar)) },
                        onClick = { open = false; onSetAvatar() },
                    )
                    if (avatarPath != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.feed_action_remove_avatar)) },
                            onClick = { open = false; onClearAvatar() },
                        )
                    }
                }
            }
        }
    }
}

/** Tappable swipe-left / swipe-right target card showing bound category avatar + dropdown. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeTargetCard(
    label: String,
    arrow: String,
    current: String?,
    categories: List<Category>,
    avatars: Map<String, String>,
    onSelect: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val cur = resolveSwipeTargetCategory(current, categories)
    Card(
        onClick = { open = true },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = arrow, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(12.dp))
            if (cur != null) {
                CategoryAvatar(
                    categoryPath = cur.path,
                    name = cur.name,
                    avatarPath = avatars[cur.path],
                    size = 40.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = cur.name,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.feed_swipe_off),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
        }
    }
    Box {
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.feed_swipe_off)) },
                onClick = {
                    open = false
                    onSelect(null)
                },
            )
            categories.forEach { cat ->
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CategoryAvatar(
                                categoryPath = cat.path,
                                name = cat.name,
                                avatarPath = avatars[cat.path],
                                size = 28.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = cat.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    onClick = {
                        open = false
                        onSelect(cat.path)
                    },
                )
            }
        }
    }
}

/** In-app language selector row (system / Persian / English). */
@Composable
internal fun LanguageRow(current: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = when (current) {
        "fa" -> stringResource(R.string.lang_fa)
        "en" -> stringResource(R.string.lang_en)
        else -> stringResource(R.string.lang_system)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.setup_language),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
        )
        Box {
            TextButton(onClick = { open = true }) { Text(label) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lang_system)) },
                    onClick = { open = false; onSelect("") },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lang_fa)) },
                    onClick = { open = false; onSelect("fa") },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lang_en)) },
                    onClick = { open = false; onSelect("en") },
                )
            }
        }
    }
}
