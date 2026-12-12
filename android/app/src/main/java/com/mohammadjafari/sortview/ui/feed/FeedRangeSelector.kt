package com.mohammadjafari.sortview.ui.feed

/** Immutable path/order snapshot captured when an anchored range starts. */
data class FeedRangeAnchor internal constructor(
    val pathSnapshot: List<String>,
    val anchorIndex: Int,
)

/** Pure result for a range operation; the UI maps cancellations to a banner. */
sealed interface FeedRangeSelectionResult {
    data class Selected(val paths: List<String>) : FeedRangeSelectionResult
    data class Cancelled(val reason: FeedRangeCancelReason) : FeedRangeSelectionResult
}

enum class FeedRangeCancelReason {
    FEED_CHANGED,
    INVALID_INDEX,
}

/** Pure helpers over the exact ordered path list displayed by the feed pager. */
object FeedRangeSelector {

    /** Selects the inclusive range from the first item through [currentIndex]. */
    fun fromBeginning(paths: List<String>, currentIndex: Int): List<String> =
        slice(paths, 0, currentIndex)

    /** Selects the inclusive range from [currentIndex] through the last item. */
    fun throughEnd(paths: List<String>, currentIndex: Int): List<String> =
        slice(paths, currentIndex, paths.lastIndex)

    /** Starts a range selection and snapshots the complete ordered path list. */
    fun beginAnchor(paths: List<String>, anchorIndex: Int): FeedRangeAnchor? {
        if (anchorIndex !in paths.indices) return null
        return FeedRangeAnchor(paths.toList(), anchorIndex)
    }

    /**
     * Completes an anchored selection. Any sort/filter/list change invalidates
     * the anchor, so callers can cancel and show the localized change banner.
     */
    fun selectTo(
        anchor: FeedRangeAnchor,
        currentPaths: List<String>,
        currentIndex: Int,
    ): FeedRangeSelectionResult {
        if (currentPaths != anchor.pathSnapshot) {
            return FeedRangeSelectionResult.Cancelled(FeedRangeCancelReason.FEED_CHANGED)
        }
        if (currentIndex !in anchor.pathSnapshot.indices) {
            return FeedRangeSelectionResult.Cancelled(FeedRangeCancelReason.INVALID_INDEX)
        }
        val first = minOf(anchor.anchorIndex, currentIndex)
        val last = maxOf(anchor.anchorIndex, currentIndex)
        return FeedRangeSelectionResult.Selected(anchor.pathSnapshot.subList(first, last + 1).toList())
    }

    /**
     * Keeps a confirmed range from submitting a path which is already hidden or transferring.
     * A null result means the feed changed for some other reason; an empty result is a safe no-op
     * when every selected path is already being sent.
     */
    fun pathsToSend(
        selectedPaths: List<String>,
        currentPaths: List<String>,
        hiddenPaths: Set<String>,
        pendingTransferPaths: Set<String>,
    ): List<String>? {
        val selected = selectedPaths.distinct()
        val visible = currentPaths.toHashSet()
        val alreadySending = hiddenPaths + pendingTransferPaths
        if (selected.any { it !in visible && it !in alreadySending }) return null
        return selected.filter { it in visible && it !in alreadySending }
    }

    private fun slice(paths: List<String>, first: Int, last: Int): List<String> {
        if (first !in paths.indices || last !in paths.indices || first > last) return emptyList()
        return paths.subList(first, last + 1).toList()
    }
}
