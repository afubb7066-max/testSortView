package com.mohammadjafari.sortview.core.model

/** Stable IDs and normalization rules for user-pinned operational actions on the feed rail. */
object FeedShortcutPreferences {
    const val MAX_PINNED = 5

    const val FIRST_FILE = "first_file"
    const val LAST_FILE = "last_file"
    /** Legacy persisted ID: Send is a fixed core control and is intentionally excluded from ALL_IDS. */
    const val SEND_TO_CATEGORY = "send_to_category"
    const val TOGGLE_SOUND = "toggle_sound"
    const val TOGGLE_REVIEWED = "toggle_reviewed"
    const val RANGE_FROM_START = "range_from_start"
    const val RANGE_THROUGH_END = "range_through_end"
    const val RANGE_ANCHOR = "range_anchor"
    const val OPEN_WITH = "open_with"

    /** Default to three high-value actions; first navigation can stay in the header, while last is rail-only. */
    val DEFAULTS = listOf(TOGGLE_SOUND, TOGGLE_REVIEWED, RANGE_ANCHOR)

    /** All actions offered by the shortcut picker, in its canonical display order. */
    val ALL_IDS = listOf(
        FIRST_FILE,
        LAST_FILE,
        RANGE_FROM_START,
        RANGE_THROUGH_END,
        RANGE_ANCHOR,
        TOGGLE_SOUND,
        TOGGLE_REVIEWED,
        OPEN_WITH,
    )

    private val KNOWN_IDS = ALL_IDS.toSet()

    /** Drop stale/unknown IDs and duplicates while preserving the user's chosen order. */
    fun normalize(ids: List<String>): List<String> = ids.asSequence()
        .filter { it in KNOWN_IDS }
        .distinct()
        .take(MAX_PINNED)
        .toList()

    /** Move one normalized pin to another valid slot; invalid positions leave the order unchanged. */
    fun move(ids: List<String>, fromIndex: Int, toIndex: Int): List<String> {
        val result = normalize(ids).toMutableList()
        if (fromIndex !in result.indices || toIndex !in result.indices || fromIndex == toIndex) return result
        result.add(toIndex, result.removeAt(fromIndex))
        return result
    }
}
