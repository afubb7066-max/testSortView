package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R

/** Sort-mode picker. File metadata modes are resolved off the UI thread by [rememberFeedSortState]. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FeedSortSheet(
    selectedMode: FeedSortMode,
    titleResource: Int = R.string.feed_sort_title,
    onSelectMode: (FeedSortMode) -> Unit,
    onReshuffle: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(stringResource(titleResource), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.feed_sort_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FeedSortMode.values().forEach { mode ->
                    FilterChip(
                        selected = selectedMode == mode,
                        onClick = { onSelectMode(mode) },
                        label = { Text(stringResource(mode.labelResource())) },
                    )
                }
            }
            if (selectedMode == FeedSortMode.RANDOM) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onReshuffle) {
                        Text(stringResource(R.string.feed_sort_shuffle_again))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

internal fun FeedSortMode.labelResource(): Int = when (this) {
    FeedSortMode.NAME -> R.string.feed_sort_name
    FeedSortMode.TYPE -> R.string.feed_sort_type
    FeedSortMode.NEWEST -> R.string.feed_sort_newest
    FeedSortMode.OLDEST -> R.string.feed_sort_oldest
    FeedSortMode.LARGEST -> R.string.feed_sort_largest
    FeedSortMode.SMALLEST -> R.string.feed_sort_smallest
    FeedSortMode.RANDOM -> R.string.feed_sort_random
}
