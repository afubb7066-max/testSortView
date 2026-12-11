package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.probe.IntegrityFinding
import com.mohammadjafari.sortview.media.probe.IntegrityScanState
import com.mohammadjafari.sortview.ui.SortViewModel

internal data class FeedScreenContentState(
    val vm: SortViewModel,
    val appState: SortUiState,
    val prefs: FeedPrefs,
    val autoQuickScanState: IntegrityScanState,
    val feedFiles: List<SortFile>,
    val feedPaths: List<String>,
    val pagerState: PagerState,
    val playerState: FeedPlayerState,
    val snackbar: SnackbarHostState,
    val feedTools: FeedToolsUiState,
    val rangeUi: FeedRangeUiState,
    val overlay: FeedScreenOverlayState,
    val sortMode: FeedSortMode,
    val isSorting: Boolean,
    val currentFile: SortFile?,
    val currentPage: Int,
    val currentIsMedia: Boolean,
    val leftCat: Category?,
    val rightCat: Category?,
    val quickCats: List<Category>,
    val zoomed: Boolean,
    val swiping: Boolean,
    val swipeX: Float,
    val boxWidthPx: Int,
    val speed2x: Boolean,
    val seekHint: String?,
    val uiMode: FeedUiMode,
    val peeking: Boolean,
    val modalOpen: Boolean,
    val bottomStackHeightPx: Int,
)

internal data class FeedScreenContentActions(
    val onBack: () -> Unit,
    val onToggleImmersive: () -> Unit,
    val onExitImmersive: () -> Unit,
    val onBoxWidthChanged: (Int) -> Unit,
    val onBottomStackHeightChanged: (Int) -> Unit,
    val onZoomChange: (Boolean) -> Unit,
    val onSeekHint: (String) -> Unit,
    val onSpeed2xChange: (Boolean) -> Unit,
    val onPeekChange: (Boolean) -> Unit,
    val getSwipeX: () -> Float,
    val onSwipeXChange: (Float) -> Unit,
    val onSwipingChange: (Boolean) -> Unit,
    val playsAsMediaVideo: (SortFile) -> Boolean,
    val onCommitSend: (Category) -> Unit,
    val onGoToFirst: () -> Unit,
    val onGoToLast: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenTools: () -> Unit,
    val onSelectSortMode: (FeedSortMode) -> Unit,
    val onReshuffle: () -> Unit,
    val onOpenSend: () -> Unit,
    val onCustomizeShortcuts: () -> Unit,
    val onToggleSound: () -> Unit,
    val onSelectRange: () -> Unit,
    val onRangeFromStart: () -> Unit,
    val onRangeThroughEnd: () -> Unit,
    val onBeginRange: () -> Unit,
    val onOpenWith: (SortFile) -> Unit,
    val onOpenCorrupt: () -> Unit,
    val onUndoLast: () -> Unit,
    val onSendIntegrityFinding: (IntegrityFinding) -> Unit,
    val onIgnoreIntegrityFinding: (IntegrityFinding) -> Unit,
    val onSendCategory: (Category) -> Unit,
    val onLongPressCategory: (Category) -> Unit,
    val onConfirmSendRange: (List<String>, Category) -> Unit,
    val onOpenQuickCategoryPicker: () -> Unit,
    val onOpenWithSystem: (String, String) -> Unit,
)

/** Renders the pager, animated chrome, persistent modal hosts and immersive affordances. */
@Composable
internal fun FeedScreenContent(
    screen: FeedScreenContentState,
    actions: FeedScreenContentActions,
) {
    val bottomStackHeight = with(LocalDensity.current) { screen.bottomStackHeightPx.toDp() }
    val quickFinding = autoQuickScanFindingForPath(
        state = screen.autoQuickScanState,
        path = screen.currentFile?.path,
        enabled = screen.prefs.autoQuickScanEnabled,
    )
    val chromeVisible = feedChromeVisible(screen.uiMode, screen.peeking, screen.modalOpen)
    FeedImmersiveSystemBars(screen.uiMode == FeedUiMode.Immersive)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .then(if (screen.uiMode == FeedUiMode.Immersive) Modifier else Modifier.safeDrawingPadding())
                .onSizeChanged { actions.onBoxWidthChanged(it.width) },
        ) {
            when {
                screen.feedFiles.isEmpty() && (screen.appState.scanning || screen.isSorting) ->
                    FeedLoadingState(
                        screen.appState.foundCount,
                        actions.onBack,
                        if (screen.appState.scanning) R.string.feed_loading_folder else R.string.feed_sort_loading,
                    )
                screen.feedFiles.isEmpty() ->
                    FeedEmptyState(screen.appState.canUndo, { screen.vm.undoLastMove() }, actions.onBack)
                else -> {
                    FeedPagerViewport(
                        pagerState = screen.pagerState,
                        feedFiles = screen.feedFiles,
                        playerState = screen.playerState,
                        vm = screen.vm,
                        thumbGeneration = screen.appState.thumbGeneration,
                        currentIsMedia = screen.currentIsMedia,
                        zoomed = screen.zoomed,
                        swiping = screen.swiping,
                        swipeX = screen.swipeX,
                        boxWidthPx = screen.boxWidthPx,
                        leftCat = screen.leftCat,
                        rightCat = screen.rightCat,
                        playsAsMediaVideo = actions.playsAsMediaVideo,
                        onZoomChange = actions.onZoomChange,
                        onSeekHint = actions.onSeekHint,
                        onSpeed2xChange = actions.onSpeed2xChange,
                        onPeekChange = actions.onPeekChange,
                        getSwipeX = actions.getSwipeX,
                        onSwipeXChange = actions.onSwipeXChange,
                        onSwipingChange = actions.onSwipingChange,
                        onCommitSend = actions.onCommitSend,
                    )
                }
            }

            FeedChromeVisibility(screen.uiMode, screen.peeking, screen.modalOpen) {
                Box(Modifier.fillMaxSize()) {
                    if (screen.feedFiles.isNotEmpty()) FeedScrims()
                    FeedTopBar(
                        currentFile = screen.currentFile,
                        currentPage = screen.currentPage,
                        totalFiles = screen.feedFiles.size,
                        feedSentTotal = screen.appState.feedSentTotal,
                        busy = screen.appState.busy,
                        onBack = actions.onBack,
                        onGoToFirst = actions.onGoToFirst,
                        onGoToLast = actions.onGoToLast,
                        onOpenSettings = actions.onOpenSettings,
                        onOpenTools = actions.onOpenTools,
                        onToggleImmersive = actions.onToggleImmersive,
                    )
                    FeedAutoQuickScanIndicator(
                        enabled = screen.prefs.autoQuickScanEnabled,
                        state = screen.autoQuickScanState,
                        onClick = actions.onOpenCorrupt,
                    )
                    FeedCenterIndicators(
                        pausedNow = screen.playerState.pausedNow,
                        currentIsMedia = screen.currentIsMedia,
                        playerFailed = screen.playerState.playerFailed,
                        hasFiles = screen.feedFiles.isNotEmpty(),
                        seekHint = screen.seekHint,
                        speed2x = screen.speed2x,
                        swiping = screen.swiping,
                        swipeX = screen.swipeX,
                        boxWidthPx = screen.boxWidthPx,
                        leftCat = screen.leftCat,
                        rightCat = screen.rightCat,
                        categoryAvatars = screen.prefs.categoryAvatars,
                    )
                    FeedRailAndTools(
                        vm = screen.vm,
                        state = screen.appState,
                        currentFile = screen.currentFile,
                        currentIsMedia = screen.currentIsMedia,
                        soundOn = screen.prefs.soundOn,
                        pinnedActions = screen.prefs.pinnedFeedActions,
                        railPosition = screen.prefs.feedRailPosition,
                        bottomStackHeight = bottomStackHeight,
                        snackbar = screen.snackbar,
                        onOpenSend = actions.onOpenSend,
                        onCustomizeShortcuts = actions.onCustomizeShortcuts,
                        onToggleSound = actions.onToggleSound,
                        onRangeFromStart = actions.onRangeFromStart,
                        onRangeThroughEnd = actions.onRangeThroughEnd,
                        onBeginRange = actions.onBeginRange,
                        onOpenWith = actions.onOpenWith,
                        onUndoLast = actions.onUndoLast,
                    )
                    FeedBottomOverlay(
                        snackbar = screen.snackbar,
                        player = screen.playerState.player,
                        playerFailed = screen.playerState.playerFailed,
                        currentIsMedia = screen.currentIsMedia,
                        currentFile = screen.currentFile,
                        leftCat = screen.leftCat,
                        rightCat = screen.rightCat,
                        showQuickDock = screen.prefs.showQuickDock,
                        quickCats = screen.quickCats,
                        categoryAvatars = screen.prefs.categoryAvatars,
                        onSendCategory = actions.onSendCategory,
                        onLongPressCategory = actions.onLongPressCategory,
                        onHeightMeasured = actions.onBottomStackHeightChanged,
                    )
                    quickFinding?.let { finding ->
                        FeedIntegrityQuickCard(
                            finding = finding,
                            bottomStackHeight = bottomStackHeight,
                            onSendToCategory = { actions.onSendIntegrityFinding(finding) },
                            onIgnore = { actions.onIgnoreIntegrityFinding(finding) },
                        )
                    }
                }
            }

            FeedRangeOverlays(
                state = screen.rangeUi,
                feedPaths = screen.feedPaths,
                currentPage = screen.currentPage,
                categories = screen.appState.categories,
                avatarPaths = screen.prefs.categoryAvatars,
                onConfirmSend = actions.onConfirmSendRange,
                showBanner = chromeVisible,
            )
            if (screen.uiMode == FeedUiMode.Immersive) FeedImmersiveExitButton(actions.onExitImmersive)
            FeedPeekProgress(
                player = screen.playerState.player,
                visible = screen.peeking && screen.currentIsMedia &&
                    screen.currentFile?.group == MediaGroup.VIDEO,
            )
        }
    }

    FeedBatchSummaryEffect(screen.vm, screen.snackbar, actions.onUndoLast)
    FeedToolsSheetHost(
        vm = screen.vm,
        state = screen.appState,
        currentFile = screen.currentFile,
        toolsState = screen.feedTools,
        snackbar = screen.snackbar,
        onSelectRange = actions.onSelectRange,
        onOpenWith = actions.onOpenWith,
        onOpenCorrupt = actions.onOpenCorrupt,
    )
    if (screen.feedTools.showSortSheet) {
        FeedSortSheet(
            selectedMode = screen.sortMode,
            onSelectMode = actions.onSelectSortMode,
            onReshuffle = actions.onReshuffle,
            onDismiss = { screen.feedTools.showSortSheet = false },
        )
    }
    FeedScreenOverlays(
        vm = screen.vm,
        state = screen.appState,
        prefs = screen.prefs,
        feedFiles = screen.feedFiles,
        overlay = screen.overlay,
        onSend = actions.onSendCategory,
        onOpenQuickCategoryPicker = actions.onOpenQuickCategoryPicker,
        onOpenWithSystem = actions.onOpenWithSystem,
    )
}
