package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.MsgKey

import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.CategoryMenuAction
import com.mohammadjafari.sortview.core.model.SortConstants
import com.mohammadjafari.sortview.core.model.SortUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import com.mohammadjafari.sortview.fs.TransferEvent

/**
 * v1.5.3 refactor part 4 JVM tests for [CategoryController] — the dialog
 * state machine, the add/edit/remove/reorder rules (normalize semantics),
 * the menu routing, the grid-send guards and the digit shortcuts. The
 * Android-free avatar and transfer ports are faked; the enqueue lands in
 * a real [UndoController] with a recording [TransferPort].
 */
class CategoryControllerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private class NoAvatar : AvatarImagePort {
        override suspend fun saveScaledAvatar(sourceUri: String, destination: File, maxDimPx: Int) = true
    }

    /** Records enqueues; the pipeline treats the queue as always idle. */
    private class RecordingEngine : TransferPort {
        override val events: Flow<TransferEvent> = MutableNeverFlow()
        val enqueued = mutableListOf<Pair<String, String>>()
        override fun enqueue(src: String, dst: String): Boolean {
            enqueued.add(src to dst)
            return true
        }
        override fun cancelAll(): Int = 0
        override fun isIdle(): Boolean = true
    }

    private class MutableNeverFlow : Flow<TransferEvent> {
        override suspend fun collect(collector: kotlinx.coroutines.flow.FlowCollector<TransferEvent>) {
            awaitCancellation() // no events in this test
        }
        private suspend fun awaitCancellation() {
            kotlinx.coroutines.awaitCancellation()
        }
    }

    private fun newState(vararg cats: Category) = MutableStateFlow(
        SortUiState(categories = cats.toList()),
    )

    private fun controller(
        state: MutableStateFlow<SortUiState>,
        engine: RecordingEngine,
        destinationValidator: com.mohammadjafari.sortview.fs.DestinationPathValidator =
            com.mohammadjafari.sortview.fs.AbsoluteDestinationPathValidator,
        onCategoryPathEdited: (String, String) -> Unit = { _, _ -> },
    ): Pair<CategoryController, UndoController> {
        val undo = UndoController(
            scope = CoroutineScope(Dispatchers.Unconfined + Job()),
            state = state,
            transfer = engine,
            scan = RecordingScan(),
            scanMediaPaths = { },
            startTransferService = { },
            mainDispatcher = Dispatchers.Unconfined,
        )
        val forgotten = mutableListOf<String>()
        val category = CategoryController(
            scope = CoroutineScope(Dispatchers.Unconfined + Job()),
            state = state,
            avatarsDir = File(tmp.root, "avatars"),
            avatarImages = NoAvatar(),
            defaultCategoryName = { "Untitled" },
            config = RecordingConfig(),
            undo = undo,
            closePreview = { },
            forgetCategory = { forgotten.add(it) },
            onAvatarSaved = { _, _ -> },
            destinationValidator = destinationValidator,
            onCategoryPathEdited = onCategoryPathEdited,
        )
        return category to undo
    }

    private class RecordingScan : com.mohammadjafari.sortview.core.controller.ScanPort {
        override var statusAfterRescan: com.mohammadjafari.sortview.core.model.StatusMessage? = null
        override fun scanFolder() {}
        override fun openFolderWithCache(path: String) {}
        override fun updateFolderFingerprint() {}
        override fun fileToSortFile(file: File): com.mohammadjafari.sortview.core.model.SortFile =
            com.mohammadjafari.sortview.core.model.SortFile(file.absolutePath, file.name, com.mohammadjafari.sortview.media.groupForExtension("txt"))
    }

    private class RecordingConfig : com.mohammadjafari.sortview.core.controller.ConfigPort {
        var saves = 0
        override fun saveConfig() {
            saves++
        }
    }

    private fun await(timeoutMs: Long = 3_000, cond: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("condition not met in time")
            Thread.sleep(10)
        }
    }

    // ---------------- add / edit dialog ----------------

    @Test
    fun startAddCategory_opensTheDialogEmpty() {
        val state = newState(Category("A", "/x/a"))
        val (category, _) = controller(state, RecordingEngine())
        category.startAddCategory()
        assertEquals(SortConstants.ADD_CATEGORY, state.value.categoryDialogFor)
        assertEquals("", state.value.categoryDialogName)
        assertEquals("", state.value.categoryDialogPath)
        category.submitCategoryDialog("B", "/x/b")
        assertEquals(null, state.value.categoryDialogFor)
        assertEquals(listOf("A", "B"), state.value.categories.map { it.name })
    }

    @Test
    fun blankCategoryNameUsesTheInjectedLocalizedDefault() {
        val state = newState()
        val (category, _) = controller(state, RecordingEngine())
        category.startAddCategory()
        category.submitCategoryDialog("  ", tmp.newFolder("untitled-category").path)

        assertEquals("Untitled", state.value.categories.single().name)
    }

    @Test
    fun submitEdit_replacesTheRowInPlace() {
        val state = newState(Category("A", "/x/a"), Category("B", "/x/b"))
        val (category, _) = controller(state, RecordingEngine())
        category.startEditCategory(1)
        assertEquals(1, state.value.categoryDialogFor)
        assertEquals("B", state.value.categoryDialogName)
        category.submitCategoryDialog("B2", "/x/b2")
        assertEquals(listOf("A", "B2"), state.value.categories.map { it.name })
        assertEquals(listOf("/x/a", "/x/b2"), state.value.categories.map { it.path })
    }

    @Test
    fun submitEditNotifiesWhenTheCategoryPathChanges() {
        val state = newState(Category("A", "/x/a"))
        val changes = mutableListOf<Pair<String, String>>()
        val (category, _) = controller(
            state,
            RecordingEngine(),
            onCategoryPathEdited = { old, new -> changes += old to new },
        )
        val newPath = tmp.newFolder("edited-category").path

        category.startEditCategory(0)
        category.submitCategoryDialog("A", newPath)

        assertEquals(listOf("/x/a" to File(newPath).canonicalPath), changes)
        assertEquals(File(newPath).canonicalPath, state.value.categories.single().path)
    }

    @Test
    fun submit_rejectsEmptyAndRelativePaths() {
        val state = newState()
        val (category, _) = controller(state, RecordingEngine())
        category.startAddCategory()
        category.submitCategoryDialog("X", "  ")
        assertEquals(MsgKey.ERR_PATH_EMPTY, state.value.categoryDialogError?.parts?.first()?.msgKey)
        category.submitCategoryDialog("X", "relative/path")
        assertEquals(MsgKey.ERR_PATH_RELATIVE, state.value.categoryDialogError?.parts?.first()?.msgKey)
        assertTrue(state.value.categories.isEmpty())
    }

    @Test
    fun submit_rejectsTheVolumeRootAsACategoryDestination() {
        val state = newState()
        val validator = object : com.mohammadjafari.sortview.fs.DestinationPathValidator {
            private val root = "/storage/emulated/0"
            override fun isValidDestination(destination: File): Boolean {
                val path = destination.absolutePath.trimEnd('/')
                return destination.isAbsolute && path.startsWith("$root/")
            }
        }
        val (category, _) = controller(state, RecordingEngine(), validator)
        category.startAddCategory()
        category.submitCategoryDialog("Root", "/storage/emulated/0")

        assertEquals(MsgKey.ERR_INVALID_CATEGORY_DESTINATION, state.value.categoryDialogError?.parts?.first()?.msgKey)
        assertTrue(state.value.categories.isEmpty())
    }

    @Test
    fun submit_deduplicatesAgainstTheExistingList() {
        val state = newState(Category("A", "/x/a"))
        val (category, _) = controller(state, RecordingEngine())
        category.startAddCategory()
        category.submitCategoryDialog("a", "/x/a") // same key (lowercased name, path)
        assertEquals(listOf("A"), state.value.categories.map { it.name })
    }

    @Test
    fun addCategoriesFromSubfolders_usesEachImmediateFolderNameAndPath() {
        val parent = tmp.newFolder("category-parent")
        val photos = File(parent, "Photos").apply { mkdirs() }
        val videos = File(parent, "Videos").apply { mkdirs() }
        File(photos, "Nested").mkdirs()
        File(parent, "notes.txt").writeText("not a folder")
        val state = newState()
        val (category, _) = controller(state, RecordingEngine())

        category.addCategoriesFromSubfolders(parent.path)
        await { state.value.status?.parts?.first()?.msgKey == MsgKey.MSG_CATEGORIES_ADDED_N }

        assertEquals(listOf("Photos", "Videos"), state.value.categories.map { it.name })
        assertEquals(
            listOf(photos.absolutePath, videos.absolutePath),
            state.value.categories.map { it.path },
        )
        assertEquals(MsgKey.MSG_CATEGORIES_ADDED_N, state.value.status?.parts?.first()?.msgKey)
        assertEquals(listOf("n" to 2), state.value.status?.parts?.first()?.args)
    }

    @Test
    fun addCategoriesFromSubfolders_withoutChildrenReportsAnError() {
        val parent = tmp.newFolder("empty-category-parent")
        val state = newState()
        val (category, _) = controller(state, RecordingEngine())

        category.addCategoriesFromSubfolders(parent.path)
        await { state.value.status?.parts?.first()?.msgKey == MsgKey.ERR_NO_SUBFOLDERS }

        assertTrue(state.value.categories.isEmpty())
        assertEquals(MsgKey.ERR_NO_SUBFOLDERS, state.value.status?.parts?.first()?.msgKey)
    }

    // ---------------- remove / reorder / menu ----------------

    @Test
    fun removeCategory_dropsTheRowAndForgetsItOnTheFeedSide() {
        val state = newState(Category("A", "/x/a"), Category("B", "/x/b"))
        val (category, _) = controller(state, RecordingEngine())
        category.removeCategory(0)
        assertEquals(listOf("B"), state.value.categories.map { it.name })
        assertEquals(MsgKey.MSG_CATEGORY_REMOVED, state.value.status?.parts?.first()?.msgKey)
    }

    @Test
    fun moveCategoryPublic_swapsNeighbours() {
        val state = newState(Category("A", "/x/a"), Category("B", "/x/b"))
        val (category, _) = controller(state, RecordingEngine())
        category.moveCategoryPublic(1, -1)
        assertEquals(listOf("B", "A"), state.value.categories.map { it.name })
        assertEquals(MsgKey.MSG_CATEGORY_ORDER_CHANGED, state.value.status?.parts?.first()?.msgKey)
    }

    @Test
    fun onCategoryMenuAction_routesEditAndRemove() {
        val state = newState(Category("A", "/x/a"))
        val (category, _) = controller(state, RecordingEngine())
        category.openCategoryMenu(0)
        assertEquals(0, state.value.categoryMenuFor)
        category.onCategoryMenuAction(CategoryMenuAction.EDIT, 0)
        assertEquals(null, state.value.categoryMenuFor)
        assertEquals(0, state.value.categoryDialogFor)
        category.dismissCategoryDialog()
        category.openCategoryMenu(0)
        category.onCategoryMenuAction(CategoryMenuAction.REMOVE, 0)
        assertTrue(state.value.categories.isEmpty())
    }

    // ---------------- grid sends ----------------

    @Test
    fun moveSelectedToCategory_guardsAndEnqueues() {
        val src = tmp.newFolder("src")
        val f = File(src, "a.txt"); f.writeText("x")
        val state = newState(Category("Movies", "/nowhere/movies"))
        state.value = state.value.copy(
            selection = setOf(f.path),
            selectionMode = true,
            files = listOf(com.mohammadjafari.sortview.core.model.SortFile(f.path, f.name, com.mohammadjafari.sortview.media.groupForExtension("txt"))),
        )
        val engine = RecordingEngine()
        val (category, undo) = controller(state, engine)
        // no selection → guard message
        state.value = state.value.copy(selection = emptySet())
        category.moveSelectedToCategory(0)
        assertEquals(MsgKey.MSG_NO_FILES_SELECTED, state.value.status?.parts?.first()?.msgKey)
        // invalid index → guard message
        state.value = state.value.copy(selection = setOf(f.path))
        category.moveSelectedToCategory(7)
        assertEquals(MsgKey.MSG_INVALID_CATEGORY_INDEX, state.value.status?.parts?.first()?.msgKey)
        // valid → 200 ms settle then one enqueue
        category.moveSelectedToCategory(0)
        assertEquals(MsgKey.MSG_PREPARING_TRANSFER, state.value.status?.parts?.first()?.msgKey)
        await { engine.enqueued == listOf(f.path to "/nowhere/movies") }
        // the debounce window swallows an immediate second press
        category.moveSelectedToCategory(0)
        assertEquals(1, engine.enqueued.size)
        assertTrue(undo.engineIdle)
    }

    @Test
    fun onDigit_routesToTheCategoryOrReports() {
        val state = newState(Category("A", "/x/a"))
        val engine = RecordingEngine()
        val (category, _) = controller(state, engine)
        category.onDigit(9) // out of range
        assertEquals(MsgKey.ERR_NO_CATEGORY_ASSIGNED, state.value.status?.parts?.first()?.msgKey)
        val f = File(tmp.newFolder("src9"), "a.txt"); f.writeText("x")
        state.value = state.value.copy(selection = setOf(f.path))
        Thread.sleep(300) // outlast the 0.25 s digit debounce
        category.onDigit(0)
        assertEquals(MsgKey.MSG_PREPARING_TRANSFER, state.value.status?.parts?.first()?.msgKey)
        await { engine.enqueued == listOf(f.path to "/x/a") }
    }
}
