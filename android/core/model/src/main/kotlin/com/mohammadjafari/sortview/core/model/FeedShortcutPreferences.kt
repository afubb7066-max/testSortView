package com.mohammadjafari.sortview.core.model

/** Stable IDs and normalization rules for user-pinned operational actions on the feed rail. */
object FeedShortcutPreferences {
    const val MAX_PINNED = 5

    const val FIRST_FILE = "first_file"
    const val LAST_FILE = "last_file"
    const val SEND_TO_CATEGORY = "send_to_category"
    const val TOGGLE_SOUND = "toggle_sound"
    const val TOGGLE_REVIEWED = "toggle_reviewed"
    const val RANGE_FROM_START = "range_from_start"
    const val RANGE_THROUGH_END = "range_through_end"
    const val RANGE_ANCHOR = "range_anchor"
    const val OPEN_WITH = "open_with"

    /** Default to three high-value actions; the first/last navigation remains in the header until pinned. */
    val DEFAULTS = listOf(TOGGLE_SOUND, TOGGLE_REVIEWED, RANGE_ANCHOR)

    /** All actions offered by the shortcut picker, in its canonical display order. */
    val ALL_IDS = listOf(
        FIRST_FILE,
        LAST_FILE,
        SEND_TO_CATEGORY,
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
}
