package com.mohammadjafari.sortview.ui.feed

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.mohammadjafari.sortview.R

internal enum class FeedUiMode { Normal, Immersive }

internal fun feedChromeVisible(mode: FeedUiMode, peeking: Boolean, modalOpen: Boolean): Boolean =
    mode == FeedUiMode.Normal && !peeking && !modalOpen

internal fun shouldResetFeedUiMode(modalOpen: Boolean, rangeBannerActive: Boolean): Boolean =
    modalOpen || rangeBannerActive

internal fun modeAfterTransientUi(mode: FeedUiMode, transientUiOpen: Boolean): FeedUiMode =
    if (transientUiOpen) FeedUiMode.Normal else mode

@Composable
internal fun FeedChromeVisibility(
    mode: FeedUiMode,
    peeking: Boolean,
    modalOpen: Boolean,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = feedChromeVisible(mode, peeking, modalOpen),
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(150)),
        label = "feed chrome",
    ) {
        content()
    }
}

/** Keep a 48 dp TalkBack target while rendering the always-available exit affordance softly. */
@Composable
internal fun BoxScope.FeedImmersiveExitButton(onExit: () -> Unit) {
    IconButton(
        onClick = onExit,
        modifier = Modifier
            .align(Alignment.TopEnd)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(4.dp)
            .size(48.dp)
            .graphicsLayer(alpha = 0.42f)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.85f)),
    ) {
        Icon(
            Icons.Filled.Close,
            contentDescription = stringResource(R.string.feed_exit_fullscreen),
            tint = Color.White,
        )
    }
}

/** Hides system bars only for Immersive, restoring prior window state on pause and disposal. */
@Composable
internal fun FeedImmersiveSystemBars(immersive: Boolean) {
    val view = LocalView.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(view, context) { context.findActivity() ?: view.context.findActivity() }
    val window = activity?.window

    DisposableEffect(window, view, lifecycleOwner, immersive) {
        if (!immersive || window == null) {
            onDispose { }
        } else {
            val controller = WindowInsetsControllerCompat(window, view)
            val previousBehavior = controller.systemBarsBehavior
            val initialInsets = ViewCompat.getRootWindowInsets(view)
            val statusBarsWereVisible = initialInsets?.isVisible(WindowInsetsCompat.Type.statusBars()) ?: true
            val navigationBarsWereVisible = initialInsets?.isVisible(WindowInsetsCompat.Type.navigationBars()) ?: true
            val previousCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes.layoutInDisplayCutoutMode
            } else {
                0
            }

            fun setCutoutMode(value: Int) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = value }
                }
            }

            fun enterImmersive() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    setCutoutMode(android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES)
                }
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }

            fun restoreWindow() {
                if (statusBarsWereVisible) controller.show(WindowInsetsCompat.Type.statusBars())
                else controller.hide(WindowInsetsCompat.Type.statusBars())
                if (navigationBarsWereVisible) controller.show(WindowInsetsCompat.Type.navigationBars())
                else controller.hide(WindowInsetsCompat.Type.navigationBars())
                controller.systemBarsBehavior = previousBehavior
                setCutoutMode(previousCutoutMode)
            }

            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> restoreWindow()
                    Lifecycle.Event.ON_RESUME -> enterImmersive()
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            enterImmersive()
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                restoreWindow()
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
