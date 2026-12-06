package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.core.model.normalizeCategories
import com.mohammadjafari.sortview.core.model.statusOf
import com.mohammadjafari.sortview.fs.AbsoluteDestinationPathValidator
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pure category-set workflows; SAF URI adaptation is supplied by `:app`. */
class CategorySetController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val sets: CategorySetsPort,
    private val config: ConfigPort,
    private val destinationValidator: DestinationPathValidator = AbsoluteDestinationPathValidator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private fun invalidPaths(categories: List<Category>): List<String> =
        categories.filterNot { destinationValidator.isValidDestination(File(it.path)) }.map { it.path }

    fun startSaveCategorySet() {
        state.update { it.copy(setSaveDialog = true) }
    }

    fun dismissSaveCategorySet() {
        state.update { it.copy(setSaveDialog = false) }
    }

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
                    status = statusOf(MsgKey.MSG_SET_SAVED, "name" to fp.name),
                )
            }
        } catch (e: Exception) {
            state.update {
                it.copy(
                    setSaveDialog = false,
                    status = statusOf(MsgKey.ERR_SET_SAVE, "e" to (e.message ?: e.toString())),
                )
            }
        }
    }

    fun startLoadCategorySet() {
        val files = sets.list()
        if (files.isEmpty()) {
            state.update { it.copy(status = statusOf(MsgKey.ERR_NO_SETS)) }
            return
        }
        state.update { it.copy(setLoadDialog = true, setFiles = files) }
    }

    fun dismissLoadCategorySet() {
        state.update { it.copy(setLoadDialog = false, pendingLoadSet = null) }
    }

    fun chooseCategorySet(fileName: String) {
        state.update { it.copy(pendingLoadSet = fileName) }
    }

    fun cancelReplaceMerge() {
        state.update { it.copy(pendingLoadSet = null) }
    }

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
                        status = statusOf(MsgKey.ERR_SET_NO_VALID),
                    )
                }
                return
            }
            val merged = if (replace) newCats else normalizeCategories(st.categories + newCats)
            val invalidCategoryPaths = invalidPaths(merged)
            state.update {
                it.copy(
                    categories = merged,
                    invalidCategoryPaths = invalidCategoryPaths,
                    pendingLoadSet = null,
                    setLoadDialog = false,
                    status = statusOf(MsgKey.MSG_SET_LOADED),
                )
            }
            config.saveConfig()
        } catch (e: Exception) {
            state.update {
                it.copy(
                    pendingLoadSet = null,
                    setLoadDialog = false,
                    status = statusOf(MsgKey.ERR_SET_LOAD, "e" to (e.message ?: e.toString())),
                )
            }
        }
    }

    fun exportCategorySetTo(uri: String) {
        try {
            sets.exportTo(uri, state.value.categories)
            state.update {
                it.copy(status = statusOf(MsgKey.MSG_EXPORTED_TO, "path" to sets.displayName(uri)))
            }
        } catch (e: Exception) {
            state.update {
                it.copy(status = statusOf(MsgKey.ERR_SET_EXPORT, "e" to (e.message ?: e.toString())))
            }
        }
    }

    fun importCategorySetFrom(uri: String) {
        scope.launch {
            state.update { it.copy(status = statusOf(MsgKey.MSG_IMPORTING_SET)) }
            try {
                val (newCats, importedInvalidPaths) = withContext(ioDispatcher) {
                    val categories = sets.importFrom(uri)
                    categories to invalidPaths(categories)
                }
                if (newCats.isEmpty()) {
                    state.update { it.copy(status = statusOf(MsgKey.ERR_SET_NO_VALID_FILE)) }
                    return@launch
                }

                val importedPaths = newCats.mapTo(mutableSetOf()) { it.path }
                state.update { current ->
                    val merged = normalizeCategories(current.categories + newCats)
                    val mergedPaths = merged.mapTo(mutableSetOf()) { it.path }
                    val priorInvalid = current.invalidCategoryPaths.filter {
                        it !in importedPaths && it in mergedPaths
                    }
                    val invalidCategoryPaths = (priorInvalid + importedInvalidPaths.filter { it in mergedPaths })
                        .distinct()
                    current.copy(
                        categories = merged,
                        invalidCategoryPaths = invalidCategoryPaths,
                        status = statusOf(MsgKey.MSG_IMPORTED_N, "n" to newCats.size),
                    )
                }
                config.saveConfig()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                state.update {
                    it.copy(status = statusOf(MsgKey.ERR_SET_IMPORT, "e" to (e.message ?: e.toString())))
                }
            }
        }
    }
}
