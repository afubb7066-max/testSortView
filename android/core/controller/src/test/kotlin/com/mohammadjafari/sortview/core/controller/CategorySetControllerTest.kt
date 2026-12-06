package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CategorySetControllerTest {
    private class Sets : CategorySetsPort {
        var names = listOf("saved.json")
        var stored = listOf(Category("Saved", "/saved"))
        var imported = listOf<Category>()
        var importBlock: (String) -> List<Category> = { imported }
        var exported: List<Category>? = null
        var exportedUri: String? = null
        var saves = 0

        override fun save(name: String, categories: List<Category>): File {
            saves++
            stored = categories
            return File("$name.json")
        }
        override fun list() = names
        override fun read(fileName: String) = stored
        override fun displayName(uri: String) = "picked.json"
        override fun exportTo(uri: String, categories: List<Category>) {
            exportedUri = uri
            exported = categories
        }
        override fun importFrom(uri: String) = importBlock(uri)
    }

    private class Config : ConfigPort {
        var saves = 0
        override fun saveConfig() { saves++ }
    }

    private fun controller(
        state: MutableStateFlow<SortUiState>,
        sets: Sets,
        config: ConfigPort,
        validator: DestinationPathValidator = com.mohammadjafari.sortview.fs.AbsoluteDestinationPathValidator,
        scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined + Job()),
        ioDispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
    ) = CategorySetController(
        scope = scope,
        state = state,
        sets = sets,
        config = config,
        destinationValidator = validator,
        ioDispatcher = ioDispatcher,
    )

    @Test
    fun saveCategorySetClosesDialogAndReportsSavedName() {
        val state = MutableStateFlow(SortUiState(categories = listOf(Category("A", "/a"))))
        val sets = Sets()
        val controller = controller(state, sets, Config())
        controller.startSaveCategorySet()
        controller.saveCategorySet("  my-set  ")

        assertEquals(1, sets.saves)
        assertFalse(state.value.setSaveDialog)
        assertEquals(MsgKey.MSG_SET_SAVED, state.value.status?.parts?.first()?.msgKey)
        assertEquals(listOf("name" to "my-set.json"), state.value.status?.parts?.first()?.args)
    }

    @Test
    fun loadingCanReplaceOrMergeAndPersistsTheResult() {
        val initial = Category("Existing", "/existing")
        val state = MutableStateFlow(SortUiState(categories = listOf(initial)))
        val sets = Sets()
        val config = Config()
        val controller = controller(state, sets, config)
        controller.startLoadCategorySet()
        assertTrue(state.value.setLoadDialog)
        assertEquals(listOf("saved.json"), state.value.setFiles)
        controller.chooseCategorySet("saved.json")
        controller.applyCategorySet(replace = false)
        assertEquals(listOf(initial, Category("Saved", "/saved")), state.value.categories)
        assertEquals(1, config.saves)

        controller.chooseCategorySet("saved.json")
        controller.applyCategorySet(replace = true)
        assertEquals(listOf(Category("Saved", "/saved")), state.value.categories)
        assertEquals(2, config.saves)
    }

    @Test
    fun safImportExportUseStringUrisAndNormalizeImportedCategories() {
        val state = MutableStateFlow(SortUiState(categories = listOf(Category("Old", "/old"))))
        val sets = Sets().apply {
            imported = listOf(Category("New", "/new"), Category("", ""))
        }
        val config = Config()
        val controller = controller(state, sets, config)
        controller.exportCategorySetTo("content://provider/export")
        assertEquals("content://provider/export", sets.exportedUri)
        assertEquals(listOf(Category("Old", "/old")), sets.exported)
        assertEquals(MsgKey.MSG_EXPORTED_TO, state.value.status?.parts?.first()?.msgKey)

        controller.importCategorySetFrom("content://provider/import")
        assertEquals(listOf(Category("Old", "/old"), Category("New", "/new")), state.value.categories)
        assertEquals(1, config.saves)
        assertEquals(MsgKey.MSG_IMPORTED_N, state.value.status?.parts?.first()?.msgKey)
    }

    @Test
    fun importedInvalidDestinationsRemainListedForRecovery() {
        val state = MutableStateFlow(SortUiState(categories = listOf(Category("Old", "/old"))))
        val sets = Sets().apply { imported = listOf(Category("Broken", "/outside")) }
        val validator = object : DestinationPathValidator {
            override fun isValidDestination(destination: File): Boolean = destination.path != "/outside"
        }
        val controller = controller(state, sets, Config(), validator)

        controller.importCategorySetFrom("content://provider/import")

        assertEquals(listOf(Category("Old", "/old"), Category("Broken", "/outside")), state.value.categories)
        assertEquals(listOf("/outside"), state.value.invalidCategoryPaths)
    }

    @Test
    fun emptyListAndEmptyImportReportSpecificErrors() {
        val state = MutableStateFlow(SortUiState())
        val sets = Sets().apply { names = emptyList() }
        val controller = controller(state, sets, Config())
        controller.startLoadCategorySet()
        assertEquals(MsgKey.ERR_NO_SETS, state.value.status?.parts?.first()?.msgKey)

        sets.imported = emptyList()
        controller.importCategorySetFrom("content://provider/empty")
        assertEquals(MsgKey.ERR_SET_NO_VALID_FILE, state.value.status?.parts?.first()?.msgKey)
    }

    @Test
    fun importRunsOnIoAndMergesCategoriesAddedWhileTheProviderIsReading() {
        val original = Category("Original", "/original")
        val addedDuringImport = Category("While importing", "/during")
        val imported = Category("Imported", "/imported")
        val state = MutableStateFlow(SortUiState(categories = listOf(original)))
        val sets = Sets().apply { this.imported = listOf(imported) }
        val enteredProvider = CountDownLatch(1)
        val finishProvider = CountDownLatch(1)
        val providerThread = AtomicReference<String>()
        sets.importBlock = {
            providerThread.set(Thread.currentThread().name)
            enteredProvider.countDown()
            check(finishProvider.await(5, TimeUnit.SECONDS))
            sets.imported
        }
        val saved = CountDownLatch(1)
        val config = object : ConfigPort {
            override fun saveConfig() { saved.countDown() }
        }
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val ioDispatcher = Executors.newSingleThreadExecutor { task ->
            Thread(task, "category-import-io").apply { isDaemon = true }
        }.asCoroutineDispatcher()
        val validator = object : DestinationPathValidator {
            override fun isValidDestination(destination: File) = true
        }
        val controller = controller(
            state = state,
            sets = sets,
            config = config,
            validator = validator,
            scope = scope,
            ioDispatcher = ioDispatcher,
        )

        try {
            controller.importCategorySetFrom("content://provider/import")
            assertTrue("provider read did not start", enteredProvider.await(5, TimeUnit.SECONDS))
            state.update { it.copy(categories = it.categories + addedDuringImport) }
            finishProvider.countDown()

            assertTrue("import did not finish", saved.await(5, TimeUnit.SECONDS))
            assertTrue(providerThread.get().startsWith("category-import-io"))
            assertEquals(
                listOf(original, addedDuringImport, imported),
                state.value.categories,
            )
            assertEquals(MsgKey.MSG_IMPORTED_N, state.value.status?.parts?.first()?.msgKey)
        } finally {
            finishProvider.countDown()
            scope.cancel()
            ioDispatcher.close()
        }
    }
}
