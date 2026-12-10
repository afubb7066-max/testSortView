package com.mohammadjafari.sortview.ui.feed

import android.graphics.Bitmap
import android.view.LayoutInflater
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.core.model.swipeProgress
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.ANIM_EXTS
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.TEXT_PREVIEW_EXTS
import com.mohammadjafari.sortview.ui.SortViewModel
import com.mohammadjafari.sortview.ui.sort.TypeCard
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Poster/preview resolution for the feed's non-playing pages. */
internal const val FEED_POSTER_PX = 1024

/**
 * Vertical pager viewport with damped horizontal send-drag motion, media
 * gestures, and per-type page dispatch (image / video / audio / poster).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeedPagerViewport(
    pagerState: PagerState,
    feedFiles: List<SortFile>,
    playerState: FeedPlayerState,
    vm: SortViewModel,
    thumbGeneration: Int,
    currentIsMedia: Boolean,
    zoomed: Boolean,
    swiping: Boolean,
    swipeX: Float,
    boxWidthPx: Int,
    leftCat: Category?,
    rightCat: Category?,
    playsAsMediaVideo: (SortFile) -> Boolean,
    onZoomChange: (Boolean) -> Unit,
    onSeekHint: (String) -> Unit,
    onSpeed2xChange: (Boolean) -> Unit,
    onPeekChange: (Boolean) -> Unit,
    getSwipeX: () -> Float,
    onSwipeXChange: (Float) -> Unit,
    onSwipingChange: (Boolean) -> Unit,
    onCommitSend: (Category) -> Unit,
) {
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
                .feedMediaGestures(
                    currentIsMedia = currentIsMedia,
                    zoomed = zoomed,
                    onTogglePlay = { playerState.togglePlay() },
                    onSeek = { playerState.seekBy(it) },
                    onSeekHint = onSeekHint,
                    onSpeed2xChange = onSpeed2xChange,
                    onPeekChange = onPeekChange,
                )
                .feedPeekOnlyGesture(
                    enabled = !currentIsMedia &&
                        feedFiles.getOrNull(pagerState.currentPage)?.group != MediaGroup.IMAGE,
                    zoomed = zoomed,
                    onPeekChange = onPeekChange,
                )
                .feedHorizontalSendSwipe(
                    leftCat = leftCat,
                    rightCat = rightCat,
                    zoomed = zoomed,
                    getSwipeX = getSwipeX,
                    onSwipeXChange = onSwipeXChange,
                    onSwipingChange = onSwipingChange,
                    onCommitSend = onCommitSend,
                ),
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            key = { idx -> feedFiles.getOrNull(idx)?.path ?: "idx-$idx" },
        ) { idx ->
            val f = feedFiles.getOrNull(idx)
            if (f != null) {
                val active = playerState.player != null && pagerState.settledPage == idx &&
                    playerState.playingPath == f.path && !playerState.playerFailed
                val internalPreview = f.group == MediaGroup.DOC || f.group == MediaGroup.SUB ||
                    f.group == MediaGroup.CODE || f.ext.lowercase() in TEXT_PREVIEW_EXTS
                when {
                    f.group == MediaGroup.IMAGE -> FeedImagePage(
                        f,
                        onZoomChange = onZoomChange,
                        onPeekChange = onPeekChange,
                    )
                    f.group == MediaGroup.VIDEO && playsAsMediaVideo(f) ->
                        FeedVideoSurface(playerState.player, active, f, vm, thumbGeneration)
                    f.group == MediaGroup.AUDIO -> FeedAudioCard(f)
                    f.group == MediaGroup.VIDEO ->
                        FeedPoster(f, vm, thumbGeneration, onOpenPreview = { vm.openPreview(f.path) })
                    else -> FeedPoster(
                        f,
                        vm,
                        thumbGeneration,
                        onOpenPreview = if (internalPreview) ({ vm.openPreview(f.path) }) else null,
                    )
                }
            }
        }
    }
}

/**
 * Active video page: owns the shared player's `TextureView` (`feed_player_view`)
 * while settled and loaded with this file, detaching cleanly in `onRelease`.
 * Non-active pages render [FeedPoster] so neighbors never steal the surface.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeedVideoSurface(
    player: Player?,
    active: Boolean,
    file: SortFile,
    vm: SortViewModel,
    thumbGeneration: Int,
) {
    val activePlayer = player
    if (active && activePlayer != null) {
        AndroidView(
            factory = { ctx ->
                LayoutInflater.from(ctx)
                    .inflate(R.layout.feed_player_view, null, false) as PlayerView
            },
            update = { view -> view.player = activePlayer },
            onRelease = { view -> view.player = null },
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        FeedPoster(file, vm, thumbGeneration)
    }
}

/**
 * Thumbnail-engine poster (video frame / PDF page 1 / archive first image)
 * falling back to a centred [TypeCard]. Tapping opens the internal viewer
 * when [onOpenPreview] is provided.
 */
@Composable
internal fun FeedPoster(
    file: SortFile,
    vm: SortViewModel,
    thumbGeneration: Int,
    onOpenPreview: (() -> Unit)? = null,
) {
    val bmpState = produceState<Bitmap?>(null, file.path, thumbGeneration) {
        value = vm.loadThumbnail(file, FEED_POSTER_PX)
    }
    val bmp = bmpState.value
    Box(
        modifier = Modifier.fillMaxSize()
            .then(
                if (onOpenPreview != null) {
                    Modifier.clickable { onOpenPreview() }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            TypeCard(file, Modifier.fillMaxWidth(0.78f).height(260.dp))
        }
    }
}

/**
 * Audio page: centred [TypeCard] + file name + IO-loaded file size while the
 * shared player plays.
 */
@Composable
internal fun FeedAudioCard(file: SortFile) {
    val sizeBytes by produceState<Long?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            try {
                File(file.path).length()
            } catch (_: Exception) {
                null
            }
        }
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
        ) {
            TypeCard(file, Modifier.fillMaxWidth(0.8f).height(240.dp))
            Spacer(Modifier.height(16.dp))
            Text(
                text = file.name,
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            sizeBytes?.let { len ->
                Text(
                    text = Paths.fileSizeText(len),
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

/**
 * Image page with pinch-zoom and double-tap 1x <-> 2.5x zoom (GIFs animate via
 * Coil). `canPan = { scale > 1.01f }` lets single-finger swipes pass through
 * to the pager at 1x while zoomed pans stay captured.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeedImagePage(
    file: SortFile,
    onZoomChange: (Boolean) -> Unit,
    onPeekChange: (Boolean) -> Unit,
) {
    var scale by remember(file.path) { mutableFloatStateOf(1f) }
    var offset by remember(file.path) { mutableStateOf(Offset.Zero) }
    val transformable = rememberTransformableState { zoomChange, pan, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 5f)
        offset = if (scale > 1f) offset + pan else Offset.Zero
    }
    LaunchedEffect(scale) { onZoomChange(scale > 1.01f) }
    DisposableEffect(file.path) { onDispose { onZoomChange(false) } }
    val isGif = file.ext.lowercase() in ANIM_EXTS
    SubcomposeAsyncImage(
        model = File(file.path),
        contentDescription = file.name,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            }
            .feedImageGestures(
                allowPeek = scale <= 1.01f,
                onPeekChange = onPeekChange,
                onDoubleTap = { pos, imageSize ->
                    if (scale > 1.01f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2.5f
                        offset = Offset(
                            (imageSize.width / 2f - pos.x) * 0.6f,
                            (imageSize.height / 2f - pos.y) * 0.6f,
                        )
                    }
                },
            )
            .transformable(
                state = transformable,
                canPan = { scale > 1.01f },
            ),
        loading = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                TypeCard(file, Modifier.fillMaxWidth(0.78f).height(260.dp))
            }
        },
        error = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(
                        if (isGif) R.string.err_cannot_preview_gif else R.string.err_cannot_preview_image,
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(16.dp),
                )
            }
        },
    )
}
