package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CategorySetControllerTest {
    private class Sets : CategorySetsPort {
        var names = listOf("saved.json")
        var stored = listOf(Category("Saved", "/saved"))
        var imported = listOf<Category>()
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
        override fun importFrom(uri: String) = imported
    }

    private class Config : ConfigPort {
        var saves = 0
        override fun saveConfig() { saves++ }
    }

    @Test
    fun saveCategorySetClosesDialogAndReportsSavedName() {
        val state = MutableStateFlow(SortUiState(categories = listOf(Category("A", "/a"))))
        val sets = Sets()
        val controller = CategorySetController(state, sets, Config())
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
        val controller = CategorySetController(state, sets, config)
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
        val controller = CategorySetController(state, sets, config)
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
        val controller = CategorySetController(state, sets, Config(), validator)

        controller.importCategorySetFrom("content://provider/import")

        assertEquals(listOf(Category("Old", "/old"), Category("Broken", "/outside")), state.value.categories)
        assertEquals(listOf("/outside"), state.value.invalidCategoryPaths)
    }

    @Test
    fun emptyListAndEmptyImportReportSpecificErrors() {
        val state = MutableStateFlow(SortUiState())
        val sets = Sets().apply { names = emptyList() }
        val controller = CategorySetController(state, sets, Config())
        controller.startLoadCategorySet()
        assertEquals(MsgKey.ERR_NO_SETS, state.value.status?.parts?.first()?.msgKey)

        sets.imported = emptyList()
        controller.importCategorySetFrom("content://provider/empty")
        assertEquals(MsgKey.ERR_SET_NO_VALID_FILE, state.value.status?.parts?.first()?.msgKey)
    }
}
