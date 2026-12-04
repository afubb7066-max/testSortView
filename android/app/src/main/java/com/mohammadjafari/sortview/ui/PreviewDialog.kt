package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.PreviewKind
import com.mohammadjafari.sortview.core.model.resolvePreviewKind
import com.mohammadjafari.sortview.media.playsAsVideo
import com.mohammadjafari.sortview.ui.preview.AudioPane
import com.mohammadjafari.sortview.ui.preview.ImagePane
import com.mohammadjafari.sortview.ui.preview.OpenWithSystemButton
import com.mohammadjafari.sortview.ui.preview.PdfPagerPane
import com.mohammadjafari.sortview.ui.preview.StaticPane
import com.mohammadjafari.sortview.ui.preview.TextPane
import com.mohammadjafari.sortview.ui.preview.VideoPane
import com.mohammadjafari.sortview.ui.sort.TypeCard
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full-screen preview dialog coordinator (decomposed in Phase 4D).
 *
 * Media/document/action panes live under `ui/preview/`; pure classification,
 * PDF scaling, bounded text reading, and time formatting live in `:core:model`
 * (`SortLogic.kt`).
 */
@Composable
fun PreviewDialog(
    vm: SortViewModel,
    file: SortFile,
    thumbGeneration: Int,
) {
    Dialog(
        onDismissRequest = { vm.closePreview() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { vm.closePreview() }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_cancel))
                        }
                        Text(
                            text = file.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                val videoResolved by produceState<Boolean?>(null, file.path) {
                    value = withContext(Dispatchers.IO) { playsAsVideo(File(file.path), file.ext) }
                }
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    when (resolvePreviewKind(videoResolved, file.ext, file.group)) {
                        PreviewKind.VIDEO -> VideoPane(file)
                        PreviewKind.LOADING ->
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                TypeCard(file, Modifier.fillMaxWidth(0.7f).height(240.dp))
                            }
                        PreviewKind.AUDIO -> AudioPane(file)
                        PreviewKind.IMAGE -> ImagePane(file)
                        PreviewKind.PDF -> PdfPagerPane(file)
                        PreviewKind.TEXT -> TextPane(file)
                        PreviewKind.STATIC -> StaticPane(
                            file = file,
                            thumbGeneration = thumbGeneration,
                            onLoadThumbnail = { target, reqPx -> vm.loadThumbnail(target, reqPx) },
                        )
                    }
                }

                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        OpenWithSystemButton(vm, file)
                    }
                }
            }
        }
    }
}
