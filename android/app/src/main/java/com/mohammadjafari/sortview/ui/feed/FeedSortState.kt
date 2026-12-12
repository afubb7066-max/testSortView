package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.typeAllowed
import com.mohammadjafari.sortview.data.session.FolderSession
import com.mohammadjafari.sortview.scan.FileMeta
import com.mohammadjafari.sortview.ui.SortViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class FeedSortUiState(
    val mode: FeedSortMode,
    val isLoading: Boolean,
)

/**
 * Applies immediate feed visibility changes to the last sorted snapshot. Sorting is intentionally
 * asynchronous, so relying on its next publication leaves just-sent or transferred files visible
 * until that work finishes.
 */
internal fun visibleFeedFiles(
    orderedFiles: List<SortFile>,
    sourcePaths: Set<String>,
    hiddenPaths: Set<String>,
    pendingTransferPaths: Set<String>,
): List<SortFile> = orderedFiles.filter { file ->
        file.path in sourcePaths &&
            file.path !in hiddenPaths &&
            file.path !in pendingTransferPaths
    }
}

/** Keeps optimistic hides through scans, then drops stale, failed, or completed paths. */
internal fun retainFeedHiddenPaths(
    hiddenPaths: Set<String>,
    sourcePaths: Set<String>,
    pendingTransferPaths: Set<String>,
    errorPaths: Set<String>,
    scanning: Boolean,
): Set<String> {
    val relevant = if (scanning) {
        hiddenPaths
    } else {
        hiddenPaths.filterTo(HashSet()) { it in sourcePaths || it in pendingTransferPaths }
    }
    return relevant - errorPaths
}

@Composable
internal fun rememberFeedSourceFiles(
    files: List<SortFile>,
    hidden: Set<String>,
    typeFilter: List<String>,
    showReviewed: Boolean,
    reviewedPaths: Set<String>,
    checkedReviewedPaths: Set<String>,
): List<SortFile> {
    val source by remember(files, hidden, typeFilter, showReviewed, reviewedPaths, checkedReviewedPaths) {
        derivedStateOf {
            files.filter { file ->
                file.path !in hidden && typeAllowed(file.group, typeFilter) &&
                    (showReviewed || file.path !in reviewedPaths || file.path !in checkedReviewedPaths)
            }
        }
    }
    return source
}

/** Loads only the filesystem inputs required by the selected mode, then publishes one sorted snapshot. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun rememberFeedSortState(
    vm: SortViewModel,
    sourceFiles: List<SortFile>,
    visibleFiles: List<SortFile>,
    session: FolderSession?,
    pagerState: PagerState,
    refreshGeneration: Int = 0,
    onSortedFiles: (List<SortFile>) -> Unit,
): FeedSortUiState {
    val mode = FeedSortMode.fromStorageKey(session?.sortMode)
    val seed = session?.randomSeed ?: 0L
    val sessionKey = session?.let { it.volumeId to it.folderPath }
    var appliedSessionKey by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingAnchorPath by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    val latestVisibleFiles by rememberUpdatedState(visibleFiles)
    val publishFiles by rememberUpdatedState(onSortedFiles)

    LaunchedEffect(sourceFiles, sessionKey, mode, seed, refreshGeneration) {
        val anchorPath = if (appliedSessionKey == sessionKey) {
            latestVisibleFiles.getOrNull(pagerState.currentPage)?.path
        } else {
            session?.lastViewedPath
        }
        isLoading = sourceFiles.isNotEmpty()
        try {
            val sorted = sortFilesForMode(vm, sourceFiles, mode, seed)
            pendingAnchorPath = anchorPath?.takeIf { path -> sorted.any { it.path == path } }
            publishFiles(sorted)
            appliedSessionKey = sessionKey
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(visibleFiles, pendingAnchorPath) {
        val path = pendingAnchorPath ?: return@LaunchedEffect
        val index = visibleFiles.indexOfFirst { it.path == path }
        if (index < 0) {
            pendingAnchorPath = null
            return@LaunchedEffect
        }
        if (index < pagerState.pageCount) {
            pagerState.scrollToPage(index)
            pendingAnchorPath = null
        }
    }

    return FeedSortUiState(mode = mode, isLoading = isLoading)
}

/** Resolves only the filesystem inputs needed by [mode], then sorts off the UI dispatcher. */
internal suspend fun sortFilesForMode(
    vm: SortViewModel,
    files: List<SortFile>,
    mode: FeedSortMode,
    seed: Long,
): List<SortFile> {
    val metadata: Map<String, FileMeta> = if (mode.needsMetadata) {
        try {
            vm.fileMetadataForSort(files)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyMap()
        }
    } else {
        emptyMap()
    }
    val canonicalPaths = if (mode == FeedSortMode.RANDOM) {
        try {
            vm.canonicalPathsForSort(files)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyMap()
        }
    } else {
        emptyMap()
    }
    return withContext(Dispatchers.Default) {
        FeedSortEngine.sort(
            files = files,
            mode = mode,
            fileMetadata = metadata,
            randomSeed = seed,
            canonicalPaths = canonicalPaths,
        )
    }
}
