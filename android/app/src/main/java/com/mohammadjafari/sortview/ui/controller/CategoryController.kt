package com.mohammadjafari.sortview.ui.controller

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.CategoryMenuAction
import com.mohammadjafari.sortview.core.model.SortConstants
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.data.Category
import com.mohammadjafari.sortview.data.normalizeCategories
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * v1.5.3 refactor part 4: the category domain extracted from SortViewModel
 * (structure-only move — docs/REFACTOR_PLAN.md).
 *
 * Owns the category CRUD + dialog + menu state, the reorder logic, the
 * grid send path (category bar taps / 0-9 shortcuts with their debounces),
 * the category-set save/load/apply/import/export flows and the category
 * avatars. A plain Kotlin class — config writes go through [ConfigPort],
 * the actual enqueue through [UndoController]; the avatar pipeline is the
 * one documented Android exception ([Application] for BitmapFactory /
 * ContentResolver; the Context-bound category-set store arrives through
 * [CategorySetsPort]). Removing a category asks the feed side (via
 * [forgetCategory]) to drop its avatar file, quick-dock pin and swipe
 * targets — android_prefs.json stays single-owner.
 */
class CategoryController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val sets: CategorySetsPort,
    private val app: Application,
    private val config: ConfigPort,
    private val undo: UndoController,
    private val closePreview: () -> Unit,
    private val forgetCategory: (String) -> Unit,
    private val onAvatarSaved: (categoryPath: String, avatarFile: String) -> Unit,
) {

    // One-shot: ignore hold/repeat and a second press while enqueueing.
    private var lastMoveRequestAt = Double.NEGATIVE_INFINITY
    private var lastKeyShortcutAt = Double.NEGATIVE_INFINITY
    private var moveEnqueuePending = false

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
        val n = name.trim().ifEmpty { app.getString(R.string.untitled) }
        val p = path.trim()
        if (p.isEmpty()) {
            state.update { it.copy(categoryDialogError = statusOf(R.string.err_path_empty)) }
            return
        }
        // Only absolute paths are accepted, or a relative path would scatter
        // files who knows where (desktop L2659-2667).
        if (!File(p).isAbsolute) {
            state.update {
                it.copy(categoryDialogError = statusOf(R.string.err_path_relative, "example" to SortConstants.ABSOLUTE_EXAMPLE))
            }
            return
        }
        val cat = Category(n, p)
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
                categoryDialogFor = null,
                categoryDialogError = null,
                categoryDialogName = null,
                categoryDialogPath = null,
                status = statusOf(if (idx == SortConstants.ADD_CATEGORY) R.string.msg_category_added else R.string.msg_category_edited),
            )
        }
        config.saveConfig()
    }

    fun removeCategory(idx: Int) {
        val st = state.value
        if (idx !in st.categories.indices) return
        val removed = st.categories[idx]
        state.update {
            it.copy(
                categories = it.categories.filterIndexed { i, _ -> i != idx },
                status = statusOf(R.string.msg_category_removed),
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
        state.update {
            it.copy(
                categories = normalizeCategories(list),
                status = statusOf(R.string.msg_category_order_changed),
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
            state.update { it.copy(status = statusOf(R.string.err_invalid_folder)) }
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

    // ---------------- sending the selection to a category ----------------

    fun onCategoryTap(idx: Int) {
        moveSelectedToCategory(idx)
    }

    fun moveSelectedToCategory(idx: Int) {
        val st = state.value
        if (st.selection.isEmpty()) {
            state.update { it.copy(status = statusOf(R.string.msg_no_files_selected)) }
            return
        }
        if (idx < 0 || idx >= st.categories.size) {
            state.update { it.copy(status = statusOf(R.string.msg_invalid_category_index)) }
            return
        }
        // One-shot: ignore hold/repeat and a second press while enqueueing.
        val now = System.nanoTime() / 1_000_000_000.0
        if (now - lastMoveRequestAt < MOVE_DEBOUNCE_S) return
        if (moveEnqueuePending) return
        lastMoveRequestAt = now
        val dst = st.categories[idx].path.trim()
        if (dst.isEmpty()) {
            state.update { it.copy(status = statusOf(R.string.msg_category_path_empty)) }
            return
        }
        moveEnqueuePending = true
        state.update { it.copy(status = statusOf(R.string.msg_preparing_transfer)) }
        // Desktop L3615-3635: snapshot the selection FIRST — it may change
        // during the short release delay — close the preview so the media
        // player drops the file handle, then wait 200 ms before enqueueing
        // (player stop/release is asynchronous; a locked file would fail the
        // move). The 200 ms QTimer.singleShot parity lives in the coroutine.
        val srcList = st.selection.toList()
        if (st.previewPath != null) closePreview()
        scope.launch {
            kotlinx.coroutines.delay(200)
            undo.doEnqueue(srcList, dst)
            moveEnqueuePending = false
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
            state.update { it.copy(status = statusOf(R.string.err_no_category_assigned, "k" to k)) }
        }
    }

    // ---------------- category sets (main.py L2728-2781) ----------------

    fun startSaveCategorySet() {
        state.update { it.copy(setSaveDialog = true) }
    }

    fun dismissSaveCategorySet() {
        state.update { it.copy(setSaveDialog = false) }
    }

    /**
     * save_category_set (L2728): writes filesDir/category_sets/<stem>.json
     * with the SAME JSON shape the desktop writes (contract #3); the saved
     * file name is reported in the status like the desktop message.
     */
    fun saveCategorySet(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) {
            state.update { it.copy(setSaveDialog = false) }
            return
        }
        try {
            val fp = sets.save(clean, state.value.categories)
            state.update {
                it.copy(
                    setSaveDialog = false,
                    status = statusOf(R.string.msg_set_saved, "name" to fp.name),
                )
            }
        } catch (e: Exception) {
            state.update {
                it.copy(
                    setSaveDialog = false,
                    status = statusOf(R.string.err_set_save, "e" to (e.message ?: e.toString())),
                )
            }
        }
    }

    /**
     * load_category_set opening step (L2738-2744): no saved sets -> the
     * "No saved category sets found." message; otherwise the picker opens.
     */
    fun startLoadCategorySet() {
        val files = sets.list()
        if (files.isEmpty()) {
            state.update { it.copy(status = statusOf(R.string.err_no_sets)) }
            return
        }
        state.update { it.copy(setLoadDialog = true, setFiles = files) }
    }

    fun dismissLoadCategorySet() {
        state.update { it.copy(setLoadDialog = false, pendingLoadSet = null) }
    }

    /** A set was chosen — next comes "Replace existing categories or merge?" (L2750-2751). */
    fun chooseCategorySet(fileName: String) {
        state.update { it.copy(pendingLoadSet = fileName) }
    }

    fun cancelReplaceMerge() {
        state.update { it.copy(pendingLoadSet = null) }
    }

    /**
     * load_category_set apply step (L2746-2757): normalize decides validity,
     * then Replace (list swap) or Merge (normalize(existing + new)); the
     * result is persisted like the desktop _save_config.
     */
    fun applyCategorySet(replace: Boolean) {
        val st = state.value
        val fileName = st.pendingLoadSet ?: return
        try {
            val newCats = sets.read(fileName)
            if (newCats.isEmpty()) {
                state.update {
                    it.copy(
                        pendingLoadSet = null,
                        setLoadDialog = false,
                        status = statusOf(R.string.err_set_no_valid),
                    )
                }
                return
            }
            val merged = if (replace) newCats else normalizeCategories(st.categories + newCats)
            state.update {
                it.copy(
                    categories = merged,
                    pendingLoadSet = null,
                    setLoadDialog = false,
                    status = statusOf(R.string.msg_set_loaded),
                )
            }
            config.saveConfig()
        } catch (e: Exception) {
            state.update {
                it.copy(
                    pendingLoadSet = null,
                    setLoadDialog = false,
                    status = statusOf(R.string.err_set_load, "e" to (e.message ?: e.toString())),
                )
            }
        }
    }

    /** export_category_set_to_file (L2761): SAF CREATE_DOCUMENT target. */
    fun exportCategorySetTo(uri: Uri) {
        try {
            sets.exportTo(uri, state.value.categories)
            val name = uri.lastPathSegment ?: uri.toString()
            state.update { it.copy(status = statusOf(R.string.msg_exported_to, "path" to name)) }
        } catch (e: Exception) {
            state.update {
                it.copy(status = statusOf(R.string.err_set_export, "e" to (e.message ?: e.toString())))
            }
        }
    }

    /**
     * import_category_set_from_file (L2771): always MERGES into the current
     * list (normalize(existing + imported)) — desktop parity.
     */
    fun importCategorySetFrom(uri: Uri) {
        try {
            val newCats = sets.importFrom(uri)
            if (newCats.isEmpty()) {
                state.update { it.copy(status = statusOf(R.string.err_set_no_valid_file)) }
                return
            }
            val merged = normalizeCategories(state.value.categories + newCats)
            state.update {
                it.copy(
                    categories = merged,
                    status = statusOf(R.string.msg_imported_n, "n" to newCats.size),
                )
            }
            config.saveConfig()
        } catch (e: Exception) {
            state.update { it.copy(status = statusOf(R.string.err_set_import, "e" to (e.message ?: e.toString()))) }
        }
    }

    // ---------------- category avatars (v1.3.0) ----------------

    /**
     * v1.3.0: store a user-picked profile picture for a category. The
     * gallery [uri] is decoded on IO, centre-cropped to a square and
     * re-encoded at 256×256 into filesDir/category_avatars/ — an app-
     * private copy, so the original being deleted or moved in the gallery
     * can never blank the avatar. The path -> file mapping lives in
     * FeedPrefs.categoryAvatars (android_prefs.json — NEVER config.json,
     * contract #1); the previous picture file is deleted when replaced.
     *
     * The one documented Android exception in the controller layer: the
     * decode/re-encode pipeline is BitmapFactory/ContentResolver work and
     * cannot run without them (docs/REFACTOR_PLAN.md §4).
     */
    fun setCategoryAvatarImage(categoryPath: String, uri: Uri) {
        if (categoryPath.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val out = avatarFileFor(categoryPath, app)
            val ok = try {
                val cr = app.contentResolver
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("not an image")
                var sample = 1
                var w = bounds.outWidth
                var h = bounds.outHeight
                while (w / 2 >= CATEGORY_AVATAR_PX && h / 2 >= CATEGORY_AVATAR_PX) {
                    sample *= 2
                    w /= 2
                    h /= 2
                }
                val src = cr.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(
                        it,
                        null,
                        BitmapFactory.Options().apply { inSampleSize = sample },
                    )
                } ?: throw IOException("cannot open the picked image")
                FileOutputStream(out).use { fos ->
                    centerCropSquare(src, CATEGORY_AVATAR_PX)
                        .compress(Bitmap.CompressFormat.JPEG, 88, fos)
                }
                true
            } catch (_: Exception) {
                false
            }
            if (ok) {
                // The android_prefs.json bookkeeping (previous picture file
                // deletion + the FeedPrefs.categoryAvatars write) stays with
                // the feed side — android_prefs.json is single-owner.
                onAvatarSaved(categoryPath, out.absolutePath)
                state.update { it.copy(status = statusOf(R.string.msg_avatar_saved)) }
            } else {
                state.update { it.copy(status = statusOf(R.string.err_avatar_failed)) }
            }
        }
    }

    /** MD5-of-path file name inside filesDir/category_avatars/. */
    private fun avatarFileFor(categoryPath: String, app: Application): File {
        val md = java.security.MessageDigest
            .getInstance("MD5")
            .digest(categoryPath.toByteArray(Charsets.UTF_8))
        val name = md.joinToString("") { "%02x".format(it) }
        val unique = "${name}_${System.currentTimeMillis()}"
        return File(File(app.filesDir, "category_avatars").apply { mkdirs() }, "$unique.jpg")
    }

    /** Centre-crop [src] into a [targetPx]-square bitmap. */
    private fun centerCropSquare(src: Bitmap, targetPx: Int): Bitmap {
        val side = minOf(src.width, src.height)
        val scaled = if (side > targetPx) {
            val scale = targetPx.toFloat() / side
            Bitmap.createScaledBitmap(
                src,
                (src.width * scale).toInt().coerceAtLeast(1),
                (src.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            src
        }
        val s = minOf(scaled.width, scaled.height)
        return Bitmap.createBitmap(
            scaled,
            (scaled.width - s) / 2,
            (scaled.height - s) / 2,
            s,
            s,
        )
    }

    companion object {
        private const val MOVE_DEBOUNCE_S = 0.30
        private const val KEY_DEBOUNCE_S = 0.25

        /** Category avatar side in pixels (v1.3.0). */
        private const val CATEGORY_AVATAR_PX = 256
    }
}
