package com.mohammadjafari.sortview.ui

import android.graphics.Bitmap
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.data.Category
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.ANIM_EXTS
import com.mohammadjafari.sortview.media.AUDIO_EXTS
import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Double-tap seek step (YouTube-style). */
private const val FEED_SEEK_STEP_S = 10

/**
 * Reels-style feed (v1.1.0) — the phone-first sorting surface:
 *
 *  - ONE file per screen, [VerticalPager] swiping vertically (never
 *    horizontal — vertical is reserved for paging, horizontal for sending);
 *  - video/audio play through ONE shared ExoPlayer owned by the screen:
 *    the settled page drives it, neighbors show the thumbnail-engine
 *    poster, so memory stays bounded on long sessions (a player pool of 2
 *    was deliberately rejected: a half-moved queue of giant videos OOMs
 *    low-end phones long before latency matters);
 *  - single tap flips play/pause IMMEDIATELY; a second tap within 260 ms
 *    undoes it and seeks +-10 s by tap zone (left/right thirds) — the
 *    "no 300 ms tap delay" rule from the v1.0.2 grid fix, kept here;
 *  - a thin seek slider rides above the quick dock;
 *  - the paper-plane rail button opens the SEND bottom sheet (all
 *    categories, searchable past 8); sending releases the player, hides
 *    the file locally so pager indexes never jump, routes through
 *    [SortViewModel.sendPathToCategory] (200 ms settle + the v1.0.3
 *    batch-open-before-enqueue undo bookkeeping) and offers Undo on a
 *    snackbar;
 *  - the quick dock pins up to 6 categories (AndroidPrefs, never
 *    config.json — contract #1); horizontal swipe left/right sends to the
 *    configurable targets (OFF by default — no accidental moves);
 *  - images pinch-zoom (paging pauses while zoomed), GIFs animate via
 *    Coil, everything else shows the desktop gradient type card;
 *  - the layout direction is forced LTR so the rail/dock anchors never
 *    jump in the Persian locale (texts still shape RTL), and the screen is
 *    portrait-locked at the manifest level (v1.0.3).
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
    val feedFiles by remember { derivedStateOf { st.files.filter { it.path !in hidden } } }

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
    var swipeX by remember { mutableFloatStateOf(0f) }
    var swiping by remember { mutableStateOf(false) }
    var boxWidthPx by remember { mutableIntStateOf(0) }

    BackHandler { onBack() }

    val currentFile = feedFiles.getOrNull(pagerState.currentPage)
    val currentIsMedia = currentFile?.let {
        it.group == MediaGroup.VIDEO || it.ext.lowercase() in AUDIO_EXTS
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
    // media item; neighbors are poster-only. Audio focus handled, loop
    // forever like the desktop preview.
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
                vm.undoLastMove()
            }
        }
        scope.launch {
            delay(350)
            sending = false
        }
    }

    // Drive the shared player from the settled page.
    LaunchedEffect(pagerState.settledPage, currentFile?.path, currentIsMedia) {
        playerFailed = false
        val f = feedFiles.getOrNull(pagerState.settledPage)
        val isMedia = f?.let {
            it.group == MediaGroup.VIDEO || it.ext.lowercase() in AUDIO_EXTS
        } == true
        if (f == null || !isMedia) {
            player.pause()
            player.clearMediaItems()
            playingPath = null
            resumePlayback = false
        } else if (playingPath != f.path) {
            player.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(File(f.path))))
            player.prepare()
            playingPath = f.path
            resumePlayback = true
            player.play()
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
                            Text(stringResource(R.string.feed_back_to_grid))
                        }
                    }
                }
            } else {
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
                        val isCurrent = pagerState.currentPage == idx
                        when {
                            f.group == MediaGroup.IMAGE ->
                                FeedImagePage(f, onZoomChange = { zoomed = it })
                            f.group == MediaGroup.VIDEO ->
                                FeedVideoSurface(player, isCurrent, f, vm, st.thumbGeneration)
                            f.ext.lowercase() in AUDIO_EXTS ->
                                FeedAudioCard(f)
                            else ->
                                FeedPoster(f, vm, st.thumbGeneration)
                        }
                    }
                }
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

            // --- player failure overlay ---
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
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 170.dp),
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

            // --- swipe veil: the target category it will send to ---
            if (swiping && swipeX != 0f) {
                val w = boxWidthPx.coerceAtLeast(1).toFloat()
                val progress = (abs(swipeX) / (w * 0.35f)).coerceIn(0f, 1f)
                val cat = if (swipeX < 0) leftCat else rightCat
                if (cat != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f * progress)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = (if (swipeX < 0) "← " else "→ ") + cat.name,
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                }
            }

            // --- right rail: send (+ undo) ---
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
                        onClick = { vm.undoLastMove() },
                        icon = {
                            Icon(
                                painter = remember { undoPainter(Color.White) },
                                contentDescription = stringResource(R.string.btn_undo_move),
                            )
                        },
                        label = stringResource(R.string.btn_undo_move),
                    )
                }
            }

            // --- bottom: seek slider + quick dock ---
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FeedSeekbar(player = player, visible = currentIsMedia && !playerFailed)
                QuickDock(cats = quickCats, onSend = { cat -> sendCurrent(cat.path, cat.name) })
            }

            // --- snackbar: "Sent to X" + Undo ---
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 150.dp),
            )
        }
    }

    // --- send sheet: every category, searchable past 8 ---
    if (showSendSheet) {
        ModalBottomSheet(onDismissRequest = { showSendSheet = false }) {
            var query by remember { mutableStateOf("") }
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
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // --- feed settings: quick dock pins + swipe targets ---
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text(stringResource(R.string.feed_settings_title)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
