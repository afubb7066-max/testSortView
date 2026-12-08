package com.mohammadjafari.sortview.ui.picker

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.ui.resolveStatus
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.fs.PickerDirListing
import com.mohammadjafari.sortview.fs.PickerSort

/** Top bar for the storage picker: back button, title, browse actions or volume refresh. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickerTopBar(
    title: String,
    isBrowseMode: Boolean,
    sort: PickerSort,
    showHidden: Boolean,
    menuOpen: Boolean,
    onBack: () -> Unit,
    onToggleSearch: () -> Unit,
    onOpenNewFolder: () -> Unit,
    onMenuOpenChange: (Boolean) -> Unit,
    onSelectSort: (PickerSort) -> Unit,
    onToggleShowHidden: () -> Unit,
    onRefreshListing: () -> Unit,
    onRefreshVolumes: () -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                )
            }
        },
        actions = {
            if (isBrowseMode) {
                IconButton(onClick = onToggleSearch) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = stringResource(R.string.picker_search),
                    )
                }
                IconButton(onClick = onOpenNewFolder) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = stringResource(R.string.browser_new_folder),
                    )
                }
                Box {
                    IconButton(onClick = { onMenuOpenChange(true) }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { onMenuOpenChange(false) },
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.picker_sort),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            onClick = {},
                            enabled = false,
                        )
                        SortMenuItem(PickerSort.NAME, sort) {
                            onSelectSort(PickerSort.NAME)
                            onMenuOpenChange(false)
                        }
                        SortMenuItem(PickerSort.NEWEST, sort) {
                            onSelectSort(PickerSort.NEWEST)
                            onMenuOpenChange(false)
                        }
                        SortMenuItem(PickerSort.LARGEST, sort) {
                            onSelectSort(PickerSort.LARGEST)
                            onMenuOpenChange(false)
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.picker_show_hidden)) },
                            onClick = {
                                onToggleShowHidden()
                                onMenuOpenChange(false)
                            },
                            trailingIcon = {
                                Checkbox(checked = showHidden, onCheckedChange = null)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.btn_refresh)) },
                            onClick = {
                                onMenuOpenChange(false)
                                onRefreshListing()
                            },
                            trailingIcon = {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                            },
                        )
                    }
                }
            } else {
                IconButton(onClick = onRefreshVolumes) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.btn_refresh),
                    )
                }
            }
        },
    )
}

@Composable
private fun SortMenuItem(mode: PickerSort, current: PickerSort, onPick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(pickerSortLabelRes(mode))) },
        onClick = onPick,
        trailingIcon = {
            RadioButton(selected = current == mode, onClick = null)
        },
    )
}

/** Bottom bar showing filtered folder/file counts and the "Use this folder" button. */
@Composable
internal fun PickerBottomBar(
    listing: PickerDirListing?,
    canUseCurrentFolder: Boolean,
    showDestinationRootHint: Boolean,
    onUse: () -> Unit,
) {
    val context = LocalContext.current
    Surface(tonalElevation = 2.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (listing == null) {
                        ""
                    } else {
                        context.resolveStatus(
                            statusOf(
                                R.string.picker_folders_files,
                                "folders" to listing.folderCount,
                                "files" to listing.fileCount,
                            ),
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (showDestinationRootHint) {
                    Text(
                        text = stringResource(R.string.picker_destination_root_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Button(
                onClick = onUse,
                enabled = listing != null && !listing.locked && !listing.unreadable && canUseCurrentFolder,
            ) {
                Text(stringResource(R.string.browser_use_this_folder))
            }
        }
    }
}

/** Small section header label shared by both picker pages. */
@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

/** Centred one-line note for empty, locked, or unreadable directory states. */
@Composable
internal fun ListingNote(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Text pinned to LTR direction so filesystem paths never scramble in RTL UI. */
@Composable
internal fun LtrText(text: String, style: TextStyle, color: Color) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
