package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import java.io.File

/** Live range-selection status strip, placed below the Feed header while an anchor is active. */
@Composable
internal fun BoxScope.FeedRangeBanner(
    anchor: FeedRangeAnchor?,
    feedPaths: List<String>,
    currentIndex: Int,
    showFeedChangedNotice: Boolean,
    onCompleteHere: () -> Unit,
    onCancel: () -> Unit,
    onDismissNotice: () -> Unit,
) {
    when {
        anchor != null -> {
            val startName = anchor.pathSnapshot.getOrNull(anchor.anchorIndex)
                ?.let { File(it).name }
                .orEmpty()
            val endName = feedPaths.getOrNull(currentIndex)?.let { File(it).name }
            val endpointLabel = if (endName == null) {
                stringResource(R.string.feed_range_anchor_swipe)
            } else {
                stringResource(R.string.feed_range_anchor_end, endName)
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, top = 56.dp),
                color = Color.Black.copy(alpha = 0.90f),
                contentColor = Color.White,
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 8.dp,
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(
                        text = stringResource(R.string.feed_range_anchor_start, startName),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = endpointLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onCancel) {
                            Text(stringResource(R.string.action_cancel), color = Color.White)
                        }
                        TextButton(onClick = onCompleteHere, enabled = endName != null) {
                            Text(stringResource(R.string.feed_range_complete_here), color = Color.White)
                        }
                    }
                }
            }
        }
        showFeedChangedNotice -> {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, top = 56.dp),
                color = Color.Black.copy(alpha = 0.90f),
                contentColor = Color.White,
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.feed_range_feed_changed),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismissNotice) {
                        Text(stringResource(R.string.feed_range_dismiss), color = Color.White)
                    }
                }
            }
        }
    }
}
