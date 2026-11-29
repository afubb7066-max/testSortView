package com.mohammadjafari.sortview.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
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
import com.mohammadjafari.sortview.media.AUDIO_EXTS
import com.mohammadjafari.sortview.media.MediaGroup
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

/** The four file-type filter groups offered in the feed settings dialog. */
private val FEED_TYPE_OPTIONS = listOf(
    "IMAGE" to R.string.feed_filter_image,
    "VIDEO" to R.string.feed_filter_video,
    "AUDIO" to R.string.feed_filter_audio,
    "OTHER" to R.string.feed_filter_other,
)

/** v1.2.0: does [group] pass the feed type filter (empty filter = all)? */
private fun typeAllowed(group: MediaGroup, filter: List<String>): Boolean =
    filter.isEmpty() || group.name in filter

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
    var sendingPath by remember { mutableStateOf<String?>(null) }
    var resumePlayback by remember { mutableStateOf(false) }
    var playerFailed by remember { mutableStateOf(false) }
    var playingPath by remember { mutableStateOf<String?>(null) }
    var pausedNow by remember { mutableStateOf(false) }
    var seekHint by remember { mutableStateOf<String?>(null) }
    var swipeX by remember { mutableStateOf(0f) }
    var swiping by remember { mutableStateOf(false) }
    var boxWidthPx by remember { mutableStateOf(0) }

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
        sendingPath = f.path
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
            sendingPath = null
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
            if (feedFiles.isEmpty()) {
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
                            // Single tap = play/pause NOW; quick second tap =
                            // undo + seek by zone (left/right thirds).
                            .pointerInput(currentIsMedia, zoomed) {
                                if (!currentIsMedia || zoomed) return@pointerInput
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    val up = waitForUpOrCancellation()
                                    if (up != null) {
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
                                    FeedPoster(f, vm, st.thumbGeneration)
                                else ->
                                    FeedPoster(f, vm, st.thumbGeneration)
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
                    Text(
                        text = currentFile?.let { File(it.path).parent ?: "" } ?: "",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${pagerState.currentPage + 1} / ${feedFiles.size}",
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

            // --- v1.2.0 swipe sticker: the destination category, growing
            // with the drag progress (the content itself now moves too) ---
            if (swiping && swipeX != 0f) {
                val cat = if (swipeX < 0) leftCat else rightCat
                if (cat != null) {
                    val progress = swipeProgress(swipeX, boxWidthPx)
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = swipeStickerText(if (swipeX < 0) -1 else 1, cat.name),
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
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
                        )
                    }
                }
            }

            // --- right rail: send, undo, mute, open with ---
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp),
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
                if (st.canUndo) {
                    RailButton(
                        onClick = {
                            // v1.2.0: undo targets the VISIBLE file, never a
                            // blind "newest round" that may belong to some
                            // other send still in flight.
                            currentFile?.let { vm.undoFeedSend(it.path) }
                        },
                        icon = {
                            Icon(
                                painter = remember { undoPainter(Color.White) },
                                contentDescription = stringResource(R.string.btn_undo_move),
                            )
                        },
                        label = stringResource(R.string.btn_undo_move),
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
                if (currentFile != null && currentFile.group != MediaGroup.IMAGE &&
                    currentFile.ext.lowercase() !in AUDIO_EXTS
                ) {
                    RailButton(
                        onClick = {
                            // The desktop "open with system player" path
                            // (SystemPlayer + FileProvider), now reachable
                            // straight from the feed for PDFs, text/code,
                            // exotic codecs and everything the embedded
                            // surfaces cannot render.
                            val err = com.mohammadjafari.sortview.media.SystemPlayer
                                .openWithSystemApp(context, currentFile.path, currentFile.ext)
                            if (err == null) {
                                vm.notifyOpenedWithSystemPlayer()
                            } else {
                                vm.notifyCannotOpen(err)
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
                FeedCaptionRow(currentFile)
                FeedSeekbar(player = player, visible = currentIsMedia && !playerFailed)
                QuickDock(cats = quickCats, onSend = { cat -> sendCurrent(cat.path, cat.name) })
            }
        }
    }

    // --- send sheet: every category, searchable past 8, plus an inline
    // "+ new category" so the user never has to leave the feed ---
    if (showSendSheet) {
        ModalBottomSheet(onDismissRequest = { showSendSheet = false }) {
            var query by remember { mutableStateOf("") }
            var newCatName by remember { mutableStateOf("") }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.feed_send_title), style = MaterialTheme.typography.titleMedium)
                if (st.categories.size > 8) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(stringResource(R.string.feed_search)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (st.categories.isEmpty()) {
                    Text(
                        text = stringResource(R.string.feed_no_categories),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val cats = if (query.isBlank()) {
                        st.categories
                    } else {
                        st.categories.filter {
                            it.name.contains(query, ignoreCase = true) ||
                                it.path.contains(query, ignoreCase = true)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        cats.forEach { cat ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showSendSheet = false
                                        sendCurrent(cat.path, cat.name)
                                    }
                                    .padding(horizontal = 4.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = cat.path,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                // v1.2.0: create a category inline — the name typed here
                // becomes a folder under the SOURCE folder (created on the
                // first send), then the sheet list refreshes immediately.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newCatName,
                        onValueChange = { newCatName = it },
                        label = { Text(stringResource(R.string.feed_new_category_name)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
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
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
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
