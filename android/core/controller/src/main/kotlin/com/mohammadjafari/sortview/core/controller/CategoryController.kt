package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.CategoryMenuAction
import com.mohammadjafari.sortview.core.model.SortConstants
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.normalizeCategories
import com.mohammadjafari.sortview.fs.AbsoluteDestinationPathValidator
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.Paths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * v1.5.3 refactor part 4: the category domain extracted from SortViewModel
 * (structure-only move — docs/REFACTOR_PLAN.md).
 *
 * Owns category CRUD/dialog/menu state, reorder and grid-send guards. Config
 * writes go through [ConfigPort], enqueue through [UndoController], and Android
 * avatar decoding through [AvatarImagePort]. Category-set workflows live in
 * [CategorySetController]. Removal asks the feed side to drop its preferences.
 */
class CategoryController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val avatarsDir: File,
    private val avatarImages: AvatarImagePort,
    private val defaultCategoryName: () -> String,
    private val config: ConfigPort,
    private val undo: UndoController,
    private val closePreview: () -> Unit,
    private val forgetCategory: (String) -> Unit,
    private val onAvatarSaved: (categoryPath: String, avatarFile: String) -> Unit,
    private val destinationValidator: DestinationPathValidator = AbsoluteDestinationPathValidator,
    private val onCategoryPathEdited: (oldPath: String, newPath: String) -> Unit = { _, _ -> },
    private val resolveDestinationPath: (sourcePath: String, categoryPath: String) -> String = { _, category -> category },
) {

    // One-shot: ignore hold/repeat and a second press while enqueueing.
    private var lastMoveRequestAt = Double.NEGATIVE_INFINITY
    private var lastKeyShortcutAt = Double.NEGATIVE_INFINITY
    private var moveEnqueuePending = false

    private fun invalidCategoryPaths(categories: List<Category>): List<String> =
        categories.filterNot { destinationValidator.isValidDestination(File(it.path)) }.map { it.path }

    // ---------------- category dialog (main.py L2632-2783) ----------------

    fun startAddCategory() {
        state.update {
            it.copy(
                categoryDialogFor = SortConstants.ADD_CATEGORY,
                categoryDialogError = null,
                categoryDialogName = "",
                categoryDialogPath = "",
            )
        }
    }

    fun startEditCategory(idx: Int) {
        state.update {
            if (idx in it.categories.indices) {
                it.copy(
                    categoryDialogFor = idx,
                    categoryDialogError = null,
                    categoryDialogName = it.categories[idx].name,
                    categoryDialogPath = it.categories[idx].path,
                )
            } else {
                it
            }
        }
    }

    fun dismissCategoryDialog() {
        state.update {
            it.copy(
                categoryDialogFor = null,
                categoryDialogError = null,
                categoryDialogName = null,
                categoryDialogPath = null,
            )
        }
    }

    /** Live field edits (v1.0.2): the dialog fields bind to the state. */
    fun updateCategoryDialogName(name: String) {
        state.update { it.copy(categoryDialogName = name) }
    }

    fun updateCategoryDialogPath(path: String) {
        state.update { it.copy(categoryDialogPath = path) }
    }

    fun submitCategoryDialog(name: String, path: String) {
        val st = state.value
        val idx = st.categoryDialogFor ?: return
        val n = name.trim().ifEmpty { defaultCategoryName() }
        val p = path.trim()
        if (p.isEmpty()) {
            state.update { it.copy(categoryDialogError = statusOf(MsgKey.ERR_PATH_EMPTY)) }
            return
        }
        // Only absolute paths are accepted, or a relative path would scatter
        // files who knows where (desktop L2659-2667).
        if (!File(p).isAbsolute) {
            state.update {
                it.copy(categoryDialogError = statusOf(MsgKey.ERR_PATH_RELATIVE, "example" to SortConstants.ABSOLUTE_EXAMPLE))
            }
            return
        }
        if (!destinationValidator.isValidDestination(File(p))) {
            state.update {
                it.copy(categoryDialogError = statusOf(MsgKey.ERR_INVALID_CATEGORY_DESTINATION))
            }
            return
        }
        val normalizedPath = Paths.normalizedPath(p)
        val oldPath = st.categories.getOrNull(idx)?.path
        val cat = Category(n, normalizedPath)
        val newCats: List<Category> = if (idx == SortConstants.ADD_CATEGORY) {
            normalizeCategories(st.categories + cat)
        } else {
            val list = st.categories.toMutableList()
            list[idx] = cat
            normalizeCategories(list)
        }
        state.update {
            it.copy(
                categories = newCats,
                invalidCategoryPaths = invalidCategoryPaths(newCats),
                categoryDialogFor = null,
                categoryDialogError = null,
                categoryDialogName = null,
                categoryDialogPath = null,
                status = statusOf(if (idx == SortConstants.ADD_CATEGORY) MsgKey.MSG_CATEGORY_ADDED else MsgKey.MSG_CATEGORY_EDITED),
            )
        }
        if (oldPath != null && Paths.normalizedPath(oldPath) != normalizedPath) {
            onCategoryPathEdited(oldPath, normalizedPath)
        }
        config.saveConfig()
    }

    fun removeCategory(idx: Int) {
        val st = state.value
        if (idx !in st.categories.indices) return
        val removed = st.categories[idx]
        val remaining = st.categories.filterIndexed { i, _ -> i != idx }
        state.update {
            it.copy(
                categories = remaining,
                invalidCategoryPaths = invalidCategoryPaths(remaining),
                status = statusOf(MsgKey.MSG_CATEGORY_REMOVED),
            )
        }
        config.saveConfig()
        // v1.3.0: also forget the avatar file, the quick-dock pin and the
        // swipe targets that pointed at the removed category.
        forgetCategory(removed.path)
    }

    /** v1.2.0: public reorder entry for the HomeSetupScreen category rows. */
    fun moveCategoryPublic(idx: Int, delta: Int) = moveCategory(idx, delta)

    private fun moveCategory(idx: Int, delta: Int) {
        val st = state.value
        val j = idx + delta
        if (idx !in st.categories.indices || j !in st.categories.indices) return
        val list = st.categories.toMutableList()
        val tmp = list[idx]
        list[idx] = list[j]
        list[j] = tmp
        val reordered = normalizeCategories(list)
        state.update {
            it.copy(
                categories = reordered,
                invalidCategoryPaths = invalidCategoryPaths(reordered),
                status = statusOf(MsgKey.MSG_CATEGORY_ORDER_CHANGED),
            )
        }
        config.saveConfig()
    }

    fun openCategoryMenu(idx: Int) {
        state.update { it.copy(categoryMenuFor = idx) }
    }

    fun dismissCategoryMenu() {
        state.update { it.copy(categoryMenuFor = null) }
    }

    fun onCategoryMenuAction(action: CategoryMenuAction, idx: Int) {
        dismissCategoryMenu()
        when (action) {
            CategoryMenuAction.EDIT -> startEditCategory(idx)
            CategoryMenuAction.REMOVE -> removeCategory(idx)
            CategoryMenuAction.MOVE_UP -> moveCategory(idx, -1)
            CategoryMenuAction.MOVE_DOWN -> moveCategory(idx, +1)
        }
    }

    /** CATEGORY pick from the in-app StorageBrowserSheet / the SAF resolver. */
    fun applyCategoryFolderPath(path: String) {
        val st = state.value
        val f = File(path)
        if (!f.isDirectory) {
            state.update { it.copy(status = statusOf(MsgKey.ERR_INVALID_FOLDER)) }
            return
        }
        state.update {
            it.copy(
                categoryDialogPath = f.path,
                // v1.0.3: pre-fill an empty name with the picked folder
                // name — one less field to type on a phone (the dialog
                // name stays untouched when the user already typed one).
                categoryDialogName = st.categoryDialogName
                    ?.takeIf { it.isNotBlank() }
                    ?: f.name,
            )
        }
    }

    /**
     * Add one category for each immediate child directory of [parentPath].
     * Each generated name comes from the child directory's name, and its
     * destination remains that exact child path (not the selected parent).
     */
    fun addCategoriesFromSubfolders(parentPath: String) {
        if (parentPath.isBlank()) {
            state.update { it.copy(status = statusOf(MsgKey.ERR_INVALID_FOLDER)) }
            return
        }
        scope.launch(Dispatchers.IO) {
            val parent = File(parentPath)
            if (!parent.isDirectory) {
                state.update { it.copy(status = statusOf(MsgKey.ERR_INVALID_FOLDER)) }
                return@launch
            }
            val children = try {
                parent.listFiles()?.filter { it.isDirectory }
                    ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                    ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
            if (children.isEmpty()) {
                state.update { it.copy(status = statusOf(MsgKey.ERR_NO_SUBFOLDERS)) }
                return@launch
            }

            val generated = children.map { child ->
                Category(name = child.name, path = child.absolutePath)
            }
            val allDestinationsValid = try {
                generated.all { destinationValidator.isValidDestination(File(it.path)) }
            } catch (_: Exception) {
                false
            }
            if (!allDestinationsValid) {
                state.update { it.copy(status = statusOf(MsgKey.ERR_INVALID_CATEGORY_DESTINATION)) }
                return@launch
            }

            var addedCount = 0
            state.update { current ->
                val existing = normalizeCategories(current.categories)
                val merged = normalizeCategories(existing + generated)
                addedCount = merged.count { it !in existing }
                current.copy(
                    categories = merged,
                    invalidCategoryPaths = invalidCategoryPaths(merged),
                    status = statusOf(MsgKey.MSG_CATEGORIES_ADDED_N, "n" to addedCount),
                )
            }
            if (addedCount > 0) config.saveConfig()
        }
    }

    // ---------------- sending the selection to a category ----------------

    fun onCategoryTap(idx: Int) {
        moveSelectedToCategory(idx)
    }

    fun moveSelectedToCategory(idx: Int) {
        val st = state.value
        if (st.selection.isEmpty()) {
            state.update { it.copy(status = statusOf(MsgKey.MSG_NO_FILES_SELECTED)) }
            return
        }
        if (idx < 0 || idx >= st.categories.size) {
            state.update { it.copy(status = statusOf(MsgKey.MSG_INVALID_CATEGORY_INDEX)) }
            return
        }
        // One-shot: ignore hold/repeat and a second press while enqueueing.
        val now = System.nanoTime() / 1_000_000_000.0
        if (now - lastMoveRequestAt < MOVE_DEBOUNCE_S) return
        if (moveEnqueuePending) return
        lastMoveRequestAt = now
        val dst = st.categories[idx].path.trim()
        if (dst.isEmpty()) {
            state.update { it.copy(status = statusOf(MsgKey.MSG_CATEGORY_PATH_EMPTY)) }
            return
        }
        if (!undo.isValidDestination(dst)) {
            state.update { it.copy(status = statusOf(MsgKey.ERR_INVALID_CATEGORY_DESTINATION)) }
            return
        }
        moveEnqueuePending = true
        state.update { it.copy(status = statusOf(MsgKey.MSG_PREPARING_TRANSFER)) }
        // Desktop L3615-3635: snapshot the selection FIRST — it may change
        // during the short release delay — close the preview so the media
        // player drops the file handle, then wait 200 ms before enqueueing
        // (player stop/release is asynchronous; a locked file would fail the
        // move). The 200 ms QTimer.singleShot parity lives in the coroutine.
        val srcList = st.selection.toList()
        if (st.previewPath != null) closePreview()
        scope.launch {
            try {
                kotlinx.coroutines.delay(200)
                val requests = withContext(Dispatchers.IO) {
                    srcList.map { TransferEnqueueRequest(it, resolveDestinationPath(it, dst)) }
                }
                undo.doEnqueuePrepared(requests)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.update { it.copy(status = statusOf(MsgKey.ERR_INVALID_CATEGORY_DESTINATION)) }
            } finally {
                moveEnqueuePending = false
            }
        }
    }

    /** Digit 0-9 pressed (on-screen category chips or a hardware keyboard). */
    fun onDigit(k: Int) {
        val now = System.nanoTime() / 1_000_000_000.0
        if (now - lastKeyShortcutAt < KEY_DEBOUNCE_S) return
        lastKeyShortcutAt = now
        val st = state.value
        if (k in st.categories.indices) {
            moveSelectedToCategory(k)
        } else {
            // The desktop shows an information dialog here; on a phone the
            // status line is the equivalent surface.
            state.update { it.copy(status = statusOf(MsgKey.ERR_NO_CATEGORY_ASSIGNED, "k" to k)) }
        }
    }

    // ---------------- category avatars (v1.3.0) ----------------

    /** Save a private, scaled avatar copy; Android decoding stays behind the port. */
    fun setCategoryAvatarImage(categoryPath: String, uri: String) {
        if (categoryPath.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val out = avatarFileFor(categoryPath)
            val ok = try {
                out.parentFile?.mkdirs()
                avatarImages.saveScaledAvatar(uri, out, CATEGORY_AVATAR_PX)
            } catch (_: Exception) {
                false
            }
            if (ok) {
                onAvatarSaved(categoryPath, out.absolutePath)
                state.update { it.copy(status = statusOf(MsgKey.MSG_AVATAR_SAVED)) }
            } else {
                state.update { it.copy(status = statusOf(MsgKey.ERR_AVATAR_FAILED)) }
            }
        }
    }

    /** MD5-of-category-path file name inside the app-private avatar directory. */
    private fun avatarFileFor(categoryPath: String): File {
        val md = java.security.MessageDigest.getInstance("MD5")
            .digest(categoryPath.toByteArray(Charsets.UTF_8))
        val name = md.joinToString("") { "%02x".format(it) }
        return File(avatarsDir, "${name}_${System.currentTimeMillis()}.jpg")
    }

    companion object {
        private const val MOVE_DEBOUNCE_S = 0.30
        private const val KEY_DEBOUNCE_S = 0.25

        /** Category avatar side in pixels (v1.3.0). */
        private const val CATEGORY_AVATAR_PX = 256
    }
}
