package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.SortConstants
import com.mohammadjafari.sortview.ui.theme.SortThemes
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated architecture boundary guard across all 7 Gradle modules
 * (Modularization Phases 1–4).
 *
 * Scans Kotlin sources across `:core:model`, `:core:probe`, `:core:scan`,
 * `:core:transfer`, `:core:controller`, `:data:store`, and `:app` and fails unit tests immediately
 * if any forbidden upward, cross-layer, Android-SDK, or global-singleton
 * dependency is introduced.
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
    fun coreTransferNeverDependsOnDataUiTransferServiceScanAndroidOrAppRoot() {
        assertNoForbiddenImports(
            relativeDir = "core/transfer/src/main/kotlin",
            forbiddenPrefixes = listOf(
                "com.mohammadjafari.sortview.data",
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

    /** New pure-JVM controller module boundary rule (Rule #14). */
    @Test
    fun coreControllerImportsNoAndroidFrameworkTypes() {
        val imports = importsIn(File(androidRoot(), "core/controller/src"))
        val violations = imports.filter { (_, imp) ->
            imp == "android" || imp.startsWith("android.") || imp == "androidx" || imp.startsWith("androidx.")
        }
        assertTrue("Android imports in :core:controller: $violations", violations.isEmpty())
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
    fun androidControllerAdaptersNeverDependOnUiScreensViewModelOrThemes() {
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
    fun uiIntegrityNeverConstructsConcreteStoresOrDelegatesDirectly() {
        assertNoForbiddenImports(
            relativeDir = "app/src/main/java/com/mohammadjafari/sortview/ui/integrity",
            forbiddenPrefixes = listOf(
                "com.mohammadjafari.sortview.data.integrity",
                "com.mohammadjafari.sortview.media.probe.DefaultAndroidProbeDelegate",
            ),
        )
    }

    /**
     * Phase 4 Rule #12: No `@Composable` UI screen/component file may directly
     * import or instantiate concrete `:data` stores or `:media` / `:scan` /
     * `:transfer` engines — those must come via `SortViewModel` or `AppGraph`.
     */
    @Test
    fun uiScreensNeverInstantiateConcreteDataStoresOrMediaEngines() {
        val uiRoot = File(androidRoot(), "app/src/main/java/com/mohammadjafari/sortview/ui")
        assertTrue(uiRoot.isDirectory)
        val excludedFiles = setOf("SortViewModel.kt", "PickerSupport.kt")
        val forbiddenTypes = listOf(
            "AppConfigStore",
            "AndroidPrefs",
            "CategorySets",
            "CategorySetStore",
            "IntegrityIgnoreStore",
            "AtomicJsonStore",
            "AtomicProbeCacheStorage",
            "createDiskProbeCache",
            "ThumbnailEngine",
            "DefaultAndroidProbeDelegate",
            "FileProbe",
            "ProbeCache",
            "IntegrityScanner",
            "ScanCache",
            "FolderScanner",
            "TransferEngine",
            "TransferCoordinator",
        )
        val ctorPattern = Regex("""\b(${forbiddenTypes.joinToString("|")})\s*\(""")
        val violations = mutableListOf<String>()
        val scannedRelPaths = mutableListOf<String>()
        uiRoot.walkTopDown()
            .filter { file ->
                file.isFile &&
                    file.extension == "kt" &&
                    file.name !in excludedFiles &&
                    !file.relativeTo(uiRoot).path.startsWith("controller" + File.separator)
            }
            .forEach { file ->
                val rel = file.relativeTo(androidRoot()).path
                scannedRelPaths += file.relativeTo(uiRoot).path.replace('\\', '/')
                file.readLines().forEachIndexed { idx, raw ->
                    val line = raw.substringBefore("//").trim()
                    if (line.startsWith("import ")) {
                        val imp = line.removePrefix("import ").substringBefore(" as ").trim()
                        if (forbiddenTypes.any { t -> imp.endsWith(".$t") }) {
                            violations += "$rel:${idx + 1} import -> $imp"
                        }
                    } else {
                        val match = ctorPattern.find(line)
                        if (match != null) {
                            violations += "$rel:${idx + 1} direct call -> ${match.groupValues[1]}("
                        }
                    }
                }
            }
        for (subpkg in listOf("feed/", "picker/", "sort/", "preview/", "setup/")) {
            assertTrue(
                "Expected ui/$subpkg composables to be covered by Rule #12",
                scannedRelPaths.any { it.startsWith(subpkg) },
            )
        }
        assertTrue(
            "UI screen(s) directly referencing concrete store/engine types:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    /**
     * Phase 3 Rule #9: No global mutable singletons (`object` holding mutable
     * state or process-wide flows/queues) anywhere in `:app` outside the
     * explicit wiring root (`SortViewApp` / `AppGraph`).
     */
    @Test
    fun noGlobalMutableSingletonsOutsideWiringRoot() {
        val appSrc = File(androidRoot(), "app/src/main/java/com/mohammadjafari/sortview")
        val allowedRoots = setOf("SortViewApp.kt", "AppGraph.kt")
        val objectDecl = Regex("""^\s*(?:internal\s+|private\s+)?object\s+(\w+)""")
        val mutableField = Regex(
            """^\s*(?:@Volatile\s+)?(?:private\s+|internal\s+)?(?:var\s+|val\s+\w+\s*=\s*(?:MutableStateFlow|MutableSharedFlow|ConcurrentLinkedQueue|ConcurrentHashMap))""",
        )
        val violations = mutableListOf<String>()
        appSrc.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name !in allowedRoots }
            .forEach { file ->
                var currentObject: String? = null
                var braceDepth = 0
                for ((idx, raw) in file.readLines().withIndex()) {
                    val line = raw.substringBefore("//").trim()
                    if (currentObject == null) {
                        val m = objectDecl.find(line)
                        if (m != null && !line.contains("companion object")) {
                            currentObject = m.groupValues[1]
                            braceDepth = line.count { it == '{' } - line.count { it == '}' }
                            if (braceDepth <= 0) currentObject = null
                        }
                    } else {
                        if (braceDepth == 1 && mutableField.containsMatchIn(line)) {
                            violations += "${file.relativeTo(androidRoot()).path}:${idx + 1} in object $currentObject -> $line"
                        }
                        braceDepth += line.count { it == '{' } - line.count { it == '}' }
                        if (braceDepth <= 0) currentObject = null
                    }
                }
            }
        assertTrue(
            "Global mutable singleton(s) found outside wiring root:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    /**
     * Rule #13: generated Android resources stay at presentation and wiring
     * boundaries. Domain controllers must express messages with core MsgKey,
     * never Android's generated `R` class.
     */
    @Test
    fun androidResourceReferencesStayAtUiWiringAndServiceBoundaries() {
        val androidSrc = androidRoot()
        val appPrefix = "app/src/main/java/com/mohammadjafari/sortview/"
        val allowedRootFiles = setOf("MainActivity.kt", "SortViewApp.kt", "AppGraph.kt")
        val allowedServiceFiles = setOf("transfer/TransferService.kt")
        fun isAllowed(relativePath: String): Boolean {
            if (!relativePath.startsWith(appPrefix)) return false
            val local = relativePath.removePrefix(appPrefix)
            val isUiPresentation = local.startsWith("ui/") && !local.startsWith("ui/controller/")
            return isUiPresentation || local in allowedRootFiles || local in allowedServiceFiles
        }

        val resourceReference = Regex("""(?:\bR|\b[\w.]+\.R)\.[A-Za-z_][A-Za-z0-9_]*\b""")
        val violations = mutableListOf<String>()
        androidSrc.walkTopDown()
            .filter { file ->
                if (!file.isFile || file.extension != "kt") return@filter false
                val rel = file.relativeTo(androidSrc).path.replace(File.separatorChar, '/')
                "/src/main/" in "/$rel"
            }
            .forEach { file ->
                val rel = file.relativeTo(androidSrc).path.replace(File.separatorChar, '/')
                val allowed = isAllowed(rel)
                file.readLines().forEachIndexed { index, raw ->
                    val trimmed = raw.trimStart()
                    if (trimmed.startsWith("*") || trimmed.startsWith("/*") || trimmed.startsWith("*/")) {
                        return@forEachIndexed
                    }
                    val code = raw.substringBefore("//").trim()
                    if (!allowed && code.startsWith("import ")) {
                        val imp = code.removePrefix("import ").substringBefore(" as ").trim()
                        if (imp == "R" || imp.endsWith(".R") || ".R." in imp) {
                            violations += "$rel:${index + 1} import -> $imp"
                        }
                    }
                    if (!allowed && resourceReference.containsMatchIn(code)) {
                        violations += "$rel:${index + 1} directly references Android R"
                    }
                }
            }
        assertTrue(
            "Android R imports/references are forbidden outside UI/wiring/service boundaries (Rule #13):\n" +
                violations.joinToString("\n"),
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
