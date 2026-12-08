package com.mohammadjafari.sortview.ui.feed

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.mutableStateOf
import com.mohammadjafari.sortview.core.model.Category
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w480dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED)
class FeedRangeSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val category = Category("Personal", "/categories/personal")

    @Test
    fun rangeConfirmationShowsExactCountDestinationAvatarNameAndApproximateSize() {
        val source = tmp.newFolder("range-source")
        val first = File(source, "one.jpg").apply { writeBytes(byteArrayOf(1, 2)) }
        val second = File(source, "two.jpg").apply { writeBytes(byteArrayOf(3, 4, 5)) }
        val sent = mutableStateOf<List<String>?>(null)
        val feedPaths = listOf(first.path, second.path, File(source, "three.jpg").path)

        composeRule.setContent {
            MaterialTheme {
                FeedRangeSheet(
                    feedPaths = feedPaths,
                    currentPage = 1,
                    categories = listOf(category),
                    avatarPaths = emptyMap(),
                    onAnchorCreated = {},
                    onConfirmSend = { paths, _ -> sent.value = paths },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText("From the beginning through this file").performClick()
        composeRule.onNodeWithText("Choose a destination for 2 files").assertIsDisplayed()
        composeRule.onNodeWithText(category.name).performClick()
        composeRule.onNodeWithText("Move this range?").assertIsDisplayed()
        composeRule.onNodeWithText("2 files will be sent to:").assertIsDisplayed()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Approximate total size: 5 B").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Move range").performClick()

        composeRule.runOnIdle { assertEquals(listOf(first.path, second.path), sent.value) }
    }

    @Test
    fun anchorActionSnapshotsTheVisibleFeedAndDismissesItsSheet() {
        val feedPaths = listOf("/feed/a.jpg", "/feed/b.jpg", "/feed/c.jpg")
        val anchor = mutableStateOf<FeedRangeAnchor?>(null)
        val dismissed = mutableStateOf(false)

        composeRule.setContent {
            MaterialTheme {
                FeedRangeSheet(
                    feedPaths = feedPaths,
                    currentPage = 1,
                    categories = listOf(category),
                    avatarPaths = emptyMap(),
                    onAnchorCreated = { anchor.value = it },
                    onConfirmSend = { _, _ -> },
                    onDismiss = { dismissed.value = true },
                )
            }
        }

        composeRule.onNodeWithText("Choose a start and end (A → B)").performClick()
        composeRule.runOnIdle {
            assertEquals(feedPaths, anchor.value?.pathSnapshot)
            assertEquals(1, anchor.value?.anchorIndex)
            assertTrue(dismissed.value)
        }
    }

    @Test
    fun confirmWarnsWhenTheSelectedRangeExceedsTwoHundredFiles() {
        val paths = (0..200).map { "/feed/$it.jpg" }
        composeRule.setContent {
            MaterialTheme {
                FeedRangeSheet(
                    feedPaths = paths,
                    currentPage = 0,
                    categories = listOf(category),
                    avatarPaths = emptyMap(),
                    initialPaths = paths,
                    onAnchorCreated = {},
                    onConfirmSend = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText(category.name).performClick()
        composeRule.onNodeWithText("Large selection: 201 files. Double-check before moving.").assertIsDisplayed()
    }
}
