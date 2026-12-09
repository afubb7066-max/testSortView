package com.mohammadjafari.sortview.media

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class SystemPlayerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Test
    fun unknownExtensionReturnsAnExplicitErrorCategory() {
        val file = File(temporaryFolder.root, "payload.unrecognized-sortview-type").apply {
            writeText("data")
        }

        assertEquals(
            SystemPlayerError.UNKNOWN_FILE_TYPE,
            SystemPlayer.openWithSystemApp(context, file.path, file.extension),
        )
    }

    @Test
    fun missingFileReturnsAnExplicitErrorCategory() {
        val missing = File(temporaryFolder.root, "missing.jpg")

        assertEquals(
            SystemPlayerError.FILE_NOT_FOUND,
            SystemPlayer.openWithSystemApp(context, missing.path, missing.extension),
        )
    }

    @Test
    fun missingCompatibleApplicationReturnsAnExplicitErrorCategory() {
        val file = File(temporaryFolder.root, "photo.jpg").apply { writeText("image") }
        val noHandlerContext = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) {
                throw ActivityNotFoundException("no handler")
            }
        }

        assertEquals(
            SystemPlayerError.NO_COMPATIBLE_APP,
            SystemPlayer.openWithSystemApp(noHandlerContext, file.path, file.extension),
        )
    }
}
