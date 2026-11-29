package com.mohammadjafari.sortview.ui

import com.mohammadjafari.sortview.media.MediaGroup

/**
 * v1.3.0 FIX of the v1.2.0 feed type filter: the settings dialog offers
 * four chips (IMAGE / VIDEO / AUDIO / OTHER) while [MediaGroup] has NINE
 * members. `group.name in filter` meant that un-ticking a single chip —
 * say AUDIO — silently dropped every PDF (DOC), archive (ARCHIVE), code
 * (CODE), subtitle (SUB) and EXE file EVEN WITH "Other" still ticked.
 *
 * The fix maps every non-media group onto the "OTHER" bucket before the
 * filter test, so "Other files" really means "everything that is not an
 * image/video/audio". Internal (not private) so the JVM unit tests can
 * pin the mapping.
 */
internal fun typeBucket(group: MediaGroup): String = when (group) {
    MediaGroup.IMAGE -> "IMAGE"
    MediaGroup.VIDEO -> "VIDEO"
    MediaGroup.AUDIO -> "AUDIO"
    else -> "OTHER"
}

/** True when [group] passes the feed type filter (empty filter = all). */
internal fun typeAllowed(group: MediaGroup, filter: List<String>): Boolean =
    filter.isEmpty() || typeBucket(group) in filter
