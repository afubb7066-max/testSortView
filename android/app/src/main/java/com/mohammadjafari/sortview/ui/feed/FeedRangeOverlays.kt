package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.mohammadjafari.sortview.core.model.Category

/** Hosts the live anchor banner and the range/destination/confirmation sheet. */
@Composable
internal fun BoxScope.FeedRangeOverlays(
    state: FeedRangeUiState,
    feedPaths: List<String>,
    currentPage: Int,
    categories: List<Category>,
    avatarPaths: Map<String, String>,
    onConfirmSend: (paths: List<String>, category: Category) -> Unit,
) {
    val anchor = state.anchor
    LaunchedEffect(anchor, feedPaths) {
        if (anchor != null && anchor.pathSnapshot != feedPaths) {
            state.anchor = null
            state.feedChangedNotice = true
        }
    }

    FeedRangeBanner(
        anchor = anchor,
        feedPaths = feedPaths,
        currentIndex = currentPage,
        showFeedChangedNotice = state.feedChangedNotice,
        onCompleteHere = {
            val activeAnchor = state.anchor
            if (activeAnchor != null) {
                when (val result = FeedRangeSelector.selectTo(activeAnchor, feedPaths, currentPage)) {
                    is FeedRangeSelectionResult.Selected -> {
                        state.anchor = null
                        state.initialPaths = result.paths
                        state.feedChangedNotice = false
                        state.showSheet = true
                    }
                    is FeedRangeSelectionResult.Cancelled -> {
                        state.anchor = null
                        state.feedChangedNotice = true
                    }
                }
            }
        },
        onCancel = {
            state.anchor = null
            state.feedChangedNotice = false
        },
        onDismissNotice = { state.feedChangedNotice = false },
    )

    if (state.showSheet) {
        FeedRangeSheet(
            feedPaths = feedPaths,
            currentPage = currentPage,
            categories = categories,
            avatarPaths = avatarPaths,
            initialPaths = state.initialPaths,
            onAnchorCreated = {
                state.anchor = it
                state.feedChangedNotice = false
            },
            onConfirmSend = onConfirmSend,
            onDismiss = {
                state.showSheet = false
                state.initialPaths = null
            },
        )
    }
}
