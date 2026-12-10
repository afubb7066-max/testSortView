package com.mohammadjafari.sortview.ui.feed

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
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
    showBanner: Boolean = true,
) {
    val anchor = state.anchor
    LaunchedEffect(anchor, feedPaths) {
        if (anchor != null && anchor.pathSnapshot != feedPaths) {
            state.anchor = null
            state.feedChangedNotice = true
        }
    }

    AnimatedVisibility(
        visible = showBanner,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(150)),
        label = "feed range banner",
    ) {
        Box(Modifier.fillMaxSize()) {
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
        }
    }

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
