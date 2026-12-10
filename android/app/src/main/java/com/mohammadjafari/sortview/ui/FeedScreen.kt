package com.mohammadjafari.sortview.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.resolveQuickCategories
import com.mohammadjafari.sortview.core.model.typeAllowed
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.EXECUTABLE_OPEN_EXTS
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.SystemPlayer
import com.mohammadjafari.sortview.ui.feed.FeedBottomOverlay
import com.mohammadjafari.sortview.ui.feed.beginAnchor
import com.mohammadjafari.sortview.ui.feed.FeedCenterIndicators
import com.mohammadjafari.sortview.ui.feed.FeedEmptyState
import com.mohammadjafari.sortview.ui.feed.FeedLoadingState
import com.mohammadjafari.sortview.ui.feed.FeedPagerEffects
import com.mohammadjafari.sortview.ui.feed.FeedPagerViewport
import com.mohammadjafari.sortview.ui.feed.FeedRangeBatchVisibilityEffect
import com.mohammadjafari.sortview.ui.feed.FeedRangeOverlays
import com.mohammadjafari.sortview.ui.feed.FeedRangeSelector
import com.mohammadjafari.sortview.ui.feed.FeedRailAndTools
import com.mohammadjafari.sortview.ui.feed.FeedScreenOverlays
import com.mohammadjafari.sortview.ui.feed.nextFeedPathAfterRange
import com.mohammadjafari.sortview.ui.feed.rememberFeedRangeUiState
import com.mohammadjafari.sortview.ui.feed.rememberFeedScreenOverlayState
import com.mohammadjafari.sortview.ui.feed.rememberFeedToolsUiState
import com.mohammadjafari.sortview.ui.feed.showForPaths
import com.mohammadjafari.sortview.ui.feed.FeedScrims
import com.mohammadjafari.sortview.ui.feed.FeedTopBar
import com.mohammadjafari.sortview.ui.feed.rememberFeedPlayerState
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Reels-style feed surface composed from focused `ui/feed/` modules and JVM presentation helpers. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FeedScreen(vm: SortViewModel, onBack: () -> Unit, onOpenCorrupt: () -> Unit = {}) {
    val st by vm.state.collectAsState()
    val prefs by vm.feedPrefs.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val feedTools = rememberFeedToolsUiState()
    val rangeUi = rememberFeedRangeUiState()

    var hidden by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(st.thumbGeneration) { hidden = emptySet() }
    LaunchedEffect(st.errorPaths) {
        val returned = hidden intersect st.errorPaths
        if (returned.isNotEmpty()) hidden = hidden - returned
    }
    val feedFiles by remember {
        derivedStateOf {
            st.files.filter { file -> file.path !in hidden && typeAllowed(file.group, prefs.typeFilter) &&
                (feedTools.showReviewed || file.path !in st.reviewedPaths || file.path !in st.checkedReviewedPaths) }
        }
    }
    val feedPaths = remember(feedFiles) { feedFiles.map { it.path } }
    val pagerState = rememberPagerState(pageCount = { feedFiles.size })

    val overlay = rememberFeedScreenOverlayState()
    var zoomed by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var seekHint by remember { mutableStateOf<String?>(null) }
    var swipeX by remember { mutableStateOf(0f) }
    var swiping by remember { mutableStateOf(false) }
    var boxWidthPx by remember { mutableStateOf(0) }
    var speed2x by remember { mutableStateOf(false) }
    var scrollBackTo by remember { mutableStateOf<String?>(null) }
    val openQuickCategoryPicker = rememberQuickCategorySystemPicker(vm) {
        overlay.quickCategoryDestination = it
    }
    val videoVerdicts = remember { mutableStateMapOf<String, Boolean>() }

    BackHandler { onBack() }

    fun playsAsMediaVideo(f: SortFile): Boolean = if (f.ext.lowercase() == "ts") videoVerdicts[f.path] ?: false else true

    val currentPage = pagerState.currentPage
    val currentFile = feedFiles.getOrNull(currentPage)
    val currentIsMedia = currentFile?.let {
        (it.group == MediaGroup.VIDEO && playsAsMediaVideo(it)) || it.group == MediaGroup.AUDIO
    } == true

    FeedPagerEffects(vm, pagerState, feedFiles, videoVerdicts, st.reviewedStoreReady, st.scanning, st.thumbGeneration)

    val playerState = rememberFeedPlayerState(
        files = feedFiles,
        settledPage = pagerState.settledPage,
        playsAsMediaVideo = { playsAsMediaVideo(it) },
        soundOn = prefs.soundOn,
        loop = prefs.loop,
        autoplay = prefs.autoplay,
        speed2x = speed2x,
        previewOpen = st.previewPath != null,
    )

    val leftCat = prefs.swipeLeftPath?.let { p ->
        st.categories.firstOrNull { Paths.samePath(File(it.path), File(p)) }
    }
    val rightCat = prefs.swipeRightPath?.let { p ->
        st.categories.firstOrNull { Paths.samePath(File(it.path), File(p)) }
    }
    val quickCats = remember(st.categories, prefs.quickCategories) { resolveQuickCategories(st.categories, prefs.quickCategories, SortViewModel.FEED_QUICK_MAX) }

    fun sendCurrent(categoryPath: String, categoryName: String) {
        val f = feedFiles.getOrNull(pagerState.currentPage) ?: return
        if (sending) return
        if (Paths.samePath(File(f.path).parentFile, File(categoryPath))) {
            scope.launch {
                snackbar.showSnackbar(
                    message = context.resolveStatus(statusOf(R.string.feed_already_in_category, "name" to categoryName)),
                    duration = SnackbarDuration.Short,
                )
            }
            return
        }
        sending = true
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.KEYBOARD_TAP,
        )
        playerState.releasePath(f.path)
        hidden = hidden + f.path
        if (!vm.sendPathToCategory(f.path, categoryPath)) {
            hidden = hidden - f.path
            sending = false
            scope.launch {
                snackbar.showSnackbar(
                    message = context.getString(R.string.err_invalid_category_destination),
                    duration = SnackbarDuration.Long,
                )
            }
            return
        }
        scope.launch {
            val result = snackbar.showSnackbar(
                message = context.resolveStatus(statusOf(R.string.feed_moved_to, "name" to categoryName)),
                actionLabel = context.getString(R.string.btn_undo_move),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                hidden = hidden - f.path
                vm.undoFeedSend(f.path)
            }
        }
        scope.launch { delay(350); sending = false }
    }

    fun sendRange(paths: List<String>, category: Category) {
        val uniquePaths = paths.distinct()
        if (uniquePaths.isEmpty()) return
        if (uniquePaths.any { it !in feedPaths }) {
            rangeUi.showSheet = false
            rangeUi.initialPaths = null
            rangeUi.feedChangedNotice = true
            return
        }
        val nextPath = nextFeedPathAfterRange(feedPaths, uniquePaths)
        rangeUi.showSheet = false
        rangeUi.initialPaths = null
        rangeUi.anchor = null
        rangeUi.feedChangedNotice = false
        uniquePaths.forEach(playerState::releasePath)
        hidden = hidden + uniquePaths.toSet()
        scrollBackTo = nextPath
        scope.launch {
            val report = try {
                vm.sendPathsToCategory(uniquePaths, category.path)
            } catch (cancelled: CancellationException) {
                hidden = hidden - uniquePaths.toSet()
                throw cancelled
            } catch (_: Exception) {
                hidden = hidden - uniquePaths.toSet()
                snackbar.showSnackbar(context.getString(R.string.err_invalid_category_destination))
                return@launch
            }
            if (report.isComplete) {
                hidden = hidden - report.files.map { it.path }.toSet()
            } else {
                rangeUi.pendingBatchIds = rangeUi.pendingBatchIds + report.batchId
            }
        }
    }

    fun openWithSystem(path: String, ext: String) {
        val error = SystemPlayer.openWithSystemApp(context, path, ext)
        if (error == null) {
            vm.notifyOpenedWithSystemPlayer()
        } else {
            val message = error.toLocalizedMessage(context)
            vm.notifyCannotOpen(message)
            scope.launch {
                snackbar.showSnackbar(
                    message = context.resolveStatus(statusOf(R.string.err_cannot_open, "e" to message)),
                    duration = SnackbarDuration.Long,
                )
            }
        }
    }

    fun requestOpenWith(file: SortFile) {
        if (file.ext.lowercase() in EXECUTABLE_OPEN_EXTS) overlay.confirmExecutablePath = file.path
        else openWithSystem(file.path, file.ext)
    }

    FeedRangeBatchVisibilityEffect(vm, rangeUi.pendingBatchIds) { report ->
        rangeUi.pendingBatchIds = rangeUi.pendingBatchIds - report.batchId
        hidden = hidden - report.files.map { it.path }.toSet()
    }

    LaunchedEffect(seekHint) { if (seekHint != null) { delay(500); seekHint = null } }
    InvalidDestinationSnackbarEffect(st.status, snackbar, includeCategoryValidation = true)
    LaunchedEffect(scrollBackTo, feedFiles.size, st.thumbGeneration) {
        val p = scrollBackTo ?: return@LaunchedEffect
        val idx = feedFiles.indexOfFirst { it.path == p }
        if (idx >= 0) {
            pagerState.animateScrollToPage(idx)
            scrollBackTo = null
        }
    }
    LaunchedEffect(feedFiles.size, st.categories.size) {
        if (!prefs.swipeGuideSeen && prefs.swipeLeftPath == null && prefs.swipeRightPath == null &&
            feedFiles.isNotEmpty() && st.categories.isNotEmpty()
        ) {
            overlay.showSwipeGuide = true
        }
    }
    LaunchedEffect(feedFiles.size, scrollBackTo) {
        val targetExists = scrollBackTo?.let { target -> feedFiles.any { it.path == target } } == true
        if (!targetExists && feedFiles.isNotEmpty() && pagerState.currentPage > feedFiles.size - 1) {
            pagerState.scrollToPage(feedFiles.size - 1)
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .safeDrawingPadding()
                .onSizeChanged { boxWidthPx = it.width },
        ) {
            when {
                feedFiles.isEmpty() && st.scanning -> FeedLoadingState(st.foundCount, onBack)
                feedFiles.isEmpty() -> FeedEmptyState(st.canUndo, { vm.undoLastMove() }, onBack)
                else -> {
                    FeedPagerViewport(
                        pagerState = pagerState,
                        feedFiles = feedFiles,
                        playerState = playerState,
                        vm = vm,
                        thumbGeneration = st.thumbGeneration,
                        currentIsMedia = currentIsMedia,
                        zoomed = zoomed,
                        swiping = swiping,
                        swipeX = swipeX,
                        boxWidthPx = boxWidthPx,
                        leftCat = leftCat,
                        rightCat = rightCat,
                        playsAsMediaVideo = { playsAsMediaVideo(it) },
                        onZoomChange = { zoomed = it },
                        onSeekHint = { seekHint = it },
                        onSpeed2xChange = { speed2x = it },
                        getSwipeX = { swipeX },
                        onSwipeXChange = { swipeX = it },
                        onSwipingChange = { swiping = it },
                        onCommitSend = { cat -> sendCurrent(cat.path, cat.name) },
                    )
                    FeedScrims()
                }
            }

            FeedTopBar(
                currentFile = currentFile,
                currentPage = pagerState.currentPage,
                totalFiles = feedFiles.size,
                feedSentTotal = st.feedSentTotal,
                busy = st.busy,
                onBack = onBack,
                onGoToFirst = { if (feedFiles.isNotEmpty()) scope.launch { pagerState.scrollToPage(0) } },
                onGoToLast = { if (feedFiles.isNotEmpty()) scope.launch { pagerState.scrollToPage(feedFiles.lastIndex) } },
                onOpenSettings = { overlay.showSettings = true },
                onOpenTools = { feedTools.showToolsSheet = true },
                pinnedActions = prefs.pinnedFeedActions,
            )
            FeedCenterIndicators(
                pausedNow = playerState.pausedNow,
                currentIsMedia = currentIsMedia,
                playerFailed = playerState.playerFailed,
                hasFiles = feedFiles.isNotEmpty(),
                seekHint = seekHint,
                speed2x = speed2x,
                swiping = swiping,
                swipeX = swipeX,
                boxWidthPx = boxWidthPx,
                leftCat = leftCat,
                rightCat = rightCat,
                categoryAvatars = prefs.categoryAvatars,
            )
            FeedRailAndTools(
                vm = vm,
                state = st,
                currentFile = currentFile,
                currentIsMedia = currentIsMedia,
                soundOn = prefs.soundOn,
                pinnedActions = prefs.pinnedFeedActions,
                toolsState = feedTools,
                snackbar = snackbar,
                onOpenSend = { overlay.quickCategoryDestination = ""; overlay.showSendSheet = true },
                onGoToFirst = { if (feedFiles.isNotEmpty()) scope.launch { pagerState.scrollToPage(0) } },
                onGoToLast = { if (feedFiles.isNotEmpty()) scope.launch { pagerState.scrollToPage(feedFiles.lastIndex) } },
                onCustomizeShortcuts = { overlay.showShortcutManager = true },
                onToggleSound = { vm.setFeedSoundOn(!prefs.soundOn) },
                onSelectRange = {
                    rangeUi.initialPaths = null
                    rangeUi.feedChangedNotice = false
                    rangeUi.showSheet = true
                },
                onRangeFromStart = { rangeUi.showForPaths(FeedRangeSelector.fromBeginning(feedPaths, currentPage)) },
                onRangeThroughEnd = { rangeUi.showForPaths(FeedRangeSelector.throughEnd(feedPaths, currentPage)) },
                onBeginRange = { rangeUi.beginAnchor(feedPaths, pagerState.currentPage) },
                onOpenWith = { file -> requestOpenWith(file) },
                onOpenCorrupt = onOpenCorrupt,
            )
            FeedBottomOverlay(
                snackbar = snackbar,
                player = playerState.player,
                playerFailed = playerState.playerFailed,
                currentIsMedia = currentIsMedia,
                currentFile = currentFile,
                leftCat = leftCat,
                rightCat = rightCat,
                feedUndoDepth = st.feedUndoDepth,
                onUndoLast = {
                    val restored = vm.undoFeedLast()
                    if (restored != null) hidden = hidden - restored.toSet()
                    scrollBackTo = restored?.firstOrNull()
                },
                showQuickDock = prefs.showQuickDock,
                quickCats = quickCats,
                categoryAvatars = prefs.categoryAvatars,
                onSendCategory = { cat -> sendCurrent(cat.path, cat.name) },
                onLongPressCategory = { cat -> overlay.selectedCategory = cat },
            )
            FeedRangeOverlays(
                state = rangeUi,
                feedPaths = feedPaths,
                currentPage = pagerState.currentPage,
                categories = st.categories,
                avatarPaths = prefs.categoryAvatars,
                onConfirmSend = { paths, category -> sendRange(paths, category) },
            )
        }
    }

    FeedScreenOverlays(
        vm = vm,
        state = st,
        prefs = prefs,
        feedFiles = feedFiles,
        overlay = overlay,
        onSend = { category -> sendCurrent(category.path, category.name) },
        onOpenQuickCategoryPicker = openQuickCategoryPicker,
        onOpenWithSystem = { path, ext -> openWithSystem(path, ext) },
    )
}
