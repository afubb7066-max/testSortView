package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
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
class FeedFilterSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sheetShowsEveryPresetAndAppliesTheSelectedSizeAndDateSource() {
        val applied = mutableStateOf<FeedQualityFilterSelection?>(null)
        val dismissed = mutableIntStateOf(0)
        val labels = listOf(
            "<100KB", "<1MB", ">10MB", ">50MB", ">200MB",
            "720p+", "1080p+", "4K+", "<5s", "<30s", ">5m",
            "File modified", "Media recorded",
        )
        composeRule.setContent {
            MaterialTheme {
                FeedFilterSheet(
                    selection = FeedQualityFilterSelection(),
                    onApply = { applied.value = it },
                    onDismiss = { dismissed.intValue++ },
                )
            }
        }

        composeRule.onNodeWithTag(FEED_FILTER_SHEET_TAG).assertIsDisplayed()
        labels.forEach { label ->
            composeRule.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
        composeRule.onNodeWithText("<100KB").performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithText("Media recorded").performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithText("Apply").performScrollTo().performClick()

        composeRule.runOnIdle {
            assertEquals(FeedSizePreset.UNDER_100_KB, applied.value?.size)
            assertEquals(FeedQualityDateSource.MEDIA_RECORDED, applied.value?.dateSource)
            assertEquals(1, dismissed.intValue)
        }
    }

    @Test
    fun activeFilterChipCanOpenTheSheetOrClearAllAndProbeBannerCanRetry() {
        val opened = mutableIntStateOf(0)
        val cleared = mutableIntStateOf(0)
        val retried = mutableIntStateOf(0)
        composeRule.setContent {
            MaterialTheme {
                Box {
                    FeedQualityFilterActiveBar(
                        selection = FeedQualityFilterSelection(size = FeedSizePreset.UNDER_1_MB),
                        topPadding = 104.dp,
                        onOpen = { opened.intValue++ },
                        onClear = { cleared.intValue++ },
                    )
                    FeedQualityProbeBanner(
                        running = false,
                        paused = false,
                        failed = true,
                        cancelled = false,
                        scanned = 3,
                        total = 4,
                        pendingCount = 1,
                        retryEnabled = true,
                        onRetry = { retried.intValue++ },
                    )
                }
            }
        }

        composeRule.onNodeWithText("Filters (1)").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Clear all filters").performClick()
        composeRule.onNodeWithText("Probe failed · 1 waiting").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()
        composeRule.runOnIdle {
            assertTrue(opened.intValue == 1)
            assertEquals(1, cleared.intValue)
            assertEquals(1, retried.intValue)
        }
    }
}
