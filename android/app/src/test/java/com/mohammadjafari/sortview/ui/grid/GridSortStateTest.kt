package com.mohammadjafari.sortview.ui.grid

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.data.session.FolderSession
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.ui.feed.FeedSortMode
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w480dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED)
class GridSortStateTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun changingFolderSortKeepsTheFirstVisibleFileAsTheGridAnchor() {
        val files = (0 until 12).map { index ->
            val name = index.toString().padStart(2, '0')
            SortFile("/grid/item-$name.bin", "item-$name.bin", MediaGroup.OTHER)
        }
        val session = mutableStateOf(
            FolderSession(folderPath = "/grid", volumeId = "volume", sortMode = "name"),
        )
        lateinit var gridState: androidx.compose.foundation.lazy.grid.LazyGridState
        lateinit var scrollToAnchor: () -> Unit

        composeRule.setContent {
            val state = rememberLazyGridState()
            val scope = rememberCoroutineScope()
            gridState = state
            scrollToAnchor = { scope.launch { state.scrollToItem(5) } }
            val sorted = rememberGridSortState(
                sourceFiles = files,
                session = session.value,
                gridState = state,
                isScanning = false,
                refreshGeneration = 0,
                sortFiles = { input, mode, _ ->
                    if (mode == FeedSortMode.NAME) input.sortedBy { it.name }
                    else input.sortedByDescending { it.name }
                },
            )
            LazyVerticalGrid(columns = GridCells.Fixed(1), state = state) {
                items(sorted.files, key = { it.path }) { file ->
                    Text(file.name, modifier = Modifier.height(120.dp))
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle { scrollToAnchor() }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(files[5].path, gridState.layoutInfo.visibleItemsInfo.first().key)
        }

        composeRule.runOnIdle { session.value = session.value.copy(sortMode = "type") }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(6, gridState.firstVisibleItemIndex)
            assertEquals(files[5].path, gridState.layoutInfo.visibleItemsInfo.first().key)
        }
    }
}
