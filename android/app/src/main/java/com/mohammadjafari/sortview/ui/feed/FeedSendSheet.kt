package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.QuickCategoryAddResult
import com.mohammadjafari.sortview.core.model.sortFeedCategories
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.ui.CategoryAvatar
import com.mohammadjafari.sortview.ui.QuickCategoryDestinationField

internal const val FEED_SEND_CATEGORY_GRID_TEST_TAG = "feed-send-category-grid"

/** Instagram-style send sheet: search bar, 4-column avatar grid, and inline category creation. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun FeedSendSheet(
    categories: List<Category>,
    destinationPath: String,
    onDestinationPathChange: (String) -> Unit,
    prefs: FeedPrefs,
    onDismiss: () -> Unit,
    onSend: (Category) -> Unit,
    onLongPressCategory: (Category) -> Unit,
    onQuickAddCategory: (String, String) -> QuickCategoryAddResult,
    onOpenSystemPicker: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        var query by remember { mutableStateOf("") }
        var newCatName by remember { mutableStateOf("") }
        var createResult by remember { mutableStateOf<QuickCategoryAddResult?>(null) }
        val newCatFocus = remember { FocusRequester() }
        fun createQuickCategory() {
            val result = onQuickAddCategory(newCatName, destinationPath)
            if (result == QuickCategoryAddResult.ADDED) {
                newCatName = ""
                onDestinationPathChange("")
                createResult = null
            } else {
                createResult = result
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(stringResource(R.string.feed_send_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.feed_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            if (categories.isEmpty()) {
                Text(
                    text = stringResource(R.string.feed_no_categories),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val sheetCats = remember(query, categories, prefs) {
                    sortFeedCategories(categories, query, prefs.quickCategories, prefs.categoryUsage)
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .testTag(FEED_SEND_CATEGORY_GRID_TEST_TAG),
                ) {
                    items(sheetCats.size) { i ->
                        val cat = sheetCats[i]
                        SendSheetItem(
                            cat = cat,
                            avatarPath = prefs.categoryAvatars[cat.path],
                            onClick = {
                                onSend(cat)
                                onDismiss()
                            },
                            onLongClick = { onLongPressCategory(cat) },
                        )
                    }
                    item {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (newCatName.isBlank()) newCatFocus.requestFocus() else createQuickCategory()
                                    },
                                )
                                .padding(vertical = 8.dp, horizontal = 2.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.Add,
                                    contentDescription = stringResource(R.string.feed_create_category),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.feed_create_category),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newCatName,
                    onValueChange = { newCatName = it; createResult = null },
                    label = { Text(stringResource(R.string.feed_new_category_name)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).focusRequester(newCatFocus),
                )
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { createQuickCategory() },
                    enabled = newCatName.isNotBlank(),
                ) {
                    Text(stringResource(R.string.feed_create_category))
                }
            }
            Spacer(Modifier.height(6.dp))
            QuickCategoryDestinationField(
                value = destinationPath,
                onValueChange = { onDestinationPathChange(it); createResult = null },
                onOpenSystemPicker = onOpenSystemPicker,
                isError = createResult == QuickCategoryAddResult.EMPTY_DESTINATION ||
                    createResult == QuickCategoryAddResult.INVALID_DESTINATION,
            )
            createResult?.let { result ->
                val errorRes = when (result) {
                    QuickCategoryAddResult.EMPTY_NAME -> R.string.quick_category_name_required
                    QuickCategoryAddResult.EMPTY_DESTINATION -> R.string.quick_category_destination_required
                    QuickCategoryAddResult.INVALID_DESTINATION -> R.string.err_invalid_category_destination
                    QuickCategoryAddResult.DUPLICATE -> R.string.quick_category_duplicate
                    QuickCategoryAddResult.ADDED -> null
                }
                if (errorRes != null) {
                    Text(
                        text = stringResource(errorRes),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SendSheetItem(
    cat: Category,
    avatarPath: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
    ) {
        CategoryAvatar(
            categoryPath = cat.path,
            name = cat.name,
            avatarPath = avatarPath,
            size = 64.dp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = cat.name,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
