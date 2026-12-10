package com.mohammadjafari.sortview.data

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CategorySetStoreImportTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = CategorySetStore(tmp.newFolder("sets"))

    @Test
    fun acceptsPayloadAtExactByteLimit() {
        val store = store()
        val expected = listOf(Category("Photos", "/photos"))
        val json = store.encodeSet("exact", expected).toByteArray(StandardCharsets.UTF_8)
        val payload = json + ByteArray(CategorySetStore.MAX_IMPORT_BYTES - json.size) { ' '.code.toByte() }

        assertEquals(CategorySetStore.MAX_IMPORT_BYTES, payload.size)
        assertEquals(expected, store.importSet(ByteArrayInputStream(payload)))
    }

    @Test
    fun rejectsOversizedPayloadAfterReadingOnlyOneBytePastLimit() {
        val store = store()
        val payload = ByteArray(CategorySetStore.MAX_IMPORT_BYTES * 2) { ' '.code.toByte() }
        val input = ByteArrayInputStream(payload)

        val error = assertThrows(IOException::class.java) { store.importSet(input) }

        assertTrue(error.message!!.contains(CategorySetStore.MAX_IMPORT_BYTES.toString()))
        assertEquals(payload.size - CategorySetStore.MAX_IMPORT_BYTES - 1, input.available())
    }

    @Test
    fun acceptsExactlyTheMaximumNumberOfRawCategoryEntries() {
        val store = store()
        val categories = (0 until CategorySetStore.MAX_IMPORT_CATEGORIES).map { index ->
            Category("Category $index", "/category/$index")
        }
        val payload = store.encodeSet("large", categories).toByteArray(StandardCharsets.UTF_8)

        assertTrue("test payload must fit the byte cap", payload.size <= CategorySetStore.MAX_IMPORT_BYTES)
        assertEquals(
            CategorySetStore.MAX_IMPORT_CATEGORIES,
            store.importSet(ByteArrayInputStream(payload)).size,
        )
    }

    @Test
    fun rejectsTooManyRawEntriesBeforeDuplicateNormalization() {
        val store = store()
        val entry = "{\"name\":\"Same\",\"path\":\"/same\"}"
        val entries = List(CategorySetStore.MAX_IMPORT_CATEGORIES + 1) { entry }.joinToString(",")
        val payload = "{\"categories\":[$entries]}".toByteArray(StandardCharsets.UTF_8)

        assertTrue("test payload must fit the byte cap", payload.size <= CategorySetStore.MAX_IMPORT_BYTES)
        val error = assertThrows(IOException::class.java) {
            store.importSet(ByteArrayInputStream(payload))
        }

        assertTrue(error.message!!.contains(CategorySetStore.MAX_IMPORT_CATEGORIES.toString()))
    }
}
