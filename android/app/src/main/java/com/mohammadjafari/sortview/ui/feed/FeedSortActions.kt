package com.mohammadjafari.sortview.ui.feed

import com.mohammadjafari.sortview.data.session.FolderSession
import com.mohammadjafari.sortview.ui.SortViewModel
import kotlin.random.Random

internal fun applyFeedSortChoice(
    vm: SortViewModel,
    session: FolderSession?,
    tools: FeedToolsUiState,
    mode: FeedSortMode,
    reshuffle: Boolean = false,
) {
    val seed = if (reshuffle) Random.nextLong() else session?.randomSeed ?: 0L
    vm.setFeedSortMode(if (reshuffle) FeedSortMode.RANDOM else mode, seed)
    tools.showSortSheet = false
}
