package com.mohammadjafari.sortview.data

import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TemporaryFolder
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadow.api.Shadow
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CategorySetsImportTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private class TrackingInputStream(bytes: ByteArray) : ByteArrayInputStream(bytes) {
        var closed = false
            private set

        override fun close() {
            closed = true
            super.close()
        }
    }

    private val resolver get() = RuntimeEnvironment.getApplication().contentResolver

    private fun register(uri: Uri, stream: TrackingInputStream) {
        val shadow = Shadow.extract(resolver) as ShadowContentResolver
        shadow.registerInputStream(uri, stream)
    }

    @Test
    fun importsContentUriAndClosesProviderStream() {
        val uri = Uri.parse("content://category-sets/picked.json")
        val expected = listOf(Category("Photos", "/photos"))
        val json = CategorySetStore(File(tmp.root, "encode"))
            .encodeSet("picked", expected)
            .toByteArray(StandardCharsets.UTF_8)
        val stream = TrackingInputStream(json)
        register(uri, stream)

        val imported = CategorySets(File(tmp.root, "files"), resolver).importFrom(uri)

        assertEquals(expected, imported)
        assertTrue("provider stream must be closed", stream.closed)
    }

    @Test
    fun propagatesByteLimitFailureAndStillClosesProviderStream() {
        val uri = Uri.parse("content://category-sets/too-large.json")
        val stream = TrackingInputStream(
            ByteArray(CategorySetStore.MAX_IMPORT_BYTES + 1) { ' '.code.toByte() },
        )
        register(uri, stream)

        val error = assertThrows(IOException::class.java) {
            CategorySets(File(tmp.root, "files"), resolver).importFrom(uri)
        }

        assertTrue(error.message!!.contains(CategorySetStore.MAX_IMPORT_BYTES.toString()))
        assertTrue("provider stream must close on failure", stream.closed)
    }
}
