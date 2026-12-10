package com.mohammadjafari.sortview.core.model

/** Optional pinned feed actions and normalization rules; fixed control IDs are retained only for migration. */
object FeedShortcutPreferences {
    const val MAX_PINNED = 5

    /** Legacy persisted IDs: first/last navigation is fixed in the top bar and excluded from ALL_IDS. */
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

    /** Default optional pins; Send/Undo and first/last navigation remain fixed outside this list. */
    val DEFAULTS = listOf(TOGGLE_SOUND, TOGGLE_REVIEWED, RANGE_ANCHOR)

    /** All actions offered by the shortcut picker, in its canonical display order. */
    val ALL_IDS = listOf(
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
