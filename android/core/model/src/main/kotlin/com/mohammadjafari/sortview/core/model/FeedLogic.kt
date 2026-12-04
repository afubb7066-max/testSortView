package com.mohammadjafari.sortview.core.model

import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File
import java.util.Locale
import kotlin.math.abs

/**
 * Pure-JVM feed presentation & interaction logic extracted out of
 * `FeedScreen` / `FeedScreenParts` / `FeedTypeFilter` (Phase 4A).
 */

/**
 * Maps every [MediaGroup] onto one of the four feed-settings filter chips
 * (`IMAGE`, `VIDEO`, `AUDIO`, `OTHER`). Every non-media group (`DOC`,
 * `ARCHIVE`, `CODE`, `SUB`, `EXE`, `OTHER`) belongs to `OTHER`.
 */
fun typeBucket(group: MediaGroup): String = when (group) {
    MediaGroup.IMAGE -> "IMAGE"
    MediaGroup.VIDEO -> "VIDEO"
    MediaGroup.AUDIO -> "AUDIO"
    else -> "OTHER"
}

/** True when [group] passes the feed type filter (empty filter = all allowed). */
fun typeAllowed(group: MediaGroup, filter: List<String>): Boolean =
    filter.isEmpty() || typeBucket(group) in filter

/**
 * Updates the active feed type-filter chip list when the user taps [group].
 * An empty list represents "all groups allowed"; un-ticking a chip from empty
 * switches to every group except that one.
 */
fun toggleFeedTypeFilter(
    current: List<String>,
    group: String,
    allGroups: List<String>,
): List<String> {
    val selected = current.isEmpty() || group in current
    return when {
        current.isEmpty() && !selected -> current
        current.isEmpty() && selected -> allGroups - group
        group in current -> current - group
        else -> current + group
    }
}

/**
 * Resolves the categories shown in the quick dock: falls back to the first
 * [maxCount] categories when no explicit pins exist, otherwise preserves pin
 * order using canonical path comparison.
 */
fun resolveQuickCategories(
    categories: List<Category>,
    quickCategories: List<String>,
    maxCount: Int,
): List<Category> = if (quickCategories.isEmpty()) {
    categories.take(maxCount)
} else {
    quickCategories.mapNotNull { p ->
        categories.firstOrNull { c -> Paths.samePath(File(c.path), File(p)) }
    }.take(maxCount)
}

/**
 * Filters and sorts categories for the feed send sheet:
 * pinned dock categories first, then highest usage count, preserving config
 * order on ties.
 */
fun sortFeedCategories(
    categories: List<Category>,
    query: String,
    quickCategories: List<String>,
    categoryUsage: Map<String, Int>,
): List<Category> {
    val q = query.trim()
    val base = if (q.isEmpty()) {
        categories
    } else {
        categories.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.path.contains(q, ignoreCase = true)
        }
    }
    return base.sortedWith(
        compareByDescending<Category> { c ->
            quickCategories.indexOfFirst {
                Paths.samePath(File(it), File(c.path))
            } >= 0
        }.thenByDescending { c ->
            categoryUsage.entries
                .firstOrNull { Paths.samePath(File(it.key), File(c.path)) }
                ?.value ?: 0
        },
    )
}

/** Directional sticker text shown while dragging a feed page horizontally. */
fun swipeStickerText(direction: Int, categoryName: String): String =
    (if (direction < 0) "← " else "→ ") + categoryName

/** Normalized horizontal swipe progress in `0f..1f` (reaches `1f` at 35% width). */
fun swipeProgress(swipeX: Float, widthPx: Int): Float =
    (abs(swipeX) / (widthPx.coerceAtLeast(1) * 0.35f)).coerceIn(0f, 1f)

/** `"m:ss"` position text for the seek slider. */
fun formatMediaDurationMs(ms: Long): String {
    val total = (ms / 1000).toInt().coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
