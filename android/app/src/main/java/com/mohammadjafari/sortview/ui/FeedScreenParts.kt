package com.mohammadjafari.sortview.ui

import android.graphics.Bitmap
import android.view.LayoutInflater
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.data.Category
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.ANIM_EXTS
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Stateless building blocks of the Reels-style feed (v1.1.0) — the pages
 * (video surface / thumbnail poster / audio card / zoomable image), the
 * seek bar, the quick dock, the send-sheet row and the canvas-drawn undo
 * arrow. Split out of FeedScreen.kt to keep both files reviewable; all
 * symbols are internal to the :app module.
 *
 * v1.2.0 device-review fixes living in this file:
 *  - [FeedImagePage] zoom no longer swallows one-finger drags at 1x
 *    (`transformable(canPan = ...)`) and gains an Instagram-style
 *    double-tap 1x <-> 2.5x zoom — the v1.1.0 build could TRAP the
 *    VerticalPager scroll on plain images;
 *  - [FeedVideoSurface] only attaches the shared player when its page is
 *    BOTH settled and the player's current item, and its PlayerView
 *    detaches the player in onRelease + renders through a TextureView —
 *    the v1.1.0 build could go black (audio-only) mid-swipe when the
 *    outgoing SurfaceView stole the render surface;
 *  - [FeedAudioCard] reads the file size on Dispatchers.IO (main-thread
 *    disk I/O is a StrictMode sin);
 *  - the no-thumbnail fallback card is a CENTRED card (not fillMaxSize),
 *    so it can never hide behind the rail/dock buttons.
 */

/** Poster/preview resolution for the feed's non-playing pages. */
internal const val FEED_POSTER_PX = 1024

/**
 * Small circle button for the right rail (icon over a label). Plain
 * Box+clickable: the icon set is deliberately restricted to
 * material-icons-core (Send/Settings/Close/PlayArrow) so no
 * material-icons-extended dependency (and its ~10 MB of unminified
 * weight) enters the APK for two extra glyphs.
 *
 * v1.3.0: an optional numeric [badge] (the pending feed-undo count) is
 * pinned to the top-right of the icon circle.
 */
@Composable
internal fun RailButton(
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    label: String,
    badge: Int? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(64.dp),
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.35f))
                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            icon()
            if (badge != null && badge > 0) {
                Text(
                    text = badge.toString(),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * v1.3.0: the quick dock rebuilt the Instagram way — every pinned
 * category is a 56dp circular avatar (user picture or colour letter
 * circle via [CategoryAvatar]) with its name underneath, replacing the
 * v1.2.0 text chips (~32dp tall — half the Android 48dp minimum touch
 * target, and one reason the dock read as "tiny"). Tap sends, long-press
 * opens the category action menu (pin/unpin, swipe targets, picture).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun QuickDock(
    cats: List<Category>,
    avatars: Map<String, String>,
    onSend: (Category) -> Unit,
    onLongPress: (Category) -> Unit = {},
) {
    if (cats.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        cats.forEach { cat ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(76.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable(
                        onClick = { onSend(cat) },
                        onLongClick = { onLongPress(cat) },
                    )
                    .padding(vertical = 5.dp),
            ) {
                CategoryAvatar(
                    categoryPath = cat.path,
                    name = cat.name,
                    avatarPath = avatars[cat.path],
                    size = 56.dp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = cat.name,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Thin seek slider with m:ss markers for the CURRENT media page. Polls the
 * shared player every 200 ms; dragging wins over the poll until release.
 */
@Composable
internal fun FeedSeekbar(player: Player, visible: Boolean) {
    if (!visible) return
    var posMs by remember { mutableFloatStateOf(0f) }
    // v1.5.0: the duration is STATE now — reading player.duration directly
    // in composition is NOT snapshot state, so a duration that only becomes
    // available later (autoplay = false, or a slow-loading video) never
    // recomposed this composable and the seek bar stayed hidden forever.
    var durMs by remember { mutableFloatStateOf(0f) }
    var draggingMs by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player) {
        while (isActive) {
            if (draggingMs == null) {
                posMs = if (player.duration > 0) player.currentPosition.toFloat() else 0f
            }
            // The poll writes durMs every tick (also while paused/not
            // playing), so the bar appears as soon as the duration is
            // known — within at most 200 ms.
            durMs = if (player.duration > 0) player.duration.toFloat() else 0f
            delay(200)
        }
    }
    if (durMs <= 0f) return
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Slider(
            value = (draggingMs ?: posMs).coerceIn(0f, durMs),
            onValueChange = { draggingMs = it },
            onValueChangeFinished = {
                draggingMs?.let { player.seekTo(it.toLong()) }
                draggingMs = null
            },
            valueRange = 0f..durMs,
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = formatMs((draggingMs ?: posMs).toLong()),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = formatMs(durMs.toLong()),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

// ---------------- pages ----------------

/**
 * Current video page: owns the shared player's surface while ACTIVE —
 * active means the page is the SETTLED page AND the player is currently
 * loaded with exactly this file. While the finger is still dragging the
 * pager, the outgoing page keeps its poster instead of grabbing the player
 * (v1.2.0 fix: the v1.1.0 build switched on `currentPage`, so the incoming
 * view attached to the player while the previous video was still playing
 * — two surfaces fighting over one player read as "black screen, sound
 * only"). The view also releases the player handle in onRelease and uses
 * a TextureView: a SurfaceView torn out of a VerticalPager page can leave
 * a stale surface behind and clip against the pager's scroll.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeedVideoSurface(
    player: Player,
    active: Boolean,
    file: SortFile,
    vm: SortViewModel,
    thumbGeneration: Int,
) {
    if (active) {
        AndroidView(
            factory = { ctx ->
                // The XML layout is the only supported way to get a
                // TextureView out of media3 1.5.1 (the SURFACE_TYPE_*
                // constants are private in PlayerView).
                LayoutInflater.from(ctx)
                    .inflate(R.layout.feed_player_view, null, false) as PlayerView
            },
            update = { view -> view.player = player },
            onRelease = { view ->
                // Detach BEFORE the view leaves the composition: the next
                // page's PlayerView then cannot inherit a dead surface.
                view.player = null
            },
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        FeedPoster(file, vm, thumbGeneration)
    }
}

/**
 * Thumbnail-engine poster (video frame / PDF page 1 / archive first image);
 * the gradient type card is the fallback — the exact grid-tile chain, but
 * as a CENTRED card (v1.2.0): a fillMaxSize card ran under the top bar,
 * the rail and the dock and made buttons unreadable.
 *
 * v1.3.0: when [onOpenPreview] is provided (PDF / text / subtitle / code
 * pages), tapping the poster opens the INTERNAL viewer straight from the
 * feed — no more being thrown into a system app for files the app itself
 * can render. Safe to overlay a clickable here: non-media pages never
 * carry the pager-level tap handler (that one early-returns when the
 * settled file is not image/video/audio).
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
 * Audio page: the type card stays visible while the shared player plays
 * (preview audio-mode parity). v1.2.0: the file size is read on
 * Dispatchers.IO — File.length() on the main thread was a StrictMode
 * disk-read violation on every audio page.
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
 * Image page with pinch zoom (GIFs animate through Coil). While zoomed in
 * the pager's vertical scroll pauses and the swipe-send detector stands
 * down — the zoom wins the gestures until the image is back at 1x.
 *
 * v1.2.0: `transformable` gets `canPan = { scale > 1.01f }`. Without it
 * the transformable detector consumed EVERY one-finger drag — even at 1x,
 * where there is nothing to pan — so plain photos TRAPPED the VerticalPager
 * (no next/previous swipe) and the horizontal send swipe on the v1.1.0
 * build. At 1x the drag now falls through to the pager; once zoomed, the
 * pan wins. Double-tap toggles 1x <-> 2.5x like Instagram.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeedImagePage(file: SortFile, onZoomChange: (Boolean) -> Unit) {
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
            // Double-tap zoom toggle; no onTap — a single tap must reach the
            // pager instantly (the 300 ms tap-delay lesson from v1.0.2).
            .pointerInput(file.path) {
                detectTapGestures(
                    onDoubleTap = { pos ->
                        if (scale > 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                            // Zoom towards the tapped point (Instagram feel):
                            // shift the content so the tap lands centre-ish.
                            offset = Offset(
                                (size.width / 2f - pos.x) * 0.6f,
                                (size.height / 2f - pos.y) * 0.6f,
                            )
                        }
                    },
                )
            }
            .transformable(
                state = transformable,
                // THE fix: at 1x there is nothing to pan, so one-finger
                // drags must NOT be consumed — they scroll the pager.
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

// ---------------- feed settings pieces ----------------

/**
 * One swipe-target row: label + a dropdown of "Off" plus every category.
 * Path matching rides Paths.samePath so canonical duplicates (//storage
 * vs /storage) resolve to the same entry.
 */
@Composable
internal fun SwipeTargetRow(
    label: String,
    current: String?,
    categories: List<Category>,
    onSelect: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val currentName = current?.let { c ->
        categories.firstOrNull { Paths.samePath(File(it.path), File(c)) }?.name
    }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Box {
            TextButton(onClick = { open = true }) {
                Text(currentName ?: stringResource(R.string.feed_swipe_off))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.feed_swipe_off)) },
                    onClick = {
                        open = false
                        onSelect(null)
                    },
                )
                categories.forEach { cat ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = cat.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        onClick = {
                            open = false
                            onSelect(cat.path)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Simple undo arrow (curved stroke over the top + solid left-pointing
 * head) drawn with the Canvas API — material-icons-core ships no Undo
 * glyph and material-icons-extended would add ~10 MB of unminified APK
 * weight for one icon.
 */
internal fun undoPainter(color: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val stroke = Stroke(width = 2.2f, cap = StrokeCap.Round)
        // From the left point (9 o'clock) clockwise over the top (12) to
        // the right point (3 o'clock).
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(4.5f, 6f),
            size = Size(15f, 15f),
            style = stroke,
        )
        val head = Path().apply {
            moveTo(1.5f, 13.5f)
            lineTo(8f, 9.8f)
            lineTo(8f, 17.2f)
            close()
        }
        drawPath(head, color)
    }
}

/**
 * The horizontal-swipe veil contents (v1.2.0): the page rides the finger
 * (translation + slight rotation, applied by the caller's graphicsLayer)
 * and this sticker shows the destination category pinned to the dragged
 * edge — clearer than the v1.1.0 full-screen colour wash, which covered
 * the content and hid which side was active.
 */
internal fun swipeStickerText(direction: Int, categoryName: String): String =
    (if (direction < 0) "← " else "→ ") + categoryName

/** Progress factor (0..1) shared by the sticker and the content motion. */
internal fun swipeProgress(swipeX: Float, widthPx: Int): Float =
    (abs(swipeX) / (widthPx.coerceAtLeast(1) * 0.35f)).coerceIn(0f, 1f)

/**
 * Speaker glyph with a slash when muted — canvas-drawn because
 * material-icons-core ships no Volume icons and material-icons-extended
 * would add ~10 MB of unminified APK weight (same reasoning as the undo
 * arrow above).
 */
internal fun mutePainter(muted: Boolean, color: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        // Speaker body: small box + open triangle horn.
        val body = Path().apply {
            moveTo(4f, 9.5f)
            lineTo(8f, 9.5f)
            lineTo(13f, 5f)
            lineTo(13f, 19f)
            lineTo(8f, 14.5f)
            lineTo(4f, 14.5f)
            close()
        }
        drawPath(body, color)
        if (!muted) {
            // One sound wave arc to the right.
            drawArc(
                color = color,
                startAngle = -55f,
                sweepAngle = 85f,
                useCenter = false,
                topLeft = Offset(9f, 5.5f),
                size = Size(10.5f, 13f),
                style = Stroke(width = 2f, cap = StrokeCap.Round),
            )
        } else {
            // The mute cross.
            drawLine(color, Offset(15.5f, 9f), Offset(21f, 15f), strokeWidth = 2.2f, cap = StrokeCap.Round)
            drawLine(color, Offset(21f, 9f), Offset(15.5f, 15f), strokeWidth = 2.2f, cap = StrokeCap.Round)
        }
    }
}

/**
 * "Open with a system app" glyph — an external-link arrow leaving an open
 * box, canvas-drawn for the same no-icons-extended reason.
 */
internal fun openWithPainter(color: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val stroke = Stroke(width = 2f, cap = StrokeCap.Round)
        // Open box: bottom-left three sides, the top-right corner is left
        // open for the arrow.
        val box = Path().apply {
            moveTo(11f, 4f)
            lineTo(4f, 4f)
            lineTo(4f, 20f)
            lineTo(20f, 20f)
            lineTo(20f, 13f)
        }
        drawPath(box, color, style = stroke)
        // The diagonal arrow through the gap.
        drawLine(color, Offset(10f, 14f), Offset(20f, 4f), strokeWidth = 2f, cap = StrokeCap.Round)
        drawLine(color, Offset(14.5f, 4f), Offset(20f, 4f), strokeWidth = 2f, cap = StrokeCap.Round)
        drawLine(color, Offset(20f, 4f), Offset(20f, 9.5f), strokeWidth = 2f, cap = StrokeCap.Round)
    }
}

/** "m:ss" position text for the seek slider (same format as the preview). */
private fun formatMs(ms: Long): String {
    val total = (ms / 1000).toInt().coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
