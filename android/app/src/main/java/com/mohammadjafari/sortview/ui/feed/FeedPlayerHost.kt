package com.mohammadjafari.sortview.ui.feed

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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

/** State holder for the active player, pool, playback controls and lifecycle. */
@Stable
internal class FeedPlayerState(
    private val context: Context,
    initiallyResumed: Boolean,
) {
    private val pool = FeedPlayerPool(::newPlayerSlot)

    var player by mutableStateOf<ExoPlayer?>(null)
        private set
    var playerFailed by mutableStateOf(false)
        private set
    var playingPath by mutableStateOf<String?>(null)
        private set
    var pausedNow by mutableStateOf(false)
        private set
    var resumePlayback = false
        private set
    var isResumed by mutableStateOf(initiallyResumed)
        private set
    var mediaRevision by mutableIntStateOf(0)
        private set

    private var soundOn = true
    private var loop = true
    private var speed2x = false
    private var desiredActivePath: String? = null
    private var resumeAfterStop: Boolean? = null
    private var stopped = false
    private var disposed = false

    fun togglePlay() {
        val active = player ?: return
        if (active.isPlaying) {
            active.pause()
            resumePlayback = false
        } else {
            active.play()
            resumePlayback = true
        }
    }

    fun seekBy(seconds: Int) {
        val active = player ?: return
        val duration = active.duration
        val target = active.currentPosition + seconds * 1000L
        active.seekTo(if (duration > 0) target.coerceIn(0L, duration) else target.coerceAtLeast(0L))
    }

    /**
     * Detach a file from either pool slot before sending it. The controller's
     * existing 200 ms settle delay then completes before the transfer is queued.
     */
    fun releasePath(path: String) {
        if (pool.activePath == path) {
            resumePlayback = player?.isPlaying == true
            playingPath = null
            playerFailed = false
        }
        pool.releasePath(path)
        mediaRevision++
    }

    fun pauseForPreview() {
        player?.pause()
    }

    fun refreshPausedState() {
        pausedNow = player?.isPlaying != true
    }

    fun updateWindow(
        current: SortFile?,
        next: SortFile?,
        autoplay: Boolean,
        soundEnabled: Boolean,
        loopEnabled: Boolean,
        use2xSpeed: Boolean,
    ) {
        if (!isResumed || disposed) return
        applyPreferences(soundEnabled, loopEnabled, use2xSpeed)

        val restoredPlayState = resumeAfterStop
        val activeChanged = current?.path != desiredActivePath ||
            (current != null && pool.activePath != current.path)
        if (current == null) {
            pool.clearActive()
            player = pool.activePlayer
            playingPath = null
            resumePlayback = false
        } else if (pool.activePath == current.path) {
            player = pool.activePlayer
            playingPath = current.path
        } else {
            val shouldPlay = restoredPlayState
                ?: if (current.path == desiredActivePath) resumePlayback else autoplay
            player = pool.activate(current, shouldPlay)
            playingPath = current.path
            resumePlayback = shouldPlay
        }
        pool.preload(next)
        desiredActivePath = current?.path
        if (restoredPlayState != null) resumeAfterStop = null
        if (activeChanged) playerFailed = pool.activeHasFailed
    }

    fun onPause() {
        if (!isResumed) return
        resumePlayback = player?.isPlaying == true
        pool.pauseAll()
        pausedNow = true
        isResumed = false
    }

    fun onStop() {
        if (stopped || disposed) return
        if (player?.isPlaying == true) resumePlayback = true
        resumeAfterStop = resumePlayback
        stopped = true
        isResumed = false
        pool.onStop()
        clearReleasedState()
    }

    fun onResume() {
        if (disposed) return
        if (stopped) {
            stopped = false
            isResumed = true
            mediaRevision++
        } else if (!isResumed) {
            isResumed = true
            mediaRevision++
            if (resumePlayback) player?.play()
        }
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        isResumed = false
        pool.onDispose()
        clearReleasedState()
    }

    fun applyPreferences(soundEnabled: Boolean, loopEnabled: Boolean, use2xSpeed: Boolean) {
        soundOn = soundEnabled
        loop = loopEnabled
        speed2x = use2xSpeed
        pool.forEachPlayer(::applyPreferencesTo)
    }

    private fun applyPreferencesTo(active: ExoPlayer) {
        active.volume = if (soundOn) 1f else 0f
        active.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        active.setPlaybackSpeed(if (speed2x) 2f else 1f)
    }

    private fun newPlayerSlot(): FeedPlayerSlot<ExoPlayer> {
        val slot = ExoPlayerSlot(context) { failedPlayer ->
            if (player === failedPlayer) playerFailed = true
        }
        applyPreferencesTo(slot.player)
        return slot
    }

    private fun clearReleasedState() {
        player = null
        playingPath = null
        playerFailed = false
        pausedNow = true
    }
}

/** A Media3-backed slot; loading and clearing happen on the player's app thread. */
private class ExoPlayerSlot(
    context: Context,
    private val onError: (ExoPlayer) -> Unit,
) : FeedPlayerSlot<ExoPlayer> {
    override val player: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        )
    }

    private var failed = false
    override val hasFailed: Boolean get() = failed
    private val listener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            failed = true
            onError(player)
        }
    }

    init {
        player.addListener(listener)
    }

    override fun prepare(file: SortFile) {
        failed = false
        val contentType = if (file.group == MediaGroup.AUDIO) {
            C.AUDIO_CONTENT_TYPE_MUSIC
        } else {
            C.AUDIO_CONTENT_TYPE_MOVIE
        }
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(contentType)
                .build(),
            true,
        )
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(file.path))))
        player.prepare()
    }

    override fun play() = player.play()
    override fun pause() = player.pause()
    override fun clear() {
        player.pause()
        player.clearMediaItems()
        failed = false
    }

    override fun release() {
        player.removeListener(listener)
        runCatching { player.pause() }
        runCatching { player.clearMediaItems() }
        runCatching { player.release() }
    }
}

/** Owns and wires the feed's active player plus its one-page media prefetch. */
@Composable
internal fun rememberFeedPlayerState(
    files: List<SortFile>,
    settledPage: Int,
    playsAsMediaVideo: (SortFile) -> Boolean,
    soundOn: Boolean,
    loop: Boolean,
    autoplay: Boolean,
    speed2x: Boolean,
    previewOpen: Boolean,
): FeedPlayerState {
    val context = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = remember(context, lifecycleOwner) {
        FeedPlayerState(
            context = context,
            initiallyResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
        )
    }

    DisposableEffect(lifecycleOwner, state) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> state.onPause()
                Lifecycle.Event.ON_STOP -> state.onStop()
                Lifecycle.Event.ON_RESUME -> state.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            state.dispose()
        }
    }

    val current = files.getOrNull(settledPage)?.takeIf(::isPlayableFeedMedia)
        ?.takeIf { it.group != MediaGroup.VIDEO || playsAsMediaVideo(it) }
    val next = files.getOrNull(settledPage + 1)?.takeIf(::isPlayableFeedMedia)
        ?.takeIf { it.group != MediaGroup.VIDEO || playsAsMediaVideo(it) }
    LaunchedEffect(
        state,
        settledPage,
        current?.path,
        current?.group,
        next?.path,
        next?.group,
        autoplay,
        soundOn,
        loop,
        speed2x,
        state.isResumed,
        state.mediaRevision,
    ) {
        state.updateWindow(current, next, autoplay, soundOn, loop, speed2x)
    }

    LaunchedEffect(state, previewOpen) { if (previewOpen) state.pauseForPreview() }
    LaunchedEffect(state) {
        while (isActive) {
            state.refreshPausedState()
            delay(400)
        }
    }

    return state
}

private fun isPlayableFeedMedia(file: SortFile): Boolean =
    file.group == MediaGroup.VIDEO || file.group == MediaGroup.AUDIO
