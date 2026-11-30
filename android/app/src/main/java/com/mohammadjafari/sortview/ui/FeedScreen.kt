package com.mohammadjafari.sortview.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.data.Category
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.EXECUTABLE_OPEN_EXTS
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.TEXT_PREVIEW_EXTS
import com.mohammadjafari.sortview.media.playsAsVideo
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Double-tap seek step (YouTube-style). */
private const val FEED_SEEK_STEP_S = 10

/** A press longer than this is a hold-to-2x, never a pause tap. */
private const val FEED_HOLD_2X_MS = 400L

/** The four file-type filter groups offered in the feed settings dialog. */
private val FEED_TYPE_OPTIONS = listOf(
    "IMAGE" to R.string.feed_filter_image,
    "VIDEO" to R.string.feed_filter_video,
    "AUDIO" to R.string.feed_filter_audio,
    "OTHER" to R.string.feed_filter_other,
)

/**
 * Reels-style feed (v1.1.0) — the phone-first sorting surface:
 *
 *  - ONE file per screen, [VerticalPager] swiping vertically (never
 *    horizontal — vertical is reserved for paging, horizontal for sending);
 *  - video/audio play through ONE shared ExoPlayer owned by the screen:
 *    the settled page drives it, neighbors show the thumbnail-engine
 *    poster, so memory stays bounded on long sessions;
 *  - single tap flips play/pause IMMEDIATELY; a second tap within 260 ms
 *    undoes it and seeks +-10 s by tap zone (left/right thirds);
 *  - the paper-plane rail button opens the SEND bottom sheet (all
 *    categories, searchable, plus an inline "+ new category"); sending
 *    releases the player, hides the file locally so pager indexes never
 *    jump, routes through [SortViewModel.sendPathToCategory] and offers
 *    Undo on a snackbar — v1.2.0: the Undo action CANCELS a send that is
 *    still in its 200 ms settle window (vm.cancelPendingSend) instead of
 *    racing it, and otherwise pops exactly the round that contains this
 *    file (vm.undoFeedSend), never an older one;
 *  - the quick dock pins up to 6 categories (AndroidPrefs, never
 *    config.json — contract #1); horizontal swipe left/right sends to the
 *    configurable targets (OFF by default) and the whole page now RIDES
 *    the finger (translation + slight rotation + destination sticker);
 *  - images pinch-zoom (paging pauses while zoomed), GIFs animate via
 *    Coil, everything else shows the desktop gradient type card;
 *  - v1.2.0 Instagram polish: soft black scrims top/bottom, a Reels-style
 *    caption (file name + type badge + size, size loaded on IO), a mute
 *    toggle and an open-with-system button on the rail, autoplay/loop/
 *    sound/type-filter switches in the settings dialog, and ambiguous
 *    `.ts` files are content-sniffed (playsAsVideo) instead of being fed
 *    to ExoPlayer as broken videos.
 *
 *  The layout direction is forced LTR so the rail/dock anchors never
 *  jump in the Persian locale (texts still shape RTL), and the screen is
 *  portrait-locked at the manifest level (v1.0.3).
 */
@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
    ExperimentalMaterial3Api::class,
)
@Composable
fun FeedScreen(vm: SortViewModel, onBack: () -> Unit) {
    val st by vm.state.collectAsState()
    val prefs by vm.feedPrefs.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    // Files hidden by an in-flight send keep the pager indexes stable; a
    // rescan (thumbGeneration bump, also fired by undo) rebuilds the list.
    var hidden by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(st.thumbGeneration) { hidden = emptySet() }
    LaunchedEffect(st.errorPaths) {
        val returned = hidden intersect st.errorPaths
        if (returned.isNotEmpty()) hidden = hidden - returned
    }
    // v1.2.0: the type filter rides the same derivation — toggling
    // IMAGE/VIDEO/AUDIO/OTHER in the settings dialog re-filters the feed.
    val feedFiles by remember {
        derivedStateOf {
            st.files.filter { it.path !in hidden && typeAllowed(it.group, prefs.typeFilter) }
        }
    }

    val pagerState = rememberPagerState(pageCount = { feedFiles.size })

    var zoomed by remember { mutableStateOf(false) }
    var showSendSheet by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var resumePlayback by remember { mutableStateOf(false) }
    var playerFailed by remember { mutableStateOf(false) }
    var playingPath by remember { mutableStateOf<String?>(null) }
    var pausedNow by remember { mutableStateOf(false) }
    var seekHint by remember { mutableStateOf<String?>(null) }
    var swipeX by remember { mutableStateOf(0f) }
    var swiping by remember { mutableStateOf(false) }
    var boxWidthPx by remember { mutableStateOf(0) }
    // v1.3.0: hold-to-2x playback (Instagram Reels parity).
    var speed2x by remember { mutableStateOf(false) }
    // v1.3.0: the file the rail Undo just restored — once the rescan
    // re-adds it to feedFiles, the pager scrolls BACK to it.
    var scrollBackTo by remember { mutableStateOf<String?>(null) }
    // v1.3.0: the executable "run this file?" confirmation (desktop
    // EXECUTABLE_OPEN_EXTS parity) — holds the path awaiting approval.
    var confirmExePath by remember { mutableStateOf<String?>(null) }
    // v1.3.0: the send-sheet long-press action sheet target.
    var actionCat by remember { mutableStateOf<Category?>(null) }
    // v1.3.0: the one-time swipe-quick-send guide.
    var showSwipeGuide by remember { mutableStateOf(false) }
    // v1.3.0: category currently awaiting a gallery avatar pick.
    var pendingAvatarCat by remember { mutableStateOf<String?>(null) }
    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val cat = pendingAvatarCat
        pendingAvatarCat = null
        if (uri != null && cat != null) vm.setCategoryAvatarImage(cat, uri)
    }

    // v1.2.0: `.ts` is BOTH a video extension (MPEG Transport Stream) and a
    // TypeScript source extension. Content sniffing is disk I/O, so the
    // verdict for the settled file is computed on Dispatchers.IO and cached
    // here; until it arrives a `.ts` page renders as a poster/card, never
    // as a broken ExoPlayer attempt ("video playback failed" on plain
    // source files was the v1.1.0 bug).
    val videoVerdicts = remember { mutableStateMapOf<String, Boolean>() }

    BackHandler { onBack() }

    val currentFile = feedFiles.getOrNull(pagerState.currentPage)

    /** Video-ness of a file with the async `.ts` verdict folded in. */
    fun playsAsMediaVideo(f: SortFile): Boolean =
        if (f.ext.lowercase() == "ts") videoVerdicts[f.path] ?: false else true

    val currentIsMedia = currentFile?.let {
        (it.group == MediaGroup.VIDEO && playsAsMediaVideo(it)) ||
            it.group == MediaGroup.AUDIO
    } == true

    val leftCat = prefs.swipeLeftPath?.let { p ->
        st.categories.firstOrNull { Paths.samePath(File(it.path), File(p)) }
    }
    val rightCat = prefs.swipeRightPath?.let { p ->
        st.categories.firstOrNull { Paths.samePath(File(it.path), File(p)) }
    }

    val quickCats = remember(st.categories, prefs.quickCategories) {
        if (prefs.quickCategories.isEmpty()) {
            st.categories.take(SortViewModel.FEED_QUICK_MAX)
        } else {
            prefs.quickCategories.mapNotNull { p ->
                st.categories.firstOrNull { c -> Paths.samePath(File(c.path), File(p)) }
            }.take(SortViewModel.FEED_QUICK_MAX)
        }
    }

    // ONE shared player for the whole feed: the settled page swaps its
    // media item; neighbors are poster-only. Audio focus handled. Volume /
    // repeat mode follow the persisted feed prefs (v1.2.0).
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
        }
    }
    DisposableEffect(Unit) {
        onDispose { player.release() }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playerFailed = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // v1.2.0: mute switch — persisted in android_prefs.json, applied to the
    // shared player no matter which page is playing.
    LaunchedEffect(player, prefs.soundOn) {
        player.volume = if (prefs.soundOn) 1f else 0f
    }
    // v1.2.0: loop switch — REPEAT_MODE_OFF stops at the end (the paused
    // indicator shows Play so the user can restart with one tap).
    LaunchedEffect(player, prefs.loop) {
        player.repeatMode = if (prefs.loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    // Backgrounding pauses; returning resumes only if we were playing.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    resumePlayback = player.isPlaying
                    player.pause()
                }
                Lifecycle.Event.ON_RESUME -> if (resumePlayback) player.play()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun seekBy(seconds: Int) {
        val dur = player.duration
        val target = player.currentPosition + seconds * 1000L
        player.seekTo(if (dur > 0) target.coerceIn(0L, dur) else target.coerceAtLeast(0L))
    }

    fun sendCurrent(categoryPath: String, categoryName: String) {
        val f = feedFiles.getOrNull(pagerState.currentPage) ?: return
        if (sending) return
        // v1.2.0: reject a same-folder send BEFORE hiding the file — the
        // v1.1.0 build hid the file locally, the engine silently skipped
        // it (already-in-destination) and the file vanished from the feed
        // forever behind a lying "Sent to X" snackbar.
        if (Paths.samePath(File(f.path).parentFile, File(categoryPath))) {
            scope.launch {
                snackbar.showSnackbar(
                    message = context.resolveStatus(
                        statusOf(R.string.feed_already_in_category, "name" to categoryName),
                    ),
                    duration = SnackbarDuration.Short,
                )
            }
            return
        }
        sending = true
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.KEYBOARD_TAP
            },
        )
        // Drop the shared player's handle on the file BEFORE the enqueue —
        // sendPathToCategory waits 200 ms like the grid move path.
        player.pause()
        player.clearMediaItems()
        playingPath = null
        resumePlayback = false
        // Hide locally so the pager indexes stay stable while the engine
        // moves the file (st.files catches up on Finished).
        hidden = hidden + f.path
        scope.launch {
            vm.sendPathToCategory(f.path, categoryPath)
            val result = snackbar.showSnackbar(
                message = context.resolveStatus(statusOf(R.string.feed_moved_to, "name" to categoryName)),
                actionLabel = context.getString(R.string.btn_undo_move),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                // Instant un-hide works for BOTH undo paths: a cancelled
                // pending send never left st.files, and a finished send is
                // re-added by the rescan that vm.undoFeedSend triggers.
                hidden = hidden - f.path
                vm.undoFeedSend(f.path)
            }
        }
        scope.launch {
            delay(350)
            sending = false
        }
    }

    val settledPage = pagerState.settledPage
    val settledFile = feedFiles.getOrNull(settledPage)
    val settledIsMedia = settledFile?.let {
        (it.group == MediaGroup.VIDEO && playsAsMediaVideo(it)) || it.group == MediaGroup.AUDIO
    } == true

    // Content-sniff ambiguous `.ts` files for the settled page (IO thread).
    LaunchedEffect(settledPage, settledFile?.path) {
        val f = settledFile ?: return@LaunchedEffect
        if (f.group == MediaGroup.VIDEO && f.ext.lowercase() == "ts" && videoVerdicts[f.path] == null) {
            val verdict = withContext(Dispatchers.IO) { playsAsVideo(File(f.path), f.ext) }
            videoVerdicts[f.path] = verdict
        }
    }

    // Drive the shared player from the settled page.
    LaunchedEffect(settledPage, settledFile?.path, settledIsMedia, prefs.autoplay) {
        playerFailed = false
        val f = feedFiles.getOrNull(pagerState.settledPage)
        val isMedia = f?.let {
            (it.group == MediaGroup.VIDEO && playsAsMediaVideo(it)) || it.group == MediaGroup.AUDIO
        } == true
        if (f == null || !isMedia) {
            player.pause()
            player.clearMediaItems()
            playingPath = null
            resumePlayback = false
        } else if (playingPath != f.path) {
            // v1.2.0: audio CONTENT TYPE matches the file kind — MUSIC for
            // audio files (desktop parity; MOVIE mislabels music), MOVIE
            // for video.
            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(
                    if (f.group == MediaGroup.AUDIO) C.AUDIO_CONTENT_TYPE_MUSIC
                    else C.AUDIO_CONTENT_TYPE_MOVIE,
                )
                .build()
            player.setAudioAttributes(attrs, /* handleAudioFocus = */ true)
            player.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(File(f.path))))
            player.prepare()
            playingPath = f.path
            resumePlayback = prefs.autoplay
            if (prefs.autoplay) player.play() else player.pause()
        }
        // else: this item is already loaded — do nothing (the user may
        // have paused it on purpose; a restart here would fight the tap
        // toggle).
    }

    // 400 ms play-state poll for the paused indicator (preview parity).
    LaunchedEffect(player) {
        while (isActive) {
            pausedNow = !player.isPlaying
            delay(400)
        }
    }

    LaunchedEffect(seekHint) {
        if (seekHint != null) {
            delay(500)
            seekHint = null
        }
    }

    // v1.3.0: hold-to-2x playback — while the flag is up the shared player
    // runs at 2x (Reels parity); it resets on release by the gesture below.
    LaunchedEffect(speed2x) {
        player.setPlaybackSpeed(if (speed2x) 2f else 1f)
    }

    // v1.3.0: after the rail Undo restores a file, walk the pager BACK to
    // it as soon as the rescan re-adds it to the feed list.
    LaunchedEffect(scrollBackTo, feedFiles.size, st.thumbGeneration) {
        val p = scrollBackTo ?: return@LaunchedEffect
        val idx = feedFiles.indexOfFirst { it.path == p }
        if (idx >= 0) {
            pagerState.animateScrollToPage(idx)
            scrollBackTo = null
        }
    }

    // v1.3.0: pause media while the internal preview dialog is open.
    LaunchedEffect(st.previewPath) {
        if (st.previewPath != null) player.pause()
    }

    // v1.3.0: the one-time swipe guide — shown once, only while the swipe
    // targets are still unbound and there is something to send.
    LaunchedEffect(feedFiles.size, st.categories.size) {
        if (!prefs.swipeGuideSeen &&
            prefs.swipeLeftPath == null &&
            prefs.swipeRightPath == null &&
            feedFiles.isNotEmpty() &&
            st.categories.isNotEmpty()
        ) {
            showSwipeGuide = true
        }
    }

    // Clamp the pager when the list shrinks past the current page.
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
            if (feedFiles.isEmpty() && st.scanning) {
                // v1.4.0: mid-scan the file list is still empty — this is a
                // LOADING state, not the "everything sorted" end state
                // (the old code greeted a scanning folder with the false
                // "all files sorted!" message).
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.feed_loading_folder),
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (st.foundCount > 0) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = context.resolveStatus(
                                    statusOf(R.string.status_found_n, "n" to st.foundCount),
                                ),
                                color = Color.White.copy(alpha = 0.7f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = onBack) {
                            Text(stringResource(R.string.feed_back_to_setup))
                        }
                    }
                }
            } else if (feedFiles.isEmpty()) {
                // Everything sorted (or nothing scanned) — a calm end state.
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(R.string.feed_all_done_title),
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Spacer(Modifier.height(12.dp))
                        if (st.canUndo) {
                            TextButton(onClick = { vm.undoLastMove() }) {
                                Text(stringResource(R.string.btn_undo_move))
                            }
                        }
                        TextButton(onClick = onBack) {
                            Text(stringResource(R.string.feed_back_to_setup))
                        }
                    }
                }
            } else {
                // v1.2.0: the page RIDES the horizontal send drag — the
                // content slides with the finger (damped), tilts slightly
                // and fades out, so the gesture finally feels alive
                // instead of a flat colour wash over frozen content.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (swiping && swipeX != 0f) {
                                translationX = swipeX * 0.6f
                                rotationZ = (swipeX / boxWidthPx.coerceAtLeast(1).toFloat()) * 6f
                                alpha = 1f - 0.35f * swipeProgress(swipeX, boxWidthPx)
                            }
                        },
                ) {
                    VerticalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxSize()
                            // Single tap = play/pause NOW; a press held past
                            // FEED_HOLD_2X_MS = 2x speed until release
                            // (Instagram Reels parity); quick second tap =
                            // undo the pause + seek by zone (left/right
                            // thirds).
                            .pointerInput(currentIsMedia, zoomed) {
                                if (!currentIsMedia || zoomed) return@pointerInput
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    val downAt = System.currentTimeMillis()
                                    // --- hold-to-2x arming window: the press
                                    // must survive the window WITHOUT being
                                    // consumed (a pager scroll or a zoom hands
                                    // the gesture away and disarms) ---
                                    var hold = false
                                    var upPos: Offset? = null
                                    while (true) {
                                        val remaining =
                                            FEED_HOLD_2X_MS - (System.currentTimeMillis() - downAt)
                                        if (remaining <= 0) {
                                            hold = true
                                            break
                                        }
                                        val ev = withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                        if (ev == null) {
                                            hold = true
                                            break
                                        }
                                        if (ev.changes.any { it.isConsumed }) break
                                        if (ev.changes.none { it.pressed }) {
                                            upPos = ev.changes.first().position
                                            break
                                        }
                                    }
                                    if (hold) {
                                        speed2x = true
                                        // Wait for every finger to lift. The
                                        // awaitAllPointersUp helper is INTERNAL
                                        // to compose-foundation (the v1.3.0 CI
                                        // compile caught it), so the same wait
                                        // is rolled inline: pump pointer events
                                        // until nothing is pressed any more.
                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            if (ev.changes.all { !it.pressed }) break
                                        }
                                        speed2x = false
                                        return@awaitEachGesture
                                    }
                                    // --- tap path (unchanged v1.2.0 logic) ---
                                    val up = upPos ?: return@awaitEachGesture
                                    if (player.isPlaying) player.pause() else player.play()
                                    val second = withTimeoutOrNull(260) {
                                        awaitFirstDown(requireUnconsumed = false)
                                    }
                                    if (second != null) {
                                        val up2 = waitForUpOrCancellation()
                                        if (up2 != null) {
                                            if (player.isPlaying) player.pause() else player.play()
                                            val w = size.width.toFloat()
                                            val x = up2.position.x
                                            if (x < w / 3f) {
                                                seekBy(-FEED_SEEK_STEP_S)
                                                seekHint = "-${FEED_SEEK_STEP_S}s"
                                            } else if (x > w * 2f / 3f) {
                                                seekBy(FEED_SEEK_STEP_S)
                                                seekHint = "+${FEED_SEEK_STEP_S}s"
                                            }
                                        }
                                    }
                                }
                            }
                        // Horizontal swipe = send to the configured target
                        // (OFF by default; a drag toward a disabled side
                        // never accumulates offset, so nothing fires).
                        .pointerInput(leftCat?.path, rightCat?.path, zoomed) {
                            val leftOn = leftCat != null
                            val rightOn = rightCat != null
                            if ((!leftOn && !rightOn) || zoomed) return@pointerInput
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    swiping = true
                                    swipeX = 0f
                                },
                                onDragEnd = {
                                    swiping = false
                                    val threshold = size.width * 0.35f
                                    val cat = when {
                                        swipeX <= -threshold && leftOn -> leftCat
                                        swipeX >= threshold && rightOn -> rightCat
                                        else -> null
                                    }
                                    if (cat != null) sendCurrent(cat.path, cat.name)
                                    swipeX = 0f
                                },
                                onDragCancel = {
                                    swiping = false
                                    swipeX = 0f
                                },
                            ) { change, dragAmount ->
                                val next = swipeX + dragAmount
                                val blocked = (next < 0f && !leftOn) || (next > 0f && !rightOn)
                                if (blocked) {
                                    swipeX = 0f
                                } else {
                                    swipeX = next
                                    change.consume()
                                }
                            }
                        },
                        userScrollEnabled = !zoomed,
                        beyondViewportPageCount = 1,
                        key = { idx -> feedFiles.getOrNull(idx)?.path ?: "idx-$idx" },
                    ) { idx ->
                        val f = feedFiles.getOrNull(idx)
                        if (f != null) {
                            // v1.2.0: "active" = the page is SETTLED and the
                            // player currently holds exactly this file (and
                            // the decoder did not fail). Attaching on
                            // `currentPage` instead made the incoming page
                            // grab the player mid-swipe — the previous video
                            // kept playing into the new page's surface and
                            // the screen read as black with sound only.
                            val active = pagerState.settledPage == idx &&
                                playingPath == f.path && !playerFailed
                            // v1.3.0: PDF / text / subtitle / code pages open
                            // the INTERNAL viewer on tap — the app renders
                            // these itself (desktop preview parity), no
                            // throwing the user into a system app.
                            val internalPreview =
                                f.group == MediaGroup.DOC ||
                                    f.group == MediaGroup.SUB ||
                                    f.group == MediaGroup.CODE ||
                                    f.ext.lowercase() in TEXT_PREVIEW_EXTS
                            when {
                                f.group == MediaGroup.IMAGE ->
                                    FeedImagePage(f, onZoomChange = { zoomed = it })
                                f.group == MediaGroup.VIDEO && playsAsMediaVideo(f) ->
                                    FeedVideoSurface(player, active, f, vm, st.thumbGeneration)
                                f.group == MediaGroup.AUDIO ->
                                    FeedAudioCard(f)
                                f.group == MediaGroup.VIDEO ->
                                    // A .ts that is TypeScript (or not yet
                                    // sniffed): a poster page, never ExoPlayer.
                                    FeedPoster(
                                        f,
                                        vm,
                                        st.thumbGeneration,
                                        onOpenPreview = { vm.openPreview(f.path) },
                                    )
                                else ->
                                    FeedPoster(
                                        f,
                                        vm,
                                        st.thumbGeneration,
                                        onOpenPreview = if (internalPreview) {
                                            { vm.openPreview(f.path) }
                                        } else {
                                            null
                                        },
                                    )
                            }
                        }
                    }
                }

                // --- v1.2.0: Instagram-style scrims — white text and the
                // rail buttons must survive bright photos and videos ---
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(110.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.65f),
                                1f to Color.Transparent,
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.80f),
                            ),
                        ),
                )
            }

            // --- top bar: back, folder + counter, busy, settings ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                        tint = Color.White,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    // v1.3.0: the folder NAME (Instagram-style), not the
                    // raw /storage/emulated/0/... path that wrapped off-screen.
                    Text(
                        text = currentFile?.let { f -> File(f.path).parentFile?.name ?: "" } ?: "",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // v1.3.0: progress + how many files this session sent.
                    Text(
                        text = if (st.feedSentTotal > 0) {
                            "${pagerState.currentPage + 1} / ${feedFiles.size} • " +
                                context.resolveStatus(
                                    statusOf(R.string.feed_sent_counter, "n" to st.feedSentTotal),
                                )
                        } else {
                            "${pagerState.currentPage + 1} / ${feedFiles.size}"
                        },
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (st.busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp).padding(end = 6.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                }
                IconButton(onClick = { showSettings = true }) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.feed_settings_title),
                        tint = Color.White,
                    )
                }
            }

            // --- paused indicator (media only, on decoder failure hidden) ---
            if (pausedNow && currentIsMedia && !playerFailed && feedFiles.isNotEmpty()) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.Center).size(72.dp),
                )
            }

            // --- seek hint (+10s / -10s) ---
            seekHint?.let { hint ->
                Text(
                    text = hint,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            // --- v1.3.0: 2x badge while the finger holds the video ---
            if (speed2x) {
                Text(
                    text = stringResource(R.string.feed_speed_2x),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            // --- v1.3.0 swipe sticker: the destination category's AVATAR +
            // name, growing with the drag progress (the content itself
            // moves too) — Instagram share-target parity ---
            if (swiping && swipeX != 0f) {
                val cat = if (swipeX < 0) leftCat else rightCat
                if (cat != null) {
                    val progress = swipeProgress(swipeX, boxWidthPx)
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .graphicsLayer {
                                    val s = 0.85f + 0.25f * progress
                                    scaleX = s
                                    scaleY = s
                                }
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    MaterialTheme.colorScheme.primary
                                        .copy(alpha = 0.55f + 0.35f * progress),
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                        ) {
                            CategoryAvatar(
                                categoryPath = cat.path,
                                name = cat.name,
                                avatarPath = prefs.categoryAvatars[cat.path],
                                size = 56.dp,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = swipeStickerText(if (swipeX < 0) -1 else 1, cat.name),
                                color = Color.White,
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                    }
                }
            }

            // --- right rail: send, undo, mute, open with ---
            // v1.3.0: the rail sits at the BOTTOM-RIGHT above the seek/dock
            // zone (Instagram Reels placement) instead of CenterEnd, where
            // it covered the middle of the video; the caption keeps a 76dp
            // right inset so the two never collide.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 132.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                RailButton(
                    onClick = { showSendSheet = true },
                    icon = {
                        Icon(
                            Icons.Filled.Send,
                            contentDescription = stringResource(R.string.feed_send_title),
                            tint = Color.White,
                        )
                    },
                    label = stringResource(R.string.feed_send_title),
                )
                if (st.feedUndoDepth > 0) {
                    RailButton(
                        onClick = {
                            // v1.3.0 FIX of the v1.2.0 device bug: the rail
                            // Undo restores the MOST RECENTLY SENT file (the
                            // feed's sent-stack), not the file currently on
                            // screen — after every send the pager advances,
                            // so the visible file was never the sent one and
                            // the old popRoundContaining(currentFile.path)
                            // could never find anything.
                            val restored = vm.undoFeedLast()
                            // v1.4.0: un-hide IMMEDIATELY — an undo pressed
                            // inside the 200 ms settle window cancels a
                            // still-pending send (the file never left
                            // st.files), so without this it stayed invisible
                            // until the next manual refresh.
                            if (restored != null) hidden = hidden - restored
                            scrollBackTo = restored
                        },
                        icon = {
                            Icon(
                                painter = remember { undoPainter(Color.White) },
                                contentDescription = stringResource(R.string.btn_undo_move),
                            )
                        },
                        label = stringResource(R.string.btn_undo_move),
                        badge = st.feedUndoDepth.takeIf { it > 1 },
                    )
                }
                if (currentIsMedia) {
                    RailButton(
                        onClick = { vm.setFeedSoundOn(!prefs.soundOn) },
                        icon = {
                            Icon(
                                painter = remember(prefs.soundOn) { mutePainter(!prefs.soundOn, Color.White) },
                                contentDescription = stringResource(
                                    if (prefs.soundOn) R.string.feed_mute else R.string.feed_unmute,
                                ),
                            )
                        },
                        label = stringResource(
                            if (prefs.soundOn) R.string.feed_mute else R.string.feed_unmute,
                        ),
                    )
                }
                if (currentFile != null && currentFile.group != MediaGroup.IMAGE) {
                    RailButton(
                        onClick = {
                            // v1.3.0: the desktop security contract — files
                            // on EXECUTABLE_OPEN_EXTS get an explicit "run
                            // this file?" confirmation before any system
                            // handler launches. Audio files are reachable
                            // again too (a codec the embedded player cannot
                            // decode still has the system-player way out).
                            val f = currentFile
                            if (f.ext.lowercase() in EXECUTABLE_OPEN_EXTS) {
                                confirmExePath = f.path
                            } else {
                                openWithSystem(context, vm, f.path, f.ext)
                            }
                        },
                        icon = {
                            Icon(
                                painter = remember { openWithPainter(Color.White) },
                                contentDescription = stringResource(R.string.btn_open_with_system),
                            )
                        },
                        label = stringResource(R.string.feed_open_with),
                    )
                }
            }

            // --- bottom: snackbar + error + caption + seek slider + dock ---
            // v1.2.0: everything sits in ONE relative column above the
            // scrim — the fixed 150.dp / 170.dp paddings of v1.1.0 landed
            // ON the buttons depending on which overlays were visible.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SnackbarHost(
                    hostState = snackbar,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                if (playerFailed && currentIsMedia && currentFile != null) {
                    Text(
                        text = stringResource(
                            if (currentFile.group == MediaGroup.AUDIO) {
                                R.string.err_audio_playback_failed
                            } else {
                                R.string.err_video_playback_failed
                            },
                        ),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                // v1.2.0: the Reels caption — file name + type badge + size
                // (size on IO), exactly where Instagram shows @user.
                // v1.3.0: keeps a 76dp right inset so the bottom-right rail
                // (and the swipe hint pill) can never cover the caption.
                FeedCaptionRow(currentFile)
                FeedSeekbar(player = player, visible = currentIsMedia && !playerFailed)
                // v1.3.0: two half-transparent pills above the dock remind
                // the user where the horizontal swipe sends (when bound).
                if (leftCat != null || rightCat != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        leftCat?.let { SwipeHintPill(it, prefs.categoryAvatars, leading = true) }
                            ?: Spacer(Modifier.width(8.dp))
                        rightCat?.let { SwipeHintPill(it, prefs.categoryAvatars, leading = false) }
                            ?: Spacer(Modifier.width(8.dp))
                    }
                }
                // v1.3.0: the dock is now hideable (showQuickDock in feed
                // settings) — swipe + the send sheet are enough for some.
                if (prefs.showQuickDock) {
                    QuickDock(
                        cats = quickCats,
                        avatars = prefs.categoryAvatars,
                        onSend = { cat -> sendCurrent(cat.path, cat.name) },
                        onLongPress = { cat -> actionCat = cat },
                    )
                }
            }
        }
    }

    // --- send sheet, rebuilt the Instagram way (v1.3.0): a capsule search
    // bar on top and a 4-column grid of circular category avatars (user
    // picture or colour letter circle) with the name underneath — NO raw
    // /storage/... paths. Tap = send (like sharing a reel to a friend),
    // long-press = action menu (swipe targets, dock pin, picture). The
    // last tile is "+ new category". Order: pinned, most-used, config.
    if (showSendSheet) {
        ModalBottomSheet(onDismissRequest = { showSendSheet = false }) {
            var query by remember { mutableStateOf("") }
            var newCatName by remember { mutableStateOf("") }
            val newCatFocus = remember { FocusRequester() }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.feed_send_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.feed_search)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                if (st.categories.isEmpty()) {
                    Text(
                        text = stringResource(R.string.feed_no_categories),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    // Pinned first (dock tap order), then most-used (v1.3.0
                    // categoryUsage), then the config order. Search filters
                    // without disturbing the ordering.
                    val sheetCats = remember(query, st.categories, prefs) {
                        val q = query.trim()
                        val base = if (q.isEmpty()) {
                            st.categories
                        } else {
                            st.categories.filter {
                                it.name.contains(q, ignoreCase = true) ||
                                    it.path.contains(q, ignoreCase = true)
                            }
                        }
                        base.sortedWith(
                            compareByDescending<Category> { c ->
                                prefs.quickCategories.indexOfFirst {
                                    Paths.samePath(File(it), File(c.path))
                                } >= 0
                            }.thenByDescending { c ->
                                prefs.categoryUsage.entries
                                    .firstOrNull { Paths.samePath(File(it.key), File(c.path)) }
                                    ?.value ?: 0
                            },
                        )
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                    ) {
                        items(sheetCats.size) { i ->
                            val cat = sheetCats[i]
                            SendSheetItem(
                                cat = cat,
                                avatarPath = prefs.categoryAvatars[cat.path],
                                onClick = {
                                    showSendSheet = false
                                    sendCurrent(cat.path, cat.name)
                                },
                                onLongClick = { actionCat = cat },
                            )
                        }
                        item {
                            // "+ new category" tile: focuses the name field
                            // right below; if a name is already typed, the
                            // category is created on the spot.
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            if (newCatName.isNotBlank() && st.candidateFolder.isNotEmpty()) {
                                                if (vm.quickAddCategory(newCatName, st.candidateFolder)) {
                                                    newCatName = ""
                                                }
                                            } else {
                                                newCatFocus.requestFocus()
                                            }
                                        },
                                    )
                                    .padding(vertical = 8.dp, horizontal = 2.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.Add,
                                        contentDescription = stringResource(R.string.feed_create_category),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.feed_create_category),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                // v1.2.0: create a category inline — the name typed here
                // becomes a folder NEXT TO the source folder (created on
                // the first send; v1.3.0 sibling rule), then the sheet list
                // refreshes immediately.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newCatName,
                        onValueChange = { newCatName = it },
                        label = { Text(stringResource(R.string.feed_new_category_name)) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(newCatFocus),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            if (vm.quickAddCategory(newCatName, st.candidateFolder)) {
                                newCatName = ""
                            }
                        },
                        enabled = newCatName.isNotBlank() && st.candidateFolder.isNotEmpty(),
                    ) {
                        Text(stringResource(R.string.feed_create_category))
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // --- v1.3.0: long-press action sheet for one category (from the send
    // sheet grid or the quick dock): swipe targets, dock pin, picture ---
    actionCat?.let { cat ->
        val pinned = prefs.quickCategories.any { Paths.samePath(File(it), File(cat.path)) }
        AlertDialog(
            onDismissRequest = { actionCat = null },
            title = { Text(cat.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    TextButton(onClick = {
                        actionCat = null
                        vm.setSwipeRightCategory(cat.path)
                    }) { Text(stringResource(R.string.feed_action_swipe_right)) }
                    TextButton(onClick = {
                        actionCat = null
                        vm.setSwipeLeftCategory(cat.path)
                    }) { Text(stringResource(R.string.feed_action_swipe_left)) }
                    TextButton(onClick = {
                        vm.toggleQuickCategory(cat.path)
                        actionCat = null
                    }) {
                        Text(
                            stringResource(
                                if (pinned) R.string.feed_action_unpin else R.string.feed_action_pin,
                            ),
                        )
                    }
                    TextButton(onClick = {
                        actionCat = null
                        pendingAvatarCat = cat.path
                        avatarPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    }) { Text(stringResource(R.string.feed_action_set_avatar)) }
                    if (prefs.categoryAvatars[cat.path] != null) {
                        TextButton(onClick = {
                            actionCat = null
                            vm.clearCategoryAvatar(cat.path)
                        }) { Text(stringResource(R.string.feed_action_remove_avatar)) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionCat = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // --- v1.3.0: executable confirmation (desktop EXECUTABLE_OPEN_EXTS
    // parity) — no system handler launches without an explicit OK ---
    confirmExePath?.let { path ->
        AlertDialog(
            onDismissRequest = { confirmExePath = null },
            title = { Text(stringResource(R.string.feed_run_confirm_title)) },
            text = {
                Text(
                    context.resolveStatus(
                        statusOf(R.string.feed_run_confirm_body, "name" to File(path).name),
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmExePath = null
                    openWithSystem(context, vm, path, File(path).extension)
                }) { Text(stringResource(R.string.feed_run_confirm_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmExePath = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // --- v1.3.0: one-time swipe-quick-send guide ---
    if (showSwipeGuide) {
        AlertDialog(
            onDismissRequest = {
                showSwipeGuide = false
                vm.setSwipeGuideSeen()
            },
            title = { Text(stringResource(R.string.feed_swipe_guide_title)) },
            text = { Text(stringResource(R.string.feed_swipe_guide_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showSwipeGuide = false
                    vm.setSwipeGuideSeen()
                    showSettings = true
                }) { Text(stringResource(R.string.feed_swipe_guide_cta)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSwipeGuide = false
                    vm.setSwipeGuideSeen()
                }) { Text(stringResource(R.string.action_ok)) }
            },
        )
    }

    // --- feed settings: sound / autoplay / loop / type filter / quick dock
    // pins / swipe targets ---
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text(stringResource(R.string.feed_settings_title)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.feed_sound), style = MaterialTheme.typography.labelLarge)
                    SwitchRow(prefs.soundOn, onChecked = { vm.setFeedSoundOn(it) })
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.feed_autoplay), style = MaterialTheme.typography.labelLarge)
                    SwitchRow(prefs.autoplay, onChecked = { vm.setFeedAutoplay(it) })
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.feed_loop), style = MaterialTheme.typography.labelLarge)
                    SwitchRow(prefs.loop, onChecked = { vm.setFeedLoop(it) })
                    Spacer(Modifier.height(8.dp))
                    // v1.3.0: hide the bottom quick-dock bar entirely for a
                    // swipe + send-sheet only workflow.
                    Text(stringResource(R.string.feed_show_quick_dock), style = MaterialTheme.typography.labelLarge)
                    SwitchRow(prefs.showQuickDock, onChecked = { vm.setShowQuickDock(it) })
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.feed_type_filter), style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FEED_TYPE_OPTIONS.forEach { (group, labelRes) ->
                            val selected = prefs.typeFilter.isEmpty() || group in prefs.typeFilter
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val current = prefs.typeFilter
                                    val next = when {
                                        // empty = everything allowed: the first
                                        // un-tick switches to "everything except X"
                                        current.isEmpty() && !selected -> current
                                        current.isEmpty() && selected ->
                                            FEED_TYPE_OPTIONS.map { it.first } - group
                                        group in current -> current - group
                                        else -> current + group
                                    }
                                    vm.setFeedTypeFilter(next)
                                },
                                label = { Text(stringResource(labelRes), maxLines = 1) },
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.feed_type_filter_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.feed_quick_dock), style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        st.categories.forEach { cat ->
                            FilterChip(
                                selected = cat.path in prefs.quickCategories,
                                onClick = { vm.toggleQuickCategory(cat.path) },
                                label = { Text(cat.name, maxLines = 1) },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SwipeTargetRow(
                        label = stringResource(R.string.feed_swipe_left),
                        current = prefs.swipeLeftPath,
                        categories = st.categories,
                        onSelect = { vm.setSwipeLeftCategory(it) },
                    )
                    Spacer(Modifier.height(8.dp))
                    SwipeTargetRow(
                        label = stringResource(R.string.feed_swipe_right),
                        current = prefs.swipeRightPath,
                        categories = st.categories,
                        onSelect = { vm.setSwipeRightCategory(it) },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }

    // --- v1.3.0: the internal preview dialog (PDF pager / text pane / ...
    // desktop-parity panes) reachable straight from the feed via the
    // poster tap ---
    st.previewPath?.let { p ->
        feedFiles.firstOrNull { it.path == p }?.let { f ->
            PreviewDialog(vm, f, st.thumbGeneration)
        }
    }
}

/** Fire the SystemPlayer open-with path and surface the result as status. */
private fun openWithSystem(
    context: android.content.Context,
    vm: SortViewModel,
    path: String,
    ext: String,
) {
    val err = com.mohammadjafari.sortview.media.SystemPlayer
        .openWithSystemApp(context, path, ext)
    if (err == null) {
        vm.notifyOpenedWithSystemPlayer()
    } else {
        vm.notifyCannotOpen(err)
    }
}

/**
 * v1.3.0: one cell of the Instagram-style send sheet — a 64dp circular
 * [CategoryAvatar] with the category name underneath (max two lines).
 * Tap sends instantly (and closes the sheet), long-press opens the
 * action menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SendSheetItem(
    cat: Category,
    avatarPath: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(vertical = 8.dp, horizontal = 2.dp),
    ) {
        CategoryAvatar(
            categoryPath = cat.path,
            name = cat.name,
            avatarPath = avatarPath,
            size = 64.dp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = cat.name,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * v1.3.0: the subtle swipe-reminder pill shown above the quick dock —
 * arrow + avatar + category name, so the horizontal swipe targets are
 * visible without opening the settings dialog.
 */
@Composable
private fun SwipeHintPill(
    cat: Category,
    avatars: Map<String, String>,
    leading: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black.copy(alpha = 0.40f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        if (leading) {
            Text(
                text = "←",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
            Spacer(Modifier.width(4.dp))
        }
        CategoryAvatar(
            categoryPath = cat.path,
            name = cat.name,
            avatarPath = avatars[cat.path],
            size = 22.dp,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = cat.name,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!leading) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = "→",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** Labeled switch row for the feed settings dialog (v1.2.0). */
@Composable
private fun SwitchRow(checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = checked, onCheckedChange = onChecked)
        Spacer(Modifier.width(8.dp))
    }
}

/**
 * v1.2.0: the Reels-style caption under the feed — file name (up to two
 * lines, Instagram style) over a type badge + human size. The size is read
 * on Dispatchers.IO: File.length() on the main thread is a StrictMode
 * violation and stalled frame render on slow storage.
 */
@Composable
private fun FeedCaptionRow(file: SortFile?) {
    if (file == null) return
    val sizeBytes by produceState<Long?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            try {
                File(file.path).length()
            } catch (_: Exception) {
                null
            }
        }
    }
    Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 76.dp)) {
        Text(
            text = file.name,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = file.ext.uppercase().ifEmpty { file.group.cardLabel },
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.22f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
            sizeBytes?.let { len ->
                Spacer(Modifier.width(6.dp))
                Text(
                    text = Paths.fileSizeText(len),
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}
