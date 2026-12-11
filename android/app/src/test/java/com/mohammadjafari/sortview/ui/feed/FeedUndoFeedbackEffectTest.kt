package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.statusOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FeedUndoFeedbackEffectTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun replacesIndefiniteProgressWithTheLocalizedUndoResult() {
        val state = kotlinx.coroutines.flow.MutableStateFlow(SortUiState())
        val snackbar = SnackbarHostState()
        val context = RuntimeEnvironment.getApplication()

        composeRule.setContent {
            MaterialTheme {
                Box {
                    SnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter))
                    FeedUndoFeedbackEffect(state, snackbar)
                }
            }
        }

        composeRule.runOnIdle {
            state.value = state.value.copy(
                undoActive = true,
                status = statusOf(MsgKey.MSG_UNDOING_LAST_MOVE),
            )
        }
        composeRule.waitUntil(5_000) {
            snackbar.currentSnackbarData?.visuals?.message == context.getString(R.string.msg_undoing_last_move)
        }

        composeRule.runOnIdle {
            state.value = state.value.copy(
                undoActive = false,
                status = statusOf(MsgKey.MSG_UNDONE_BACK_N, "n" to 110),
            )
        }
        val expected = context.getString(R.string.msg_undone_back_n).replace("{n}", "110")
        composeRule.waitUntil(5_000) {
            snackbar.currentSnackbarData?.visuals?.message == expected
        }
        composeRule.runOnIdle {
            assertEquals(expected, snackbar.currentSnackbarData?.visuals?.message)
        }
    }
}
