package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.Paths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/** Focused owner of category-related android_prefs.json cleanup and avatar paths. */
internal class FeedCategoryBookkeeping(
    private val scope: CoroutineScope,
    private val current: () -> FeedPrefs,
    private val save: (FeedPrefs) -> Unit,
) {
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
            ),
        )
        avatar?.let(::deleteLater)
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
