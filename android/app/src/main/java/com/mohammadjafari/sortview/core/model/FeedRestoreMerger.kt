package com.mohammadjafari.sortview.core.model

import com.mohammadjafari.sortview.fs.Filters

/**
 * Pure sorted-list merger used when undoing moves so restored entries return
 * straight into the live list without re-running a full folder scan.
 *
 * Sort order matches [Filters.compare] under [mode] identically to the scanner.
 */
object FeedRestoreMerger {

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
