package com.mohammadjafari.sortview.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Stateless building blocks of the Reels-style feed (v1.1.0) — the pages
 * (video surface / thumbnail poster / audio card / zoomable image), the
 * seek bar, the quick dock, the send-sheet row and the canvas-drawn undo
 * arrow. Split out of FeedScreen.kt to keep both files reviewable; all
 * symbols are internal to the :app module.
 */

/** Poster/preview resolution for the feed's non-playing pages. */
internal const val FEED_POSTER_PX = 1024

/**
 * Small circle button for the right rail (icon over a label). Plain
 * Box+clickable: the icon set is deliberately restricted to
 * material-icons-core (Send/Settings/Close/PlayArrow) so no
 * material-icons-extended dependency (and its ~10 MB of unminified
 * weight) enters the APK for two extra glyphs.
 */
@Composable
internal fun RailButton(onClick: () -> Unit, icon: @Composable () -> Unit, label: String) {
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
 * The quick dock: pinned categories as translucent chips; without pins the
 * first six categories fill in (zero-config default). Horizontal scroll
 * when the chips overflow.
 */
@Composable
internal fun QuickDock(cats: List<Category>, onSend: (Category) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        cats.forEach { cat ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.18f))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                    .clickable { onSend(cat) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = cat.name,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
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
    var draggingMs by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player) {
        while (isActive) {
            if (draggingMs == null) {
                posMs = if (player.duration > 0) player.currentPosition.toFloat() else 0f
            }
            delay(200)
        }
    }
    val durMs = if (player.duration > 0) player.duration.toFloat() else 0f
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
 * Current video page: owns the shared player's surface while current.
 * A non-current video page renders the thumbnail-engine poster instead —
 * two PlayerViews must never fight over one player.
 */
@Composable
internal fun FeedVideoSurface(
    player: Player,
    isCurrent: Boolean,
    file: SortFile,
    vm: SortViewModel,
    thumbGeneration: Int,
) {
    if (isCurrent) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { useController = false } },
            update = { view -> view.player = if (isCurrent) player else null },
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        FeedPoster(file, vm, thumbGeneration)
    }
}

/**
 * Thumbnail-engine poster (video frame / PDF page 1 / archive first image);
 * the gradient type card is the fallback — the exact grid-tile chain.
 */
@Composable
internal fun FeedPoster(file: SortFile, vm: SortViewModel, thumbGeneration: Int) {
    val bmpState = produceState<Bitmap?>(null, file.path, thumbGeneration) {
        value = vm.loadThumbnail(file, FEED_POSTER_PX)
    }
    val bmp = bmpState.value
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = file.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        TypeCard(file, Modifier.fillMaxSize())
    }
}

/** Audio page: the type card stays visible while the shared player plays (preview audio-mode parity). */
@Composable
internal fun FeedAudioCard(file: SortFile) {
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
            Text(
                text = Paths.fileSizeText(File(file.path).length()),
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/**
 * Image page with pinch zoom (GIFs animate through Coil). While zoomed in
 * the pager's vertical scroll pauses and the swipe-send detector stands
 * down — the zoom wins the gestures until the image is back at 1x.
 */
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
            .transformable(transformable),
        loading = { TypeCard(file, Modifier.fillMaxSize()) },
        error = {
            Text(
                text = stringResource(
                    if (isGif) R.string.err_cannot_preview_gif else R.string.err_cannot_preview_image,
                ),
                color = Color.White,
                modifier = Modifier.padding(16.dp),
            )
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

/** "m:ss" position text for the seek slider (same format as the preview). */
private fun formatMs(ms: Long): String {
    val total = (ms / 1000).toInt().coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
