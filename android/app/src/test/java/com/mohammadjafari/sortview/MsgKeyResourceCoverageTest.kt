package com.mohammadjafari.sortview.ui

import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.MsgKey
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the JVM-only message keys against both Android locale resource sets. */
class MsgKeyResourceCoverageTest {

    private fun androidRoot(): File {
        val candidates = listOf(File(".."), File("android"), File("."))
        return candidates.firstOrNull {
            File(it, "settings.gradle.kts").isFile && File(it, "app").isDirectory
        } ?: error("Could not locate android root from ${File(".").absolutePath}")
    }

    private fun stringNames(file: File): Set<String> =
        Regex("<string\\s+name=\"([^\"]+)\"")
            .findAll(file.readText())
            .map { it.groupValues[1] }
            .toSet()

    @Test
    fun everyMsgKeyHasAnEnglishAndPersianStringAndAnExactRMapping() {
        val values = File(androidRoot(), "app/src/main/res")
        val english = stringNames(File(values, "values/strings.xml"))
        val persian = stringNames(File(values, "values-fa/strings.xml"))
        val generatedIds = R.string::class.java.fields.associate { field ->
            field.name to field.getInt(null)
        }

        for (key in MsgKey.entries) {
            assertTrue("Missing English string ${key.resourceName}", key.resourceName in english)
            assertTrue("Missing Persian string ${key.resourceName}", key.resourceName in persian)
            val idByName = generatedIds[key.resourceName]
            assertTrue("Missing generated R.string.${key.resourceName}", idByName != null)
            assertEquals("Wrong UI mapping for $key", idByName, msgKeyResourceId(key))
        }
    }
}
