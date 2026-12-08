package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.ui.CategoryAvatar
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val FEED_RANGE_CATEGORY_TAG_PREFIX = "feed-range-category-"

/** Three range-selection actions, destination picker, and a count/size confirmation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedRangeSheet(
    feedPaths: List<String>,
    currentPage: Int,
    categories: List<Category>,
    avatarPaths: Map<String, String>,
    initialPaths: List<String>? = null,
    onAnchorCreated: (FeedRangeAnchor) -> Unit,
    onConfirmSend: (paths: List<String>, category: Category) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosenPaths by remember(initialPaths) {
        mutableStateOf(initialPaths?.distinct().orEmpty())
    }
    var categoryToConfirm by remember(initialPaths) { mutableStateOf<Category?>(null) }
    var approximateBytes by remember(chosenPaths) { mutableStateOf<Long?>(null) }

    LaunchedEffect(chosenPaths) {
        approximateBytes = if (chosenPaths.isEmpty()) null else withContext(Dispatchers.IO) {
            approximateRangeBytes(chosenPaths)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            if (chosenPaths.isEmpty()) {
                Text(stringResource(R.string.feed_range_sheet_title), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.feed_range_current_position, currentPage + 1, feedPaths.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                RangeAction(
                    title = stringResource(R.string.feed_range_from_start),
                    hint = stringResource(R.string.feed_range_from_start_hint),
                    enabled = currentPage in feedPaths.indices,
                    onClick = {
                        chosenPaths = FeedRangeSelector.fromBeginning(feedPaths, currentPage)
                    },
                )
                RangeAction(
                    title = stringResource(R.string.feed_range_through_end),
                    hint = stringResource(R.string.feed_range_through_end_hint),
                    enabled = currentPage in feedPaths.indices,
                    onClick = {
                        chosenPaths = FeedRangeSelector.throughEnd(feedPaths, currentPage)
                    },
                )
                RangeAction(
                    title = stringResource(R.string.feed_range_anchor_action),
                    hint = stringResource(R.string.feed_range_anchor_hint),
                    enabled = currentPage in feedPaths.indices,
                    onClick = {
                        FeedRangeSelector.beginAnchor(feedPaths, currentPage)?.let(onAnchorCreated)
                        onDismiss()
                    },
                )
            } else {
                Text(
                    text = stringResource(R.string.feed_range_choose_category, chosenPaths.size),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(10.dp))
                if (categories.isEmpty()) {
                    Text(
                        text = stringResource(R.string.feed_no_categories),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(categories, key = { it.path }) { category ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(FEED_RANGE_CATEGORY_TAG_PREFIX + category.path)
                                    .clickable { categoryToConfirm = category }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CategoryAvatar(
                                    categoryPath = category.path,
                                    name = category.name,
                                    avatarPath = avatarPaths[category.path],
                                    size = 42.dp,
                                )
                                Text(
                                    text = category.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                TextButton(
                    onClick = { chosenPaths = emptyList() },
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(stringResource(R.string.feed_range_back_to_actions))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    categoryToConfirm?.let { category ->
        AlertDialog(
            onDismissRequest = { categoryToConfirm = null },
            title = { Text(stringResource(R.string.feed_range_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.feed_range_confirm_count, chosenPaths.size))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CategoryAvatar(
                            categoryPath = category.path,
                            name = category.name,
                            avatarPath = avatarPaths[category.path],
                            size = 44.dp,
                        )
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        stringResource(
                            R.string.feed_range_approx_size,
                            approximateBytes?.let { Paths.fileSizeText(it) }
                                ?: stringResource(R.string.feed_range_size_checking),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (chosenPaths.size > 200) {
                        Text(
                            stringResource(R.string.feed_range_large_warning, chosenPaths.size),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        categoryToConfirm = null
                        onConfirmSend(chosenPaths, category)
                    },
                    enabled = chosenPaths.isNotEmpty(),
                ) { Text(stringResource(R.string.feed_range_confirm_send)) }
            },
            dismissButton = {
                TextButton(onClick = { categoryToConfirm = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun RangeAction(title: String, hint: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun approximateRangeBytes(paths: List<String>): Long {
    var total = 0L
    paths.forEach { path ->
        val size = runCatching { File(path).length() }.getOrDefault(0L).coerceAtLeast(0L)
        total = if (Long.MAX_VALUE - total < size) Long.MAX_VALUE else total + size
    }
    return total
}
