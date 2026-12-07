package com.mohammadjafari.sortview.ui

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import com.mohammadjafari.sortview.core.model.QuickCategoryAddResult
import com.mohammadjafari.sortview.core.model.resolveQuickCategories
import com.mohammadjafari.sortview.core.model.typeAllowed
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.EXECUTABLE_OPEN_EXTS
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.SystemPlayer
import com.mohammadjafari.sortview.ui.feed.FeedBottomOverlay
import com.mohammadjafari.sortview.ui.feed.FeedCategoryActionDialog
import com.mohammadjafari.sortview.ui.feed.FeedCenterIndicators
import com.mohammadjafari.sortview.ui.feed.FeedConfirmExeDialog
import com.mohammadjafari.sortview.ui.feed.FeedEmptyState
import com.mohammadjafari.sortview.ui.feed.FeedLoadingState
import com.mohammadjafari.sortview.ui.feed.FeedPagerEffects
import com.mohammadjafari.sortview.ui.feed.FeedPagerViewport
import com.mohammadjafari.sortview.ui.feed.FeedRailAndTools
import com.mohammadjafari.sortview.ui.feed.rememberFeedToolsUiState
import com.mohammadjafari.sortview.ui.feed.FeedScrims
import com.mohammadjafari.sortview.ui.feed.FeedSendSheet
import com.mohammadjafari.sortview.ui.feed.FeedSettingsDialog
import com.mohammadjafari.sortview.ui.feed.FeedSwipeGuideDialog
import com.mohammadjafari.sortview.ui.feed.FeedTopBar
import com.mohammadjafari.sortview.ui.feed.rememberFeedPlayerState
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Reels-style feed sorting surface, decomposed into focused modules under
 * `ui/feed/` plus pure-JVM presentation helpers in `core.model.FeedLogic`.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FeedScreen(vm: SortViewModel, onBack: () -> Unit) {
    val st by vm.state.collectAsState()
    val prefs by vm.feedPrefs.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val feedTools = rememberFeedToolsUiState()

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
    val pagerState = rememberPagerState(pageCount = { feedFiles.size })

    var zoomed by remember { mutableStateOf(false) }
    var showSendSheet by remember { mutableStateOf(false) }
    var quickCategoryDestination by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var seekHint by remember { mutableStateOf<String?>(null) }
    var swipeX by remember { mutableStateOf(0f) }
    var swiping by remember { mutableStateOf(false) }
    var boxWidthPx by remember { mutableStateOf(0) }
    var speed2x by remember { mutableStateOf(false) }
    var scrollBackTo by remember { mutableStateOf<String?>(null) }
    var confirmExePath by remember { mutableStateOf<String?>(null) }
    var actionCat by remember { mutableStateOf<Category?>(null) }
    var showSwipeGuide by remember { mutableStateOf(false) }
    var pendingAvatarCat by remember { mutableStateOf<String?>(null) }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val cat = pendingAvatarCat
        pendingAvatarCat = null
        if (uri != null && cat != null) vm.setCategoryAvatarImage(cat, uri)
    }
    val openQuickCategoryPicker = rememberQuickCategorySystemPicker(vm) {
        quickCategoryDestination = it
    }
    val videoVerdicts = remember { mutableStateMapOf<String, Boolean>() }

    BackHandler { onBack() }

    fun playsAsMediaVideo(f: SortFile): Boolean =
        if (f.ext.lowercase() == "ts") videoVerdicts[f.path] ?: false else true

    val currentFile = feedFiles.getOrNull(pagerState.currentPage)
    val currentIsMedia = currentFile?.let {
        (it.group == MediaGroup.VIDEO && playsAsMediaVideo(it)) || it.group == MediaGroup.AUDIO
    } == true

    val settledPage = pagerState.settledPage
    val settledFile = feedFiles.getOrNull(settledPage)
    val settledIsMedia = settledFile?.let {
        (it.group == MediaGroup.VIDEO && playsAsMediaVideo(it)) || it.group == MediaGroup.AUDIO
    } == true

    FeedPagerEffects(vm, pagerState, feedFiles, videoVerdicts, st.reviewedStoreReady, st.scanning, st.thumbGeneration)

    val playerState = rememberFeedPlayerState(
        settledPage = settledPage,
        settledFile = settledFile,
        settledIsMedia = settledIsMedia,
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
    val quickCats = remember(st.categories, prefs.quickCategories) {
        resolveQuickCategories(st.categories, prefs.quickCategories, SortViewModel.FEED_QUICK_MAX)
    }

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
        playerState.releaseCurrentFile()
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
            showSwipeGuide = true
        }
    }
    LaunchedEffect(feedFiles.size) {
        if (feedFiles.isNotEmpty() && pagerState.currentPage > feedFiles.size - 1) {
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
                onOpenSettings = { showSettings = true },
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
                feedUndoDepth = st.feedUndoDepth,
                toolsState = feedTools,
                snackbar = snackbar,
                onOpenSend = { quickCategoryDestination = ""; showSendSheet = true },
                onUndoLast = {
                    val restored = vm.undoFeedLast()
                    if (restored != null) hidden = hidden - restored.toSet()
                    scrollBackTo = restored?.firstOrNull()
                },
                onToggleSound = { vm.setFeedSoundOn(!prefs.soundOn) },
                onOpenWith = { file ->
                    if (file.ext.lowercase() in EXECUTABLE_OPEN_EXTS) confirmExePath = file.path
                    else openWithSystem(context, vm, file.path, file.ext)
                },
            )
            FeedBottomOverlay(
                snackbar = snackbar,
                player = playerState.player,
                playerFailed = playerState.playerFailed,
                currentIsMedia = currentIsMedia,
                currentFile = currentFile,
                leftCat = leftCat,
                rightCat = rightCat,
                showQuickDock = prefs.showQuickDock,
                quickCats = quickCats,
                categoryAvatars = prefs.categoryAvatars,
                onSendCategory = { cat -> sendCurrent(cat.path, cat.name) },
                onLongPressCategory = { cat -> actionCat = cat },
            )
        }
    }

    if (showSendSheet) {
        FeedSendSheet(
            categories = st.categories,
            destinationPath = quickCategoryDestination,
            onDestinationPathChange = { quickCategoryDestination = it },
            prefs = prefs,
            onDismiss = { showSendSheet = false },
            onSend = { cat -> sendCurrent(cat.path, cat.name) },
            onLongPressCategory = { actionCat = it },
            onQuickAddCategory = { name, destination ->
                val result = vm.quickAddCategory(name, destination)
                if (result == QuickCategoryAddResult.ADDED) quickCategoryDestination = ""
                result
            },
            onOpenSystemPicker = openQuickCategoryPicker,
        )
    }
    actionCat?.let { cat ->
        FeedCategoryActionDialog(
            cat = cat,
            prefs = prefs,
            onDismiss = { actionCat = null },
            onSetSwipeRight = { vm.setSwipeRightCategory(it) },
            onSetSwipeLeft = { vm.setSwipeLeftCategory(it) },
            onTogglePin = { vm.toggleQuickCategory(it) },
            onPickAvatar = { path ->
                pendingAvatarCat = path
                avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onClearAvatar = { vm.clearCategoryAvatar(it) },
        )
    }
    confirmExePath?.let { path ->
        FeedConfirmExeDialog(
            path = path,
            onDismiss = { confirmExePath = null },
            onConfirm = {
                confirmExePath = null
                openWithSystem(context, vm, path, File(path).extension)
            },
        )
    }
    if (showSwipeGuide) {
        FeedSwipeGuideDialog(
            onDismiss = { showSwipeGuide = false; vm.setSwipeGuideSeen() },
            onOpenSettings = { showSwipeGuide = false; vm.setSwipeGuideSeen(); showSettings = true },
        )
    }
    if (showSettings) {
        FeedSettingsDialog(
            prefs = prefs,
            categories = st.categories,
            onDismiss = { showSettings = false },
            onSetSoundOn = { vm.setFeedSoundOn(it) },
            onSetAutoplay = { vm.setFeedAutoplay(it) },
            onSetLoop = { vm.setFeedLoop(it) },
            onSetShowQuickDock = { vm.setShowQuickDock(it) },
            onSetTypeFilter = { vm.setFeedTypeFilter(it) },
            onToggleQuickCategory = { vm.toggleQuickCategory(it) },
            onSetSwipeLeft = { vm.setSwipeLeftCategory(it) },
            onSetSwipeRight = { vm.setSwipeRightCategory(it) },
        )
    }
    st.previewPath?.let { p ->
        feedFiles.firstOrNull { it.path == p }?.let { f ->
            PreviewDialog(vm, f, st.thumbGeneration)
        }
    }
}

private fun openWithSystem(context: Context, vm: SortViewModel, path: String, ext: String) {
    val err = SystemPlayer.openWithSystemApp(context, path, ext)
    if (err == null) vm.notifyOpenedWithSystemPlayer() else vm.notifyCannotOpen(err)
}
