package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.formatMediaDurationMs
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.ui.CategoryAvatar
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Small circle button for the feed right rail (icon over label, optional
 * numeric badge for pending feed-undo depth).
 */
@Composable
internal fun RailButton(
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    label: String,
    badge: Int? = null,
    showLabel: Boolean = true,
    compact: Boolean = false,
    enabled: Boolean = true,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(if (showLabel) 64.dp else 48.dp)
            .alpha(if (enabled) 1f else 0.45f),
    ) {
        Box(
            modifier = Modifier.size(48.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 36.dp else 48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = if (compact) 0.22f else 0.35f))
                    .border(1.dp, Color.White.copy(alpha = if (compact) 0.18f else 0.25f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                icon()
                if (badge != null && badge > 0) {
                    Text(
                        text = badge.toString(),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Horizontal avatar quick-dock along the bottom of the feed: tap sends,
 * long-press opens the category action dialog.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun QuickDock(
    cats: List<Category>,
    avatars: Map<String, String>,
    onSend: (Category) -> Unit,
    onLongPress: (Category) -> Unit = {},
) {
    if (cats.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        cats.forEach { cat ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(76.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable(
                        onClick = { onSend(cat) },
                        onLongClick = { onLongPress(cat) },
                    )
                    .padding(vertical = 5.dp),
            ) {
                CategoryAvatar(
                    categoryPath = cat.path,
                    name = cat.name,
                    avatarPath = avatars[cat.path],
                    size = 56.dp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = cat.name,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Thin seek slider with `m:ss` markers for the current media page. Polls the
 * shared player every 200 ms; user drag wins until release.
 */
@Composable
internal fun FeedSeekbar(player: Player?, visible: Boolean) {
    val activePlayer = player ?: return
    if (!visible) return
    var posMs by remember { mutableFloatStateOf(0f) }
    var durMs by remember { mutableFloatStateOf(0f) }
    var draggingMs by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(activePlayer) {
        while (isActive) {
            if (draggingMs == null) {
                posMs = if (activePlayer.duration > 0) activePlayer.currentPosition.toFloat() else 0f
            }
            durMs = if (activePlayer.duration > 0) activePlayer.duration.toFloat() else 0f
            delay(200)
        }
    }
    if (durMs <= 0f) return
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Slider(
            value = (draggingMs ?: posMs).coerceIn(0f, durMs),
            onValueChange = { draggingMs = it },
            onValueChangeFinished = {
                draggingMs?.let { activePlayer.seekTo(it.toLong()) }
                draggingMs = null
            },
            valueRange = 0f..durMs,
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = formatMediaDurationMs((draggingMs ?: posMs).toLong()),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = formatMediaDurationMs(durMs.toLong()),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

/**
 * One swipe-target picker row for the feed settings dialog ("Off" + every
 * category matched via canonical [Paths.samePath]).
 */
@Composable
internal fun SwipeTargetRow(
    label: String,
    current: String?,
    categories: List<Category>,
    onSelect: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val currentName = current?.let { c ->
        categories.firstOrNull { Paths.samePath(File(it.path), File(c)) }?.name
    }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Box {
            TextButton(onClick = { open = true }) {
                Text(currentName ?: stringResource(R.string.feed_swipe_off))
            }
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
                            Text(
                                text = cat.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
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
}
