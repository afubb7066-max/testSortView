package com.mohammadjafari.sortview.ui

import com.mohammadjafari.sortview.fs.Filters

/**
 * v1.3.1: the tail of every undo used to re-run the FULL folder scan just
 * so the restored file(s) reappeared in the feed — on a big folder that
 * meant seconds of an empty screen (the scan blanks the list first) and a
 * wiped thumbnail cache per single restored file. The merge below puts the
 * restored entries straight into the live list: O(n log n) on an already
 * warm list, nothing flashes, nothing is re-decoded.
 *
 * Pure + JVM-testable, like the rest of the small ui/ helpers (the sort
 * contract must match scanFolder exactly — [Filters.compare]).
 */
object FeedRestoreMerger {

    /**
     * Merge [added] into [existing] and return the sorted list.
     *
     *  - a path already present in [existing] is never duplicated (the
     *    transfer path removed the file from the list when it finished —
     *    but a cancelled settle or a same-path re-send can race the undo);
     *  - a path in [hiddenPaths] is dropped (the UI hides in-flight sends
     *    and unhides them itself the moment the user presses Undo);
     *  - the result is re-sorted with [Filters.compare] under [mode], the
     *    exact comparator the scanner uses, so the list never jumps;
     *  - when nothing changes the ORIGINAL [existing] instance is returned
     *    (a no-op stays a no-op for Compose state equality).
     */
    fun merge(
        existing: List<SortFile>,
        added: List<SortFile>,
        mode: Filters.Mode,
        hiddenPaths: Set<String> = emptySet(),
    ): List<SortFile> {
        if (added.isEmpty()) return existing
        val seen = existing.mapTo(mutableSetOf()) { it.path }
        val out = existing.toMutableList()
        for (f in added) {
            if (f.path in seen) continue
            if (f.path in hiddenPaths) continue
            seen.add(f.path)
            out.add(f)
        }
        if (out.size == existing.size) return existing
        return out.sortedWith { a, b -> Filters.compare(a.name, b.name, mode) }
    }
}
