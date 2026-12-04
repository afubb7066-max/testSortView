package com.mohammadjafari.sortview.core.model

/**
 * One category — the exact desktop JSON shape {"name": str, "path": str}
 * (compatibility contract #2). Round-trips with desktop config.json and
 * category sets (category_sets) untouched.
 *
 * Lives in `:core:model` so core/UI models never depend on the `data` layer.
 */
data class Category(val name: String, val path: String)

/**
 * Port of normalize_categories (main.py L1314): empty names become
 * "Untitled", entries with an empty path are dropped, duplicates collapse
 * by the (name.lower(), path) key. Order is preserved.
 */
fun normalizeCategories(categories: List<Category>): List<Category> {
    val cleaned = mutableListOf<Category>()
    val seen = HashSet<Pair<String, String>>()
    for (item in categories) {
        val name = item.name.trim().ifEmpty { "Untitled" }
        val path = item.path.trim()
        if (path.isEmpty()) continue
        val key = name.lowercase() to path
        if (key in seen) continue
        seen.add(key)
        cleaned.add(Category(name, path))
    }
    return cleaned
}
