package com.mohammadjafari.sortview.ui.preview

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.computePdfRenderDimensions
import com.mohammadjafari.sortview.core.model.formatPreviewLine
import com.mohammadjafari.sortview.core.model.readTextLinesLimited
import com.mohammadjafari.sortview.media.ANIM_EXTS
import com.mohammadjafari.sortview.ui.SortFile
import com.mohammadjafari.sortview.ui.sort.TypeCard
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** High-resolution static preview target size. */
private const val PREVIEW_PX = 1024

/** Max render size for one PDF page in the multi-page browser. */
private const val PDF_PAGE_PX = 1440

/** Pinch-to-zoom full-screen image / animated GIF pane. */
@Composable
internal fun ImagePane(file: SortFile) {
    var scale by remember { mutableStateOf(1f) }
    val transformable = rememberTransformableState { zoomChange, _, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 6f)
    }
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

/** Multi-page PDF pager with Mutex-serialized IO open/render/close lifecycle. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PdfPagerPane(file: SortFile) {
    var renderer by remember(file.path) { mutableStateOf<PdfRenderer?>(null) }
    val pdfMutex = remember(file.path) { Mutex() }
    val disposed = remember(file.path) { AtomicBoolean(false) }

    DisposableEffect(file.path) {
        var pfd: ParcelFileDescriptor? = null
        var opened: PdfRenderer? = null
        val job = CoroutineScope(Dispatchers.IO).launch {
            var d: ParcelFileDescriptor? = null
            try {
                d = ParcelFileDescriptor.open(File(file.path), ParcelFileDescriptor.MODE_READ_ONLY)
                pdfMutex.withLock {
                    try {
                        if (disposed.get()) return@withLock
                        val r = PdfRenderer(d)
                        opened = r
                        pfd = d
                        d = null
                        renderer = r
                    } catch (_: Exception) {
                        try {
                            d?.close()
                        } catch (_: Exception) {
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    d?.close()
                } catch (_: Exception) {
                }
            }
        }
        onDispose {
            disposed.set(true)
            job.cancel()
            CoroutineScope(Dispatchers.IO).launch {
                pdfMutex.withLock {
                    try {
                        opened?.close()
                    } catch (_: Exception) {
                    }
                    try {
                        pfd?.close()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    val pageCount = renderer?.pageCount ?: 0
    if (renderer == null || pageCount <= 0) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TypeCard(file, Modifier.fillMaxWidth(0.7f).height(240.dp))
        }
        return
    }
    val pagerState = rememberPagerState(pageCount = { pageCount })
    Column(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth().weight(1f)) { index ->
            val bmpState = produceState<Bitmap?>(null, file.path, index) {
                value = withContext(Dispatchers.IO) { renderPdfPage(renderer, index, pdfMutex) }
            }
            val bmp = bmpState.value
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
        Text(
            text = "${pagerState.currentPage + 1} / $pageCount",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            textAlign = TextAlign.Center,
        )
    }
}

private suspend fun renderPdfPage(renderer: PdfRenderer?, index: Int, lock: Mutex): Bitmap? {
    val r = renderer ?: return null
    return try {
        lock.withLock {
            r.openPage(index).use { page ->
                val (w, h) = computePdfRenderDimensions(page.width, page.height, PDF_PAGE_PX)
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(android.graphics.Color.WHITE)
                }.also { page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
            }
        }
    } catch (_: Exception) {
        null
    }
}

/** Line-numbered monospace text / code / subtitle preview bounded to 300 KB / 3000 lines. */
@Composable
internal fun TextPane(file: SortFile) {
    val linesState = produceState<List<String>?>(null, file.path) {
        value = withContext(Dispatchers.IO) { readTextLinesLimited(file.path) }
    }
    val lines = linesState.value
    if (lines == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TypeCard(file, Modifier.fillMaxWidth(0.7f).height(240.dp))
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        itemsIndexed(lines) { i, line ->
            Text(
                text = formatPreviewLine(i, line),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 1.dp),
            )
        }
    }
}

/** Static high-res thumbnail preview (archives/other) falling back to [TypeCard]. */
@Composable
internal fun StaticPane(
    file: SortFile,
    thumbGeneration: Int,
    onLoadThumbnail: suspend (SortFile, Int) -> Bitmap?,
) {
    val bmpState = produceState<Bitmap?>(initialValue = null, file.path, thumbGeneration) {
        value = onLoadThumbnail(file, PREVIEW_PX)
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
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TypeCard(file, Modifier.fillMaxWidth(0.7f).height(240.dp))
        }
    }
}
