package com.mohammadjafari.sortview.ui.sort

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.CategoryMenuAction
import com.mohammadjafari.sortview.core.model.formatCategoryChipLabel
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.ui.SortFile
import java.io.File

/** Tile background tints matching desktop colors (`#fff5cc` moving, `#ffdddd` failed). */
private val MovingBg = Color(0xFFFFF5CC)
private val FailedBg = Color(0xFFFFDDDD)

/** One file tile in the sort grid: Coil image, async thumbnail, or gradient [TypeCard]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileTile(
    file: SortFile,
    selected: Boolean,
    moving: Boolean,
    failed: Boolean,
    thumbLoader: suspend (SortFile, Int) -> Bitmap?,
    thumbPx: Int,
    thumbGeneration: Int,
    tileHeight: Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val bg = when {
        moving -> MovingBg
        failed -> FailedBg
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    Box(
        modifier = Modifier
            .padding(4.dp)
            .clip(shape)
            .background(bg)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .then(
                if (selected) {
                    Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                },
            )
            .height(tileHeight),
    ) {
        if (file.group == MediaGroup.IMAGE) {
            SubcomposeAsyncImage(
                model = File(file.path),
                contentDescription = file.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                loading = { TypeCard(file, Modifier.fillMaxSize()) },
                error = { TypeCard(file, Modifier.fillMaxSize()) },
            )
        } else {
            val bmpState = produceState<Bitmap?>(null, file.path, thumbGeneration, thumbPx) {
                value = thumbLoader(file, thumbPx)
            }
            val bmp = bmpState.value
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = file.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            } else {
                TypeCard(file, Modifier.fillMaxSize())
            }
        }
        if (selected) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp),
            )
        }
    }
}

/**
 * Desktop-parity gradient fallback card for non-previewable files and loading
 * placeholders across grid, feed, and preview surfaces.
 */
@Composable
internal fun TypeCard(file: SortFile, modifier: Modifier = Modifier) {
    val group = file.group
    Box(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    0f to Color(group.topColor),
                    1f to Color(group.bottomColor),
                ),
            )
            .border(2.dp, Color.White.copy(alpha = 68f / 255f), RoundedCornerShape(10.dp)),
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color.White.copy(alpha = 18f / 255f)),
        )
        Column(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = file.ext.ifEmpty { group.cardLabel }.uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = group.cardLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = file.name,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Category chip in the bottom panel with 0..9 digit badge and context menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CategoryChip(
    idx: Int,
    cat: Category,
    menuOpen: Boolean,
    onDismissMenu: () -> Unit,
    onAction: (CategoryMenuAction) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Box {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            tonalElevation = 1.dp,
        ) {
            Text(
                text = formatCategoryChipLabel(idx, cat.name),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = onDismissMenu) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_edit)) },
                onClick = { onAction(CategoryMenuAction.EDIT) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_remove)) },
                onClick = { onAction(CategoryMenuAction.REMOVE) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_move_up)) },
                onClick = { onAction(CategoryMenuAction.MOVE_UP) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_move_down)) },
                onClick = { onAction(CategoryMenuAction.MOVE_DOWN) },
            )
        }
    }
}
