package com.mohammadjafari.sortview.ui.feed

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * State holder owning the feed screen's single shared [ExoPlayer] instance,
 * its error/paused/playingPath state, lifecycle pause/resume, and helpers.
 */
@Stable
internal class FeedPlayerState(val player: ExoPlayer) {
    var playerFailed by mutableStateOf(false)
    var playingPath by mutableStateOf<String?>(null)
    var pausedNow by mutableStateOf(false)
    var resumePlayback by mutableStateOf(false)

    fun togglePlay() {
        if (player.isPlaying) player.pause() else player.play()
    }

    fun seekBy(seconds: Int) {
        val dur = player.duration
        val target = player.currentPosition + seconds * 1000L
        player.seekTo(if (dur > 0) target.coerceIn(0L, dur) else target.coerceAtLeast(0L))
    }

    /** Detaches the current file handle before a move/transfer starts. */
    fun releaseCurrentFile() {
        player.pause()
        player.clearMediaItems()
        playingPath = null
        resumePlayback = false
    }
}

/**
 * Creates, wires, and disposes the shared feed [ExoPlayer] across lifecycle
 * events, preferences (`soundOn`, `loop`, `autoplay`), `speed2x`, preview
 * pauses, and settled-page media changes.
 */
@Composable
internal fun rememberFeedPlayerState(
    settledPage: Int,
    settledFile: SortFile?,
    settledIsMedia: Boolean,
    soundOn: Boolean,
    loop: Boolean,
    autoplay: Boolean,
    speed2x: Boolean,
    previewOpen: Boolean,
): FeedPlayerState {
    val context = LocalContext.current
    val state = remember {
        val exo = ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
        }
        FeedPlayerState(exo)
    }

    DisposableEffect(state) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                state.playerFailed = true
            }
        }
        state.player.addListener(listener)
        onDispose {
            state.player.removeListener(listener)
            state.player.release()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    state.resumePlayback = state.player.isPlaying
                    state.player.pause()
                }
                Lifecycle.Event.ON_RESUME -> if (state.resumePlayback) state.player.play()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state, soundOn) { state.player.volume = if (soundOn) 1f else 0f }
    LaunchedEffect(state, loop) {
        state.player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }
    LaunchedEffect(state, speed2x) { state.player.setPlaybackSpeed(if (speed2x) 2f else 1f) }
    LaunchedEffect(state, previewOpen) { if (previewOpen) state.player.pause() }

    LaunchedEffect(state) {
        while (isActive) {
            state.pausedNow = !state.player.isPlaying
            delay(400)
        }
    }

    LaunchedEffect(settledPage, settledFile?.path, settledIsMedia, autoplay) {
        state.playerFailed = false
        val f = settledFile
        if (f == null || !settledIsMedia) {
            state.releaseCurrentFile()
        } else if (state.playingPath != f.path) {
            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(
                    if (f.group == MediaGroup.AUDIO) C.AUDIO_CONTENT_TYPE_MUSIC
                    else C.AUDIO_CONTENT_TYPE_MOVIE,
                )
                .build()
            state.player.setAudioAttributes(attrs, true)
            state.player.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(f.path))))
            state.player.prepare()
            state.playingPath = f.path
            state.resumePlayback = autoplay
            if (autoplay) state.player.play() else state.player.pause()
        }
    }

    return state
}
