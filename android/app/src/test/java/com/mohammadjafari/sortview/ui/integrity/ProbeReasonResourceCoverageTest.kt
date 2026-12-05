package com.mohammadjafari.sortview.ui.integrity

import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.media.probe.ProbeReason
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeReasonResourceCoverageTest {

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
    fun everyProbeReasonHasMappedEnglishAndPersianResources() {
        val values = File(androidRoot(), "app/src/main/res")
        val english = stringNames(File(values, "values/strings.xml"))
        val persian = stringNames(File(values, "values-fa/strings.xml"))
        val generatedNamesById = R.string::class.java.fields.associate { field ->
            field.getInt(null) to field.name
        }

        for (reason in ProbeReason.entries) {
            val resourceName = generatedNamesById[probeReasonStringRes(reason)]
                ?: error("Missing R.string mapping for $reason")
            assertTrue("Missing English string $resourceName for $reason", resourceName in english)
            assertTrue("Missing Persian string $resourceName for $reason", resourceName in persian)
        }
    }
}
