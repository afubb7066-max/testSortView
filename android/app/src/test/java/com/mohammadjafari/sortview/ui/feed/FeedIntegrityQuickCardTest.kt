package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.probe.IntegrityFinding
import com.mohammadjafari.sortview.media.probe.IntegrityStatus
import com.mohammadjafari.sortview.media.probe.IntegrityScanState
import com.mohammadjafari.sortview.media.probe.ProbeDepth
import com.mohammadjafari.sortview.media.probe.ProbeReason
import com.mohammadjafari.sortview.media.probe.ProbeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class FeedIntegrityQuickCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun onlyEnabledQuickScanFindingsForTheVisiblePathAreReturned() {
        val finding = corruptFinding()
        val quickState = IntegrityScanState(depth = ProbeDepth.QUICK, definitelyCorrupt = listOf(finding))
        val deepState = quickState.copy(depth = ProbeDepth.DEEP)

        assertSame(finding, autoQuickScanFindingForPath(quickState, finding.path, enabled = true))
        assertNull(autoQuickScanFindingForPath(quickState, finding.path, enabled = false))
        assertNull(autoQuickScanFindingForPath(quickState, "/other/file.jpg", enabled = true))
        assertNull(autoQuickScanFindingForPath(deepState, finding.path, enabled = true))
    }

    @Test
    fun quickFindingCardOffersSendAndIgnoreActions() {
        val sendCalls = mutableIntStateOf(0)
        val ignoreCalls = mutableIntStateOf(0)
        composeRule.setContent {
            MaterialTheme {
                Box {
                    FeedIntegrityQuickCard(
                        finding = corruptFinding(),
                        bottomStackHeight = 160.dp,
                        onSendToCategory = { sendCalls.intValue++ },
                        onIgnore = { ignoreCalls.intValue++ },
                    )
                }
            }
        }

        composeRule.onNodeWithTag(FEED_INTEGRITY_QUICK_CARD_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Send to category").performClick()
        composeRule.onNodeWithText("Ignore").performClick()
        composeRule.runOnIdle {
            assertEquals(1, sendCalls.intValue)
            assertEquals(1, ignoreCalls.intValue)
        }
    }

    @Test
    fun automaticQuickScanIndicatorIsTappableAndShowsRunningState() {
        val clicks = mutableIntStateOf(0)
        composeRule.setContent {
            MaterialTheme {
                Box {
                    FeedAutoQuickScanIndicator(
                        enabled = true,
                        state = IntegrityScanState(running = true, depth = ProbeDepth.QUICK, scanned = 2, total = 10),
                        onClick = { clicks.intValue++ },
                    )
                }
            }
        }

        composeRule.onNodeWithTag(FEED_AUTO_QUICK_SCAN_INDICATOR_TAG).assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Automatic Quick Scan · 2 / 10 checked").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(1, clicks.intValue) }
    }

    private fun corruptFinding() = IntegrityFinding(
        path = "/media/broken.jpg",
        name = "broken.jpg",
        sizeBytes = 0L,
        lastModified = 1L,
        result = ProbeResult(
            kind = MediaGroup.IMAGE,
            status = IntegrityStatus.DEFINITELY_CORRUPT,
            reason = ProbeReason.ZERO_BYTES,
        ),
    )
}
