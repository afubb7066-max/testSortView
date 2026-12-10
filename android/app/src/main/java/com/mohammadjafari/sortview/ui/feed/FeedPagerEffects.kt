package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.mohammadjafari.sortview.core.controller.FeedSessionCoordinator
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.playsAsVideo
import com.mohammadjafari.sortview.ui.SortViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pager-only side effects: video probing, folder resume, debounced saves and lifecycle flush. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeedPagerEffects(
    vm: SortViewModel,
    pagerState: PagerState,
    feedFiles: List<SortFile>,
    videoVerdicts: MutableMap<String, Boolean>,
    reviewedStoreReady: Boolean,
    scanning: Boolean,
    scanGeneration: Int,
) {
    val session by vm.feedSession.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val flushSession by rememberUpdatedState(vm::flushFeedSession)
    val recordPosition by rememberUpdatedState(vm::recordFeedPosition)
    val sessionKey = session?.let { it.volumeId to it.folderPath }
    var restoredSessionKey by remember { mutableStateOf<Pair<String, String>?>(null) }
    val settledPage = pagerState.settledPage
    val settledFile = feedFiles.getOrNull(settledPage)
    val latestPosition by rememberUpdatedState(
        session?.takeIf { restoredSessionKey == (it.volumeId to it.folderPath) }
            ?.let { current -> settledFile?.let { Triple(current, it.path, settledPage) } },
    )
    val flushCurrentPosition by rememberUpdatedState {
        latestPosition?.let { (current, path, index) -> recordPosition(current, path, index) }
        flushSession()
    }

    LaunchedEffect(settledPage, settledFile?.path) {
        val file = settledFile ?: return@LaunchedEffect
        if (file.group == MediaGroup.VIDEO &&
            file.ext.lowercase() == "ts" && videoVerdicts[file.path] == null
        ) {
            videoVerdicts[file.path] = withContext(Dispatchers.IO) {
                playsAsVideo(File(file.path), file.ext)
            }
        }
    }

    LaunchedEffect(settledPage, settledFile?.path, reviewedStoreReady, scanning, scanGeneration) {
        val file = settledFile ?: return@LaunchedEffect
        if (reviewedStoreReady && !scanning) vm.checkReviewedPage(file.path)
    }

    LaunchedEffect(sessionKey, feedFiles, scanning) {
        val current = session ?: return@LaunchedEffect
        val key = sessionKey ?: return@LaunchedEffect
        if (restoredSessionKey == key || feedFiles.isEmpty() || scanning) return@LaunchedEffect
        pagerState.scrollToPage(FeedSessionCoordinator.restoreIndex(current, feedFiles))
        restoredSessionKey = key
    }

    LaunchedEffect(sessionKey, settledPage, settledFile?.path, restoredSessionKey) {
        val current = session ?: return@LaunchedEffect
        if (restoredSessionKey != sessionKey) return@LaunchedEffect
        val path = settledFile?.path ?: return@LaunchedEffect
        recordPosition(current, path, settledPage)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) flushCurrentPosition()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            flushCurrentPosition()
        }
    }
}
