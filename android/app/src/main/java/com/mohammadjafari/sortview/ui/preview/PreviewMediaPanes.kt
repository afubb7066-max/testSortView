package com.mohammadjafari.sortview.ui.preview

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.formatPlaybackPositionMs
import com.mohammadjafari.sortview.ui.SortFile
import com.mohammadjafari.sortview.ui.sort.TypeCard
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Embedded looping Media3/ExoPlayer video pane with error & stop fallback to [TypeCard]. */
@Composable
internal fun VideoPane(file: SortFile) {
    val context = LocalContext.current
    val item = remember(file.path) { MediaItem.fromUri(Uri.fromFile(File(file.path))) }
    val player = remember(file.path) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(item)
            repeatMode = Player.REPEAT_MODE_ONE
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(file.path) {
        onDispose { player.release() }
    }

    var failed by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    var stopped by remember { mutableStateOf(false) }
    val showCard = stopped || failed

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            if (showCard) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    TypeCard(file, Modifier.fillMaxWidth(0.7f).height(240.dp))
                }
            } else {
                AndroidView(
                    factory = { ctx -> PlayerView(ctx).apply { useController = false } },
                    update = { it.player = player },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (failed) {
                Text(
                    text = stringResource(R.string.err_video_playback_failed),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                )
            }
        }
        PlaybackControls(
            player = player,
            stopped = showCard,
            onRestart = {
                failed = false
                stopped = false
                player.setMediaItem(item)
                player.prepare()
                player.play()
            },
            onStop = {
                player.stop()
                player.clearMediaItems()
                stopped = true
            },
        )
    }
}

/** Embedded looping audio pane keeping the gradient [TypeCard] visible during playback. */
@Composable
internal fun AudioPane(file: SortFile) {
    val context = LocalContext.current
    val item = remember(file.path) { MediaItem.fromUri(Uri.fromFile(File(file.path))) }
    val player = remember(file.path) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(item)
            repeatMode = Player.REPEAT_MODE_ONE
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(file.path) {
        onDispose { player.release() }
    }

    var failed by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    var stopped by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            TypeCard(file, Modifier.fillMaxWidth(0.7f).height(240.dp))
            if (failed) {
                Text(
                    text = stringResource(R.string.err_audio_playback_failed),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                )
            }
        }
        PlaybackControls(
            player = player,
            stopped = stopped,
            onRestart = {
                failed = false
                stopped = false
                player.setMediaItem(item)
                player.prepare()
                player.play()
            },
            onStop = {
                player.stop()
                player.clearMediaItems()
                stopped = true
            },
        )
    }
}

/** Play/Pause (or Restart after Stop), Stop, and seek slider synced every 400 ms. */
@Composable
private fun PlaybackControls(
    player: Player,
    stopped: Boolean,
    onRestart: () -> Unit,
    onStop: () -> Unit,
) {
    var playing by remember { mutableStateOf(player.isPlaying) }
    var positionMs by remember { mutableStateOf(0f) }
    var draggingMs by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player) {
        while (isActive) {
            playing = player.isPlaying
            if (draggingMs == null) {
                positionMs = if (player.duration > 0) player.currentPosition.toFloat() else 0f
            }
            delay(400)
        }
    }
    val durationMs = if (player.duration > 0) player.duration.toFloat() else 0f

    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (durationMs > 0f) {
                Slider(
                    value = (draggingMs ?: positionMs).coerceIn(0f, durationMs),
                    onValueChange = { draggingMs = it },
                    onValueChangeFinished = {
                        draggingMs?.let { player.seekTo(it.toLong()) }
                        draggingMs = null
                    },
                    valueRange = 0f..durationMs,
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = formatPlaybackPositionMs((draggingMs ?: positionMs).toLong()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = formatPlaybackPositionMs(durationMs.toLong()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (stopped) {
                    TextButton(onClick = onRestart) {
                        Text(stringResource(R.string.btn_play))
                    }
                } else {
                    TextButton(onClick = {
                        if (playing) player.pause() else player.play()
                    }) {
                        Text(stringResource(if (playing) R.string.btn_pause else R.string.btn_play))
                    }
                }
                TextButton(onClick = onStop) {
                    Text(stringResource(R.string.btn_stop))
                }
            }
        }
    }
}
