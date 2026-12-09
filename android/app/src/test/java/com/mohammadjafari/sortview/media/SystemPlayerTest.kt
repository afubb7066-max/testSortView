package com.mohammadjafari.sortview.media

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import com.mohammadjafari.sortview.R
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
    fun unknownExtensionReturnsAnExplicitLocalizedError() {
        val file = File(temporaryFolder.root, "payload.unrecognized-sortview-type").apply {
            writeText("data")
        }

        assertEquals(
            context.getString(R.string.err_unknown_file_type),
            SystemPlayer.openWithSystemApp(context, file.path, file.extension),
        )
    }

    @Test
    fun missingFileReturnsAnExplicitLocalizedError() {
        val missing = File(temporaryFolder.root, "missing.jpg")

        assertEquals(
            context.getString(R.string.err_file_not_found),
            SystemPlayer.openWithSystemApp(context, missing.path, missing.extension),
        )
    }

    @Test
    fun missingCompatibleApplicationReturnsAnExplicitLocalizedError() {
        val file = File(temporaryFolder.root, "photo.jpg").apply { writeText("image") }
        val noHandlerContext = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) {
                throw ActivityNotFoundException("no handler")
            }
        }

        assertEquals(
            context.getString(R.string.err_no_compatible_app),
            SystemPlayer.openWithSystemApp(noHandlerContext, file.path, file.extension),
        )
    }
}
