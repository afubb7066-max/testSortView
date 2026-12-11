package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.DateSubfolderFormat
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.Paths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/** Focused owner of category-related android_prefs.json settings and avatar paths. */
internal class FeedCategoryBookkeeping(
    private val scope: CoroutineScope,
    private val current: () -> FeedPrefs,
    private val save: (FeedPrefs) -> Unit,
) {
    fun setDefaultDateSubfolderFormat(format: String) {
        val normalized = DateSubfolderFormat.fromStorageKey(format).name
        save(current().copy(defaultDateSubfolderFormat = normalized))
    }

    fun setDateSubfolderFormat(categoryPath: String, format: String?) {
        val key = Paths.normalizedPath(categoryPath)
        if (key.isEmpty()) return
        val prefs = current()
        val formats = prefs.categoryDateSubfolderFormats.toMutableMap()
        if (format == null) formats.remove(key)
        else formats[key] = DateSubfolderFormat.fromStorageKey(format).name
        save(prefs.copy(categoryDateSubfolderFormats = formats))
    }

    fun effectiveDateSubfolderFormat(categoryPath: String): String {
        val prefs = current()
        return prefs.categoryDateSubfolderFormats[Paths.normalizedPath(categoryPath)]
            ?: prefs.defaultDateSubfolderFormat
    }

    fun forgetCategory(path: String) {
        val prefs = current()
        val avatar = prefs.categoryAvatars.entries
            .firstOrNull { Paths.samePath(File(it.key), File(path)) }
            ?.value
        save(
            prefs.copy(
                quickCategories = prefs.quickCategories.filterNot { Paths.samePath(File(it), File(path)) },
                swipeLeftPath = prefs.swipeLeftPath?.takeUnless { Paths.samePath(File(it), File(path)) },
                swipeRightPath = prefs.swipeRightPath?.takeUnless { Paths.samePath(File(it), File(path)) },
                categoryAvatars = prefs.categoryAvatars.filterNot {
                    Paths.samePath(File(it.key), File(path))
                },
                categoryDateSubfolderFormats = prefs.categoryDateSubfolderFormats.filterNot {
                    Paths.samePath(File(it.key), File(path))
                },
            ),
        )
        avatar?.let(::deleteLater)
    }

    /** Transfer a date-layout override to the normalized path after a category edit. */
    fun moveDateSubfolderFormat(oldPath: String, newPath: String) {
        val oldKey = Paths.normalizedPath(oldPath)
        val newKey = Paths.normalizedPath(newPath)
        if (oldKey.isEmpty() || newKey.isEmpty() || oldKey == newKey) return
        val prefs = current()
        val oldEntry = prefs.categoryDateSubfolderFormats.entries
            .firstOrNull { Paths.normalizedPath(it.key) == oldKey } ?: return
        val formats = prefs.categoryDateSubfolderFormats
            .filterKeys { Paths.normalizedPath(it) != oldKey }
            .toMutableMap()
        formats[newKey] = DateSubfolderFormat.fromStorageKey(oldEntry.value).name
        save(prefs.copy(categoryDateSubfolderFormats = formats))
    }

    fun clearAvatar(categoryPath: String) {
        val prefs = current()
        val avatar = prefs.categoryAvatars[categoryPath] ?: return
        save(prefs.copy(categoryAvatars = prefs.categoryAvatars - categoryPath))
        deleteLater(avatar)
    }

    fun recordAvatar(categoryPath: String, avatarFile: String) {
        val prefs = current()
        prefs.categoryAvatars[categoryPath]
            ?.takeIf { it != avatarFile }
            ?.let(::deleteNow)
        save(prefs.copy(categoryAvatars = prefs.categoryAvatars + (categoryPath to avatarFile)))
    }

    private fun deleteLater(path: String) {
        scope.launch(Dispatchers.IO) { deleteNow(path) }
    }

    private fun deleteNow(path: String) {
        try {
            File(path).delete()
        } catch (_: Exception) {
        }
    }
}
