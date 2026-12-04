package com.mohammadjafari.sortview

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rule #14: JVM core/data source sets stay free of Android SDK imports. */
class ModuleBoundaryTest {
    private fun androidRoot(): File = listOf(File(".."), File("android"), File("."))
        .firstOrNull { File(it, "settings.gradle.kts").isFile && File(it, "app").isDirectory }
        ?: error("Could not locate android root from ${File(".").absolutePath}")

    @Test
    fun coreAndDataSourcesNeverImportAndroidFrameworkTypes() {
        val roots = listOf(
            "core/model/src", "core/probe/src", "core/scan/src",
            "core/transfer/src", "core/controller/src", "data/store/src",
        )
        val moduleRoots = listOf(
            "core/model", "core/probe", "core/scan", "core/transfer", "core/controller", "data/store",
        )
        val violations = mutableListOf<String>()
        val androidDependency = Regex("""\b(?:androidx|com\.android)(?:\.|\s*["'])""")
        val appProject = Regex("""project\s*\(\s*["']:\s*app["']\s*\)""")

        for (root in roots) {
            val dir = File(androidRoot(), root)
            dir.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java") }.forEach { file ->
                file.readLines().forEachIndexed { index, raw ->
                    val line = raw.trim()
                    if (!line.startsWith("import ")) return@forEachIndexed
                    val imported = line.removePrefix("import ").substringBefore(" as ").trim()
                    if (imported == "android" || imported.startsWith("android.") ||
                        imported == "androidx" || imported.startsWith("androidx.")
                    ) violations += "${file.path}:${index + 1} import -> $imported"
                }
            }
        }
        for (module in moduleRoots) {
            val dir = File(androidRoot(), module)
            dir.walkTopDown().filter { it.isFile && it.extension in setOf("gradle", "kts") }.forEach { file ->
                file.readLines().forEachIndexed { index, raw ->
                    val code = raw.substringBefore("//")
                    if (androidDependency.containsMatchIn(code)) {
                        violations += "${file.path}:${index + 1} Android Gradle dependency -> ${raw.trim()}"
                    }
                    if (appProject.containsMatchIn(code)) {
                        violations += "${file.path}:${index + 1} dependency on :app -> ${raw.trim()}"
                    }
                }
            }
        }
        assertTrue("JVM module boundary violations:\n${violations.joinToString("\n")}", violations.isEmpty())
    }

    @Test
    fun controllerModuleIsJvmAndDoesNotDependOnApp() {
        val base = androidRoot()
        val settings = File(base, "settings.gradle.kts").readText()
        val build = File(base, "core/controller/build.gradle.kts").readText()
        assertTrue(settings.contains("\":core:controller\""))
        assertTrue(build.contains("id(\"org.jetbrains.kotlin.jvm\")"))
        assertTrue(build.contains("id(\"java-library\")"))
        assertFalse(Regex("""project\s*\(\s*["']:\s*app["']\s*\)""").containsMatchIn(build))
        assertFalse(Regex("""\b(?:com\.android|androidx)\.""").containsMatchIn(build))
    }
}
