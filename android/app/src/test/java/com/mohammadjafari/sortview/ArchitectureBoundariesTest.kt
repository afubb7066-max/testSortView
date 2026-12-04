package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.SortConstants
import com.mohammadjafari.sortview.ui.theme.SortThemes
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated architecture boundary guard across all Gradle modules
 * (Modularization Phases 1 & 2).
 *
 * Scans Kotlin source imports across `:core:model`, `:core:probe`, `:core:scan`,
 * `:data:store`, and `:app` and fails unit tests immediately if any forbidden
 * upward, cross-layer, or Android-SDK dependency is introduced.
 */
class ArchitectureBoundariesTest {

    private fun androidRoot(): File {
        val candidates = listOf(
            File(".."),      // when Gradle runs tests with cwd = android/app
            File("android"), // when run from repo root
            File("."),
        )
        return candidates.firstOrNull {
            File(it, "settings.gradle.kts").isFile && File(it, "app").isDirectory
        } ?: error("Could not locate android root from ${File(".").absolutePath}")
    }

    private fun importsIn(dir: File): List<Pair<String, String>> {
        if (!dir.isDirectory) return emptyList()
        val base = androidRoot()
        val out = mutableListOf<Pair<String, String>>()
        dir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(base).path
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
        relativeDir: String,
        forbiddenPrefixes: List<String>,
    ) {
        val target = File(androidRoot(), relativeDir)
        assertTrue("Directory must exist: ${target.path}", target.isDirectory)
        val violations = mutableListOf<String>()
        for ((rel, imp) in importsIn(target)) {
            if (forbiddenPrefixes.any { prefix -> imp == prefix || imp.startsWith("$prefix.") }) {
                violations += "$rel -> $imp"
            }
        }
        assertTrue(
            "Forbidden imports in `$relativeDir`:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun coreModelNeverDependsOnDataUiTransferScanAndroidOrSerialization() {
        assertNoForbiddenImports(
            relativeDir = "core/model/src/main/kotlin",
            forbiddenPrefixes = listOf(
                "com.mohammadjafari.sortview.data",
                "com.mohammadjafari.sortview.ui",
                "com.mohammadjafari.sortview.transfer",
                "com.mohammadjafari.sortview.scan",
                "com.mohammadjafari.sortview.MainActivity",
                "com.mohammadjafari.sortview.SortViewApp",
                "android",
                "kotlinx.serialization",
            ),
        )
    }

    @Test
    fun coreProbeNeverDependsOnDataUiTransferScanFsAndroidOrSerialization() {
        assertNoForbiddenImports(
            relativeDir = "core/probe/src/main/kotlin",
            forbiddenPrefixes = listOf(
                "com.mohammadjafari.sortview.data",
                "com.mohammadjafari.sortview.ui",
                "com.mohammadjafari.sortview.transfer",
                "com.mohammadjafari.sortview.scan",
                "com.mohammadjafari.sortview.fs",
                "com.mohammadjafari.sortview.MainActivity",
                "com.mohammadjafari.sortview.SortViewApp",
                "android",
                "kotlinx.serialization",
            ),
        )
    }

    @Test
    fun coreScanNeverDependsOnDataUiTransferAndroidOrAppRoot() {
        assertNoForbiddenImports(
            relativeDir = "core/scan/src/main/kotlin",
            forbiddenPrefixes = listOf(
                "com.mohammadjafari.sortview.data",
                "com.mohammadjafari.sortview.ui",
                "com.mohammadjafari.sortview.transfer",
                "com.mohammadjafari.sortview.MainActivity",
                "com.mohammadjafari.sortview.SortViewApp",
                "android",
            ),
        )
    }

    @Test
    fun dataStoreNeverDependsOnUiTransferScanAndroidOrAppRoot() {
        assertNoForbiddenImports(
            relativeDir = "data/store/src/main/kotlin",
            forbiddenPrefixes = listOf(
                "com.mohammadjafari.sortview.ui",
                "com.mohammadjafari.sortview.transfer",
                "com.mohammadjafari.sortview.scan",
                "com.mohammadjafari.sortview.MainActivity",
                "com.mohammadjafari.sortview.SortViewApp",
                "android",
            ),
        )
    }

    @Test
    fun appCoreI18nNeverDependsOnDataUiTransferScanOrAppRoot() {
        assertNoForbiddenImports(
            relativeDir = "app/src/main/java/com/mohammadjafari/sortview/core",
            forbiddenPrefixes = listOf(
                "com.mohammadjafari.sortview.data",
                "com.mohammadjafari.sortview.ui",
                "com.mohammadjafari.sortview.transfer",
                "com.mohammadjafari.sortview.scan",
                "com.mohammadjafari.sortview.MainActivity",
                "com.mohammadjafari.sortview.SortViewApp",
            ),
        )
    }

    @Test
    fun transferNeverDependsOnUiOrMainActivity() {
        assertNoForbiddenImports(
            relativeDir = "app/src/main/java/com/mohammadjafari/sortview/transfer",
            forbiddenPrefixes = listOf(
                "com.mohammadjafari.sortview.ui",
                "com.mohammadjafari.sortview.MainActivity",
            ),
        )
    }

    @Test
    fun uiControllersNeverDependOnUiScreensViewModelOrThemes() {
        val controllerDir = File(androidRoot(), "app/src/main/java/com/mohammadjafari/sortview/ui/controller")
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
