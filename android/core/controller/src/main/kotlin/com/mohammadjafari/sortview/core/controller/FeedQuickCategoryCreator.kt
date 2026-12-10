package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.QuickCategoryAddResult
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.normalizeCategories
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.Paths
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/** Isolated quick-create logic keeps [FeedController] focused on feed state and sends. */
internal class FeedQuickCategoryCreator(
    private val state: MutableStateFlow<SortUiState>,
    private val config: ConfigPort,
    private val destinationValidator: DestinationPathValidator,
) {
    /** Create a category at the exact destination entered or picked by the user. */
    fun add(name: String, destinationPath: String): QuickCategoryAddResult {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return QuickCategoryAddResult.EMPTY_NAME
        val categoryName = Paths.safeFilenameStem(trimmedName)
        val rawPath = destinationPath.trim()
        if (rawPath.isEmpty()) return QuickCategoryAddResult.EMPTY_DESTINATION

        val target = File(rawPath)
        if (!destinationValidator.isValidDestination(target)) return QuickCategoryAddResult.INVALID_DESTINATION
        val targetPath = try {
            target.canonicalPath
        } catch (_: Exception) {
            target.absolutePath
        }
        val targetFile = File(targetPath)
        val current = state.value
        val exists = current.categories.any {
            Paths.samePath(File(it.path), targetFile) || it.name.equals(categoryName, ignoreCase = true)
        }
        if (exists) return QuickCategoryAddResult.DUPLICATE
        state.update {
            it.copy(
                categories = normalizeCategories(it.categories + Category(categoryName, targetPath)),
                invalidCategoryPaths = it.invalidCategoryPaths - targetPath,
                status = statusOf(MsgKey.MSG_CATEGORY_ADDED),
            )
        }
        config.saveConfig()
        return QuickCategoryAddResult.ADDED
    }
}
