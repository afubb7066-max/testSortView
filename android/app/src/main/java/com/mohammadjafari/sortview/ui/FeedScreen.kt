package com.mohammadjafari.sortview.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.resolveQuickCategories
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.EXECUTABLE_OPEN_EXTS
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.SystemPlayer
import com.mohammadjafari.sortview.ui.feed.FeedScreenContent
import com.mohammadjafari.sortview.ui.feed.FeedScreenContentActions
import com.mohammadjafari.sortview.ui.feed.FeedScreenContentState
import com.mohammadjafari.sortview.ui.feed.FeedSortMode
import com.mohammadjafari.sortview.ui.feed.applyFeedSortChoice
import com.mohammadjafari.sortview.ui.feed.FeedUiMode
import com.mohammadjafari.sortview.ui.feed.integritySendAction
import com.mohammadjafari.sortview.ui.feed.beginAnchor
import com.mohammadjafari.sortview.ui.feed.FeedPagerEffects
import com.mohammadjafari.sortview.ui.feed.FeedRangeBatchVisibilityEffect
import com.mohammadjafari.sortview.ui.feed.FeedRangeSelector
import com.mohammadjafari.sortview.ui.feed.modeAfterTransientUi
import com.mohammadjafari.sortview.ui.feed.nextFeedPathAfterRange
import com.mohammadjafari.sortview.ui.feed.rememberFeedPlayerState
import com.mohammadjafari.sortview.ui.feed.rememberFeedRangeUiState
import com.mohammadjafari.sortview.ui.feed.rememberFeedScreenOverlayState
import com.mohammadjafari.sortview.ui.feed.rememberFeedQualityFilterState
import com.mohammadjafari.sortview.ui.feed.rememberFeedSortState
import com.mohammadjafari.sortview.ui.feed.rememberFeedToolsUiState
import com.mohammadjafari.sortview.ui.feed.shouldResetFeedUiMode
import com.mohammadjafari.sortview.ui.feed.showForPaths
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
    val session by vm.feedSession.collectAsState()
    val autoQuickScanState by vm.autoQuickScanState.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val feedTools = rememberFeedToolsUiState()
    val rangeUi = rememberFeedRangeUiState()
    val overlay = rememberFeedScreenOverlayState()
    var hidden by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(st.thumbGeneration) { hidden = emptySet() }
    LaunchedEffect(st.errorPaths) {
        val returned = hidden intersect st.errorPaths
        if (returned.isNotEmpty()) hidden = hidden - returned
    }
    val feedQualityFilter = rememberFeedQualityFilterState(vm, st.files, hidden, prefs.typeFilter, feedTools.showReviewed, st.reviewedPaths, st.checkedReviewedPaths, session?.activeFilter, session?.volumeId, st.scanning, st.thumbGeneration)
    var feedFiles by remember { mutableStateOf(emptyList<SortFile>()) }
    val pagerState = rememberPagerState(pageCount = { feedFiles.size })
    val feedSort = rememberFeedSortState(vm, feedQualityFilter.filteredFiles, feedFiles, session, pagerState, st.thumbGeneration) { feedFiles = it }
    val feedPaths = remember(feedFiles) { feedFiles.map { it.path } }
    var zoomed by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var seekHint by remember { mutableStateOf<String?>(null) }
    var swipeX by remember { mutableStateOf(0f) }
    var swiping by remember { mutableStateOf(false) }
    var boxWidthPx by remember { mutableIntStateOf(0) }
    var bottomStackHeightPx by remember { mutableIntStateOf(with(density) { 160.dp.roundToPx() }) }
    var speed2x by remember { mutableStateOf(false) }
    var peeking by remember { mutableStateOf(false) }
    var uiMode by rememberSaveable { mutableStateOf(FeedUiMode.Normal) }
    var scrollBackTo by remember { mutableStateOf<String?>(null) }
    val openQuickCategoryPicker = rememberQuickCategorySystemPicker(vm) {
        overlay.quickCategoryDestination = it
    }
    val videoVerdicts = remember { mutableStateMapOf<String, Boolean>() }

    val modalOpen = overlay.showSendSheet || overlay.showSettings || overlay.showShortcutManager ||
        overlay.confirmExecutablePath != null || overlay.selectedCategory != null || overlay.showSwipeGuide ||
        feedTools.showToolsSheet || feedTools.showSortSheet || feedTools.showFilterSheet || rangeUi.showSheet || st.previewPath != null
    LaunchedEffect(modalOpen, rangeUi.anchor, rangeUi.feedChangedNotice) {
        val rangeBannerActive = rangeUi.anchor != null || rangeUi.feedChangedNotice
        if (shouldResetFeedUiMode(modalOpen, rangeBannerActive)) {
            uiMode = modeAfterTransientUi(uiMode, transientUiOpen = true)
            peeking = false
        }
    }
    BackHandler(enabled = uiMode == FeedUiMode.Immersive) {
        uiMode = FeedUiMode.Normal
        peeking = false
    }
    BackHandler(enabled = uiMode == FeedUiMode.Normal) { onBack() }

    fun playsAsMediaVideo(file: com.mohammadjafari.sortview.core.model.SortFile): Boolean =
        if (file.ext.lowercase() == "ts") videoVerdicts[file.path] ?: false else true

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
    val leftCat = prefs.swipeLeftPath?.let { path ->
        st.categories.firstOrNull { Paths.samePath(File(it.path), File(path)) }
    }
    val rightCat = prefs.swipeRightPath?.let { path ->
        st.categories.firstOrNull { Paths.samePath(File(it.path), File(path)) }
    }
    val quickCats = remember(st.categories, prefs.quickCategories) {
        resolveQuickCategories(st.categories, prefs.quickCategories, SortViewModel.FEED_QUICK_MAX)
    }

    fun sendCurrent(categoryPath: String, categoryName: String) {
        val file = feedFiles.getOrNull(pagerState.currentPage) ?: return
        if (sending) return
        if (Paths.samePath(File(file.path).parentFile, File(categoryPath))) {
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
        playerState.releasePath(file.path)
        hidden = hidden + file.path
        if (!vm.sendPathToCategory(file.path, categoryPath)) {
            hidden = hidden - file.path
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
                hidden = hidden - file.path
                vm.undoFeedSend(file.path)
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

    fun requestOpenWith(file: com.mohammadjafari.sortview.core.model.SortFile) {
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
        val path = scrollBackTo ?: return@LaunchedEffect
        val index = feedFiles.indexOfFirst { it.path == path }
        if (index >= 0) {
            pagerState.animateScrollToPage(index)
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

    val playerActions = remember(pagerState, feedFiles) {
        { index: Int -> if (feedFiles.isNotEmpty()) scope.launch { pagerState.scrollToPage(index) } }
    }
    val onGoToFirst = { playerActions(0) }
    val onGoToLast = { playerActions(feedFiles.lastIndex) }
    val onSelectRange = {
        rangeUi.initialPaths = null
        rangeUi.feedChangedNotice = false
        rangeUi.showSheet = true
    }
    val onOpenSend = {
        overlay.quickCategoryDestination = ""
        overlay.showSendSheet = true
    }
    val onToggleImmersive = {
        uiMode = FeedUiMode.Immersive
        peeking = false
    }
    val onExitImmersive = {
        uiMode = FeedUiMode.Normal
        peeking = false
    }
    val onUndoLast = {
        val restored = vm.undoFeedLast()
        if (restored != null) hidden = hidden - restored.toSet()
        scrollBackTo = restored?.firstOrNull()
    }
    val sendIntegrityFinding = integritySendAction(
        vm, scope, snackbar, { sending }, { sending = it },
        { path -> playerState.releasePath(path); hidden = hidden + path },
        vm::removeAutoQuickScanFindings, { paths -> hidden = hidden - paths },
        context.getString(R.string.feed_integrity_send_failed),
    )
    FeedScreenContent(
        screen = FeedScreenContentState(
            vm = vm,
            appState = st,
            prefs = prefs,
            autoQuickScanState = autoQuickScanState,
            qualityFilter = feedQualityFilter,
            feedFiles = feedFiles,
            feedPaths = feedPaths,
            pagerState = pagerState,
            playerState = playerState,
            snackbar = snackbar,
            feedTools = feedTools,
            rangeUi = rangeUi,
            overlay = overlay,
            sortMode = feedSort.mode,
            isSorting = feedSort.isLoading,
            currentFile = currentFile,
            currentPage = currentPage,
            currentIsMedia = currentIsMedia,
            leftCat = leftCat,
            rightCat = rightCat,
            quickCats = quickCats,
            zoomed = zoomed,
            swiping = swiping,
            swipeX = swipeX,
            boxWidthPx = boxWidthPx,
            speed2x = speed2x,
            seekHint = seekHint,
            uiMode = uiMode,
            peeking = peeking,
            modalOpen = modalOpen,
            bottomStackHeightPx = bottomStackHeightPx,
        ),
        actions = FeedScreenContentActions(
            onBack = onBack,
            onToggleImmersive = onToggleImmersive,
            onExitImmersive = onExitImmersive,
            onBoxWidthChanged = { boxWidthPx = it },
            onBottomStackHeightChanged = { bottomStackHeightPx = it },
            onZoomChange = { zoomed = it },
            onSeekHint = { seekHint = it },
            onSpeed2xChange = { speed2x = it },
            onPeekChange = { peeking = it },
            getSwipeX = { swipeX },
            onSwipeXChange = { swipeX = it },
            onSwipingChange = { swiping = it },
            playsAsMediaVideo = { playsAsMediaVideo(it) },
            onCommitSend = { category -> sendCurrent(category.path, category.name) },
            onGoToFirst = onGoToFirst,
            onGoToLast = onGoToLast,
            onOpenSettings = { overlay.showSettings = true },
            onOpenTools = { feedTools.showToolsSheet = true },
            onSelectSortMode = { applyFeedSortChoice(vm, session, feedTools, it) },
            onReshuffle = { applyFeedSortChoice(vm, session, feedTools, FeedSortMode.RANDOM, reshuffle = true) },
            onOpenSend = onOpenSend,
            onCustomizeShortcuts = { overlay.showShortcutManager = true },
            onToggleSound = { vm.setFeedSoundOn(!prefs.soundOn) },
            onSelectRange = onSelectRange,
            onRangeFromStart = {
                rangeUi.showForPaths(FeedRangeSelector.fromBeginning(feedPaths, currentPage))
            },
            onRangeThroughEnd = {
                rangeUi.showForPaths(FeedRangeSelector.throughEnd(feedPaths, currentPage))
            },
            onBeginRange = { rangeUi.beginAnchor(feedPaths, pagerState.currentPage) },
            onOpenWith = { requestOpenWith(it) },
            onOpenCorrupt = onOpenCorrupt,
            onUndoLast = onUndoLast,
            onSendIntegrityFinding = { finding ->
                overlay.pendingIntegritySendPath = finding.path
                overlay.quickCategoryDestination = ""
                overlay.showSendSheet = true
            },
            onIgnoreIntegrityFinding = vm::ignoreAutoQuickScanFinding,
            onSendCategory = { category ->
                val path = overlay.pendingIntegritySendPath
                if (path == null) sendCurrent(category.path, category.name)
                else {
                    overlay.pendingIntegritySendPath = null
                    sendIntegrityFinding(path, category.path)
                }
            },
            onLongPressCategory = { overlay.selectedCategory = it },
            onConfirmSendRange = { paths, category -> sendRange(paths, category) },
            onOpenQuickCategoryPicker = openQuickCategoryPicker,
            onOpenWithSystem = { path, ext -> openWithSystem(path, ext) },
        ),
    )
}
