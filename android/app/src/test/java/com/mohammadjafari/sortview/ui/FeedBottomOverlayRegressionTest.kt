package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.ui.feed.FeedBottomOverlay
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w480dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED)
class FeedBottomOverlayRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bottomOverlayReportsItsMeasuredDockHeight() {
        val measuredHeight = mutableIntStateOf(0)
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    FeedBottomOverlay(
                        snackbar = androidx.compose.material3.SnackbarHostState(),
                        player = null,
                        playerFailed = false,
                        currentIsMedia = false,
                        currentFile = null,
                        leftCat = null,
                        rightCat = null,
                        showQuickDock = true,
                        quickCats = listOf(Category("Photos", "/photos")),
                        categoryAvatars = emptyMap(),
                        onSendCategory = {},
                        onLongPressCategory = {},
                        onHeightMeasured = { measuredHeight.intValue = it },
                    )
                }
            }
        }

        composeRule.runOnIdle { assertTrue("Bottom stack should report a real measured height", measuredHeight.intValue > 0) }
    }


}
