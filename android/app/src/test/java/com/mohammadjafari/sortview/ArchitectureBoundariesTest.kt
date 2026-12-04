package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.SortConstants
import com.mohammadjafari.sortview.ui.theme.SortThemes
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated architecture boundary guard (Modularization Phase 1).
 *
 * Scans Kotlin source imports across `src/main/java/com/mohammadjafari/sortview`
 * and fails unit tests immediately if any forbidden upward or cross-layer
 * dependency is reintroduced.
 */
class ArchitectureBoundariesTest {

    private fun mainSourceRoot(): File {
        val candidates = listOf(
            File("src/main/java/com/mohammadjafari/sortview"),
            File("android/app/src/main/java/com/mohammadjafari/sortview"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate main source root from ${File(".").absolutePath}")
    }

    private fun importsIn(dir: File): List<Pair<String, String>> {
        if (!dir.isDirectory) return emptyList()
        val out = mutableListOf<Pair<String, String>>()
        dir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(mainSourceRoot()).path
                file.readLines().forEach { raw ->
                    val line = raw.trim()
                    if (line.startsWith("import ")) {
                        out += rel to line.removePrefix("import ").substringBefore(" as ").trim()
                    }
                }
            }
        return out
    }

    private fun assertNoForbiddenImports(
        layerPath: String,
        forbiddenPrefixes: List<String>,
    ) {
        val root = mainSourceRoot()
        val layerDir = File(root, layerPath)
        assertTrue("Layer directory must exist: ${layerDir.path}", layerDir.isDirectory)
        val violations = mutableListOf<String>()
        for ((rel, imp) in importsIn(layerDir)) {
            if (forbiddenPrefixes.any { prefix -> imp == prefix || imp.startsWith("$prefix.") }) {
                violations += "$rel -> $imp"
            }
        }
        assertTrue(
            "Forbidden imports in `$layerPath`:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun coreNeverDependsOnUiTransferScanOrAppRoot() {
        assertNoForbiddenImports(
            layerPath = "core",
            forbiddenPrefixes = listOf(
                "com.mohammadjafari.sortview.ui",
                "com.mohammadjafari.sortview.transfer",
                "com.mohammadjafari.sortview.scan",
                "com.mohammadjafari.sortview.MainActivity",
                "com.mohammadjafari.sortview.SortViewApp",
            ),
        )
    }

    @Test
    fun mediaProbeNeverDependsOnDataUiTransferScanFsOrSerialization() {
        assertNoForbiddenImports(
            layerPath = "media/probe",
            forbiddenPrefixes = listOf(
                "com.mohammadjafari.sortview.data",
                "com.mohammadjafari.sortview.ui",
                "com.mohammadjafari.sortview.transfer",
                "com.mohammadjafari.sortview.scan",
                "com.mohammadjafari.sortview.fs",
                "com.mohammadjafari.sortview.MainActivity",
                "com.mohammadjafari.sortview.SortViewApp",
                "kotlinx.serialization",
            ),
        )
    }

    @Test
    fun transferNeverDependsOnUiOrMainActivity() {
        assertNoForbiddenImports(
            layerPath = "transfer",
            forbiddenPrefixes = listOf(
                "com.mohammadjafari.sortview.ui",
                "com.mohammadjafari.sortview.MainActivity",
            ),
        )
    }

    @Test
    fun uiControllersNeverDependOnUiScreensViewModelOrThemes() {
        val root = mainSourceRoot()
        val controllerDir = File(root, "ui/controller")
        assertTrue(controllerDir.isDirectory)
        val violations = mutableListOf<String>()
        for ((rel, imp) in importsIn(controllerDir)) {
            val isUiImport = imp.startsWith("com.mohammadjafari.sortview.ui.") &&
                !imp.startsWith("com.mohammadjafari.sortview.ui.controller.")
            val isRootActivity = imp == "com.mohammadjafari.sortview.MainActivity"
            if (isUiImport || isRootActivity) {
                violations += "$rel -> $imp"
            }
        }
        assertTrue(
            "Forbidden `ui` imports in `ui/controller`:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun coreThemeKeysStayInSyncWithUiSortThemes() {
        val expected = SortConstants.KNOWN_THEMES
        for (key in expected) {
            assertTrue("SortThemes must know `$key`", SortThemes.isKnown(key))
        }
        assertEquals(expected, SortThemes.KEYS.toSet())
    }
}
