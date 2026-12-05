package com.mohammadjafari.sortview.ui.picker

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.ui.resolveStatus
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.PickerCrumb
import com.mohammadjafari.sortview.fs.PickerDirListing
import com.mohammadjafari.sortview.fs.PickerEntry
import com.mohammadjafari.sortview.fs.StorageVolumes
import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File

internal const val PICKER_BROWSE_LIST_TEST_TAG = "picker-browse-list"

/** Page 2 of the storage picker: inline search, clickable breadcrumb, folders & files. */
@Composable
internal fun BrowsePage(
    padding: PaddingValues,
    onLoadThumbnail: suspend (path: String, ext: String, reqPx: Int) -> Bitmap?,
    listing: PickerDirListing?,
    crumbs: List<PickerCrumb>,
    volumeLabelOfRoot: String?,
    query: String,
    searchOpen: Boolean,
    onQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    onJump: (File) -> Unit,
    onEnter: (File) -> Unit,
    onTick: (File) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
    ) {
        val context = LocalContext.current
        if (searchOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    label = { Text(stringResource(R.string.picker_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onCloseSearch) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                    )
                }
            }
        }

        BreadcrumbRow(
            crumbs = crumbs,
            volumeLabelOfRoot = volumeLabelOfRoot,
            onJump = onJump,
        )

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                listing == null -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                }
                listing.locked -> ListingNote(text = stringResource(R.string.browser_locked))
                listing.unreadable -> ListingNote(text = stringResource(R.string.browser_unreadable))
                listing.folderCount == 0 && listing.fileCount == 0 -> {
                    ListingNote(
                        text = if (query.isBlank()) {
                            stringResource(R.string.browser_empty_dir)
                        } else {
                            context.resolveStatus(
                                statusOf(R.string.picker_no_match, "q" to query),
                            )
                        },
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag(PICKER_BROWSE_LIST_TEST_TAG),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        val showHeaders = listing.folderCount > 0 && listing.fileCount > 0
                        if (showHeaders) {
                            item(key = "hdr-folders") {
                                SectionLabel(stringResource(R.string.picker_folders_header))
                            }
                        }
                        items(
                            listing.folders,
                            key = { "d:" + it.file.absolutePath },
                        ) { entry ->
                            FolderRow(
                                entry = entry,
                                onEnter = { onEnter(entry.file) },
                                onTick = { onTick(entry.file) },
                            )
                        }
                        if (showHeaders) {
                            item(key = "hdr-files") {
                                SectionLabel(stringResource(R.string.picker_files_header))
                            }
                        }
                        items(
                            listing.files,
                            key = { "f:" + it.file.absolutePath },
                        ) { entry ->
                            FileRow(entry = entry, onLoadThumbnail = onLoadThumbnail)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreadcrumbRow(
    crumbs: List<PickerCrumb>,
    volumeLabelOfRoot: String?,
    onJump: (File) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        crumbs.forEachIndexed { i, seg ->
            if (i > 0) {
                Text(
                    text = "  ›  ",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val last = i == crumbs.lastIndex
            Text(
                text = if (i == 0 && volumeLabelOfRoot != null) volumeLabelOfRoot else seg.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (last) FontWeight.Bold else FontWeight.Normal,
                color = if (last) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.primary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onJump(seg.target) }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
    }
}

/** One folder row: glyph (or OS-lock glyph) + name + direct-select tick. */
@Composable
private fun FolderRow(
    entry: PickerEntry,
    onEnter: () -> Unit,
    onTick: () -> Unit,
) {
    val locked = StorageVolumes.isOsLockedDir(entry.file)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEnter)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = if (locked) {
                lockPainter(MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                pickerFolderPainter(MaterialTheme.colorScheme.primary)
            },
            contentDescription = null,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = entry.file.name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onTick, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.Filled.Check,
                contentDescription = stringResource(R.string.picker_select_folder),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** One file row: thumbnail or group badge + name + human-readable size. */
@Composable
private fun FileRow(
    entry: PickerEntry,
    onLoadThumbnail: suspend (path: String, ext: String, reqPx: Int) -> Bitmap?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThumbBox(
            entry = entry,
            onLoadThumbnail = onLoadThumbnail,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.file.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.sizeBytes >= 0) {
                Text(
                    text = Paths.fileSizeText(entry.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Thumbnail of one file row: Coil for images, thumbnail loader for videos. */
@Composable
private fun ThumbBox(
    entry: PickerEntry,
    onLoadThumbnail: suspend (path: String, ext: String, reqPx: Int) -> Bitmap?,
    modifier: Modifier,
) {
    val group = entry.group ?: MediaGroup.OTHER
    val dimmed = modifier.clip(RoundedCornerShape(8.dp)).alpha(0.85f)
    when (entry.group) {
        MediaGroup.IMAGE -> {
            SubcomposeAsyncImage(
                model = entry.file,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = dimmed,
                loading = { GroupBadge(group, Modifier.fillMaxSize()) },
                error = { GroupBadge(group, Modifier.fillMaxSize()) },
            )
        }
        MediaGroup.VIDEO -> {
            var bmp by remember(entry.file.absolutePath) {
                mutableStateOf<Bitmap?>(null)
            }
            LaunchedEffect(entry.file.absolutePath) {
                bmp = onLoadThumbnail(
                    entry.file.path,
                    entry.file.name.substringAfterLast('.', ""),
                    Paths.DEFAULT_THUMB,
                )
            }
            val b = bmp
            if (b != null) {
                Image(
                    bitmap = b.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = dimmed,
                )
            } else {
                GroupBadge(group, dimmed)
            }
        }
        else -> GroupBadge(group, dimmed)
    }
}

/** Desktop-parity gradient type card using `MediaGroup` colors and label. */
@Composable
private fun GroupBadge(group: MediaGroup, modifier: Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(group.topColor), Color(group.bottomColor)),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = group.cardLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
        )
    }
}
