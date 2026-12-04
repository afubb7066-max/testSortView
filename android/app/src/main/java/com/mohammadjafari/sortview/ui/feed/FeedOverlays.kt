package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.i18n.resolveStatus
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.core.model.swipeProgress
import com.mohammadjafari.sortview.core.model.swipeStickerText
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.ui.CategoryAvatar
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Loading placeholder shown while a folder scan is still populating the feed. */
@Composable
internal fun FeedLoadingState(foundCount: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Color.White)
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.feed_loading_folder),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
            )
            if (foundCount > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = context.resolveStatus(statusOf(R.string.status_found_n, "n" to foundCount)),
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onBack) {
                Text(stringResource(R.string.feed_back_to_setup))
            }
        }
    }
}

/** Calm end state when all files are sorted or the folder has no matching files. */
@Composable
internal fun FeedEmptyState(canUndo: Boolean, onUndo: () -> Unit, onBack: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.feed_all_done_title),
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(12.dp))
            if (canUndo) {
                TextButton(onClick = onUndo) {
                    Text(stringResource(R.string.btn_undo_move))
                }
            }
            TextButton(onClick = onBack) {
                Text(stringResource(R.string.feed_back_to_setup))
            }
        }
    }
}

/** Soft black top and bottom gradient scrims so white text survives bright media. */
@Composable
internal fun BoxScope.FeedScrims() {
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .height(110.dp)
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.65f),
                    1f to Color.Transparent,
                ),
            ),
    )
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(220.dp)
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.80f),
                ),
            ),
    )
}

/** Top header: close button, current folder name + index/sent counter, busy spinner, settings. */
@Composable
internal fun BoxScope.FeedTopBar(
    currentFile: SortFile?,
    currentPage: Int,
    totalFiles: Int,
    feedSentTotal: Int,
    busy: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.TopCenter)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.action_cancel),
                tint = Color.White,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = currentFile?.let { f -> File(f.path).parentFile?.name ?: "" } ?: "",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (feedSentTotal > 0) {
                    "${currentPage + 1} / $totalFiles • " +
                        context.resolveStatus(statusOf(R.string.feed_sent_counter, "n" to feedSentTotal))
                } else {
                    "${currentPage + 1} / $totalFiles"
                },
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelSmall,
            )
        }
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp).padding(end = 6.dp),
                color = Color.White,
                strokeWidth = 2.dp,
            )
        }
        IconButton(onClick = onOpenSettings) {
            Icon(
                Icons.Filled.Settings,
                contentDescription = stringResource(R.string.feed_settings_title),
                tint = Color.White,
            )
        }
    }
}

/** Destination sticker shown in the centre while dragging horizontally toward a target. */
@Composable
internal fun FeedSwipeSticker(
    cat: Category,
    avatarPath: String?,
    swipeX: Float,
    boxWidthPx: Int,
) {
    val progress = swipeProgress(swipeX, boxWidthPx)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .graphicsLayer {
                    val s = 0.85f + 0.25f * progress
                    scaleX = s
                    scaleY = s
                }
                .clip(RoundedCornerShape(14.dp))
                .background(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.55f + 0.35f * progress),
                )
                .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            CategoryAvatar(
                categoryPath = cat.path,
                name = cat.name,
                avatarPath = avatarPath,
                size = 56.dp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = swipeStickerText(if (swipeX < 0) -1 else 1, cat.name),
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
            )
        }
    }
}

/** Bottom-right action rail: send, undo, mute toggle, and open-with-system. */
@Composable
internal fun BoxScope.FeedRightRail(
    currentFile: SortFile?,
    currentIsMedia: Boolean,
    soundOn: Boolean,
    feedUndoDepth: Int,
    onOpenSend: () -> Unit,
    onUndoLast: () -> Unit,
    onToggleSound: () -> Unit,
    onOpenWith: (SortFile) -> Unit,
) {
    Column(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 6.dp, bottom = 132.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RailButton(
            onClick = onOpenSend,
            icon = {
                Icon(
                    Icons.Filled.Send,
                    contentDescription = stringResource(R.string.feed_send_title),
                    tint = Color.White,
                )
            },
            label = stringResource(R.string.feed_send_title),
        )
        if (feedUndoDepth > 0) {
            RailButton(
                onClick = onUndoLast,
                icon = {
                    Icon(
                        painter = remember { undoPainter(Color.White) },
                        contentDescription = stringResource(R.string.btn_undo_move),
                    )
                },
                label = stringResource(R.string.btn_undo_move),
                badge = feedUndoDepth.takeIf { it > 1 },
            )
        }
        if (currentIsMedia) {
            RailButton(
                onClick = onToggleSound,
                icon = {
                    Icon(
                        painter = remember(soundOn) { mutePainter(!soundOn, Color.White) },
                        contentDescription = stringResource(
                            if (soundOn) R.string.feed_mute else R.string.feed_unmute,
                        ),
                    )
                },
                label = stringResource(if (soundOn) R.string.feed_mute else R.string.feed_unmute),
            )
        }
        if (currentFile != null && currentFile.group != MediaGroup.IMAGE) {
            RailButton(
                onClick = { onOpenWith(currentFile) },
                icon = {
                    Icon(
                        painter = remember { openWithPainter(Color.White) },
                        contentDescription = stringResource(R.string.btn_open_with_system),
                    )
                },
                label = stringResource(R.string.feed_open_with),
            )
        }
    }
}

/** Subtle pill above the dock reminding the user where left/right swipe sends. */
@Composable
internal fun SwipeHintPill(
    cat: Category,
    avatars: Map<String, String>,
    leading: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black.copy(alpha = 0.40f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        if (leading) {
            Text("←", color = Color.White, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.width(4.dp))
        }
        CategoryAvatar(
            categoryPath = cat.path,
            name = cat.name,
            avatarPath = avatars[cat.path],
            size = 22.dp,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = cat.name,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!leading) {
            Spacer(Modifier.width(4.dp))
            Text("→", color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Reels-style caption: file name + type badge + IO-loaded human size. */
@Composable
internal fun FeedCaptionRow(file: SortFile?) {
    if (file == null) return
    val sizeBytes by produceState<Long?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            try {
                File(file.path).length()
            } catch (_: Exception) {
                null
            }
        }
    }
    Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 76.dp)) {
        Text(
            text = file.name,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = file.ext.uppercase().ifEmpty { file.group.cardLabel },
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.22f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
            sizeBytes?.let { len ->
                Spacer(Modifier.width(6.dp))
                Text(
                    text = Paths.fileSizeText(len),
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}
