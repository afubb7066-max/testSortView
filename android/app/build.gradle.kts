import java.io.File
import java.io.IOException
import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.mohammadjafari.sortview"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mohammadjafari.sortview"
        minSdk = 26
        targetSdk = 35
        versionCode = 17
        versionName = "1.4.1"
    }

    // Phase 5 release signing: the release-apk.yml workflow exposes the
    // four GitHub Secrets as environment variables; when they are absent
    // (a plain local build) the release APK is simply built unsigned so
    // assembleRelease keeps succeeding everywhere.
    signingConfigs {
        create("release") {
            val ksPath = System.getenv("SORTVIEW_KEYSTORE_FILE")
            if (ksPath != null) {
                storeFile = File(ksPath)
                storePassword = System.getenv("SORTVIEW_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("SORTVIEW_KEY_ALIAS")
                keyPassword = System.getenv("SORTVIEW_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            // v1.2.0: R8 + resource shrinking cut the release APK roughly in
            // half (the v1.1.0 build shipped ~11.4 MB with every unused
            // library byte inside). The keep rules for
            // kotlinx-serialization / Media3 / Coil / commons-compress+xz
            // live in proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (System.getenv("SORTVIEW_KEYSTORE_FILE") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Phase 1 core: coroutines for the scanner/transfer workers,
    // kotlinx-serialization for the desktop-compatible config.json,
    // Coil for image thumbnails, ViewModel wiring for Compose.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("io.coil-kt:coil-compose:2.7.0")

    // v1.0.2: animated GIF decoding (desktop QMovie parity) — coil-compose
    // alone decodes only the FIRST frame of a GIF; coil-gif brings the
    // animated decoders registered in SortViewApp (ImageDecoder on API 28+,
    // GifDecoder on API 26-27).
    implementation("io.coil-kt:coil-gif:2.7.0")

    implementation("androidx.core:core-ktx:1.15.0")

    // Phase 5 splash screen (Theme.SplashScreen backport; the Starting
    // theme lives in res/values/themes.xml).
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    // Phase 2 thumbnails: commons-compress provides the archive first-image
    // previews for tar/tar.gz (the desktop's tarfile module) and 7z (the
    // desktop's py7zr). zip rides java.util.zip. RAR stays on the type card,
    // exactly like the portable desktop build without unrar (main.py L1094);
    // junrar remains an optional later upgrade (ROADMAP mapping table).
    implementation("org.apache.commons:commons-compress:1.27.1")

    // v1.0.2: LZMA/XZ codec for 7z thumbnails — commons-compress needs the
    // tukaani codec for the LZMA/LZMA2 streams that virtually every .7z
    // archive uses; without it SevenZFile throws on the audio/video streams
    // and 7z archives stay on the type card (py7zr parity).
    implementation("org.tukaani:xz:1.10")

    // Phase 3 preview: Media3/ExoPlayer replaces the desktop's Qt Multimedia
    // + libVLC + ffplay stack (ROADMAP mapping table). Video loops forever
    // (REPEAT_MODE_ONE == setLoops(-1)), audio plays without a video surface.
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")

    // JVM regression tests (PathsTest, UndoCoordinatorTest,
    // TransferEngineTest, FeedPrefsTest) — run in CI via testDebugUnitTest.
    testImplementation("junit:junit:4.13.2")
}

// ---------------------------------------------------------------------
// v1.2.0: Vazirmatn font download (OFL licence). The TTF binaries are not
// committed to the repo (push tooling here only carries text), so the
// build fetches the pinned release from jsDelivr with a raw.githubusercontent
// fallback and places them in res/font. Only downloads when a file is
// missing, so local rebuilds stay offline-friendly once populated.
// ---------------------------------------------------------------------
val fontDir = file("src/main/res/font")
val vazirFonts = mapOf(
    "vazirmatn_regular.ttf" to "Vazirmatn-Regular.ttf",
    "vazirmatn_medium.ttf" to "Vazirmatn-Medium.ttf",
    "vazirmatn_bold.ttf" to "Vazirmatn-Bold.ttf",
)
val vazirTag = "v33.003"

// v1.3.0: SHA-256 of the pinned TTFs (computed from the tagged release on
// jsDelivr). A mirror serving tampered or truncated bytes now fails the
// build instead of shipping a broken font.
val vazirSha256 = mapOf(
    "vazirmatn_regular.ttf" to "b69fd4c680b8f3f225feabcc655a2c585d97627b8f5f5c0f9985e894069f3a56",
    "vazirmatn_medium.ttf" to "b986623e4ddef10755e04be39f8ea7bcb1dc08bfe8dd0aa6af395736f256ad4a",
    "vazirmatn_bold.ttf" to "f635fdbea28f265de395ba83b4b1570dcf2f58d13c65469e61903b1c2d2ae723",
)

// v1.4.1: register BOTH custom tasks FIRST and keep typed TaskProvider
// references. The v1.4.0 break: preBuild depended on the STRING
// "generateLauncherPngs" while the task itself was registered LATER in
// this file — that cut every Gradle invocation (even testDebugUnitTest)
// at configuration time, seconds into the CI job. Typed providers wired
// at the end of the file work under any ordering.
val downloadVazirmatn = tasks.register("downloadVazirmatn") {
    description = "Fetch the Vazirmatn TTFs into res/font (OFL licence)."
    onlyIf { vazirFonts.keys.any { !File(fontDir, it).exists() } }
    doLast {
        fontDir.mkdirs()
        vazirFonts.forEach { (target, sourceName) ->
            val out = File(fontDir, target)
            if (!out.exists()) {
                val urls = listOf(
                    "https://cdn.jsdelivr.net/gh/rastikerdar/vazirmatn@${vazirTag}/fonts/ttf/${sourceName}",
                    "https://raw.githubusercontent.com/rastikerdar/vazirmatn/${vazirTag}/fonts/ttf/${sourceName}",
                )
                var fetched = false
                var lastError: Exception? = null
                for (url in urls) {
                    try {
                        val bytes = URI(url).toURL().readBytes()
                        if (bytes.size < 10_000) throw IOException("suspiciously small font payload")
                        // v1.3.0: verify the pinned SHA-256 BEFORE writing —
                        // a wrong/malicious mirror fails the build loudly.
                        val actual = MessageDigest.getInstance("SHA-256")
                            .digest(bytes)
                            .joinToString("") { "%02x".format(it) }
                        val expected = vazirSha256[target]
                        if (actual != expected) {
                            throw IOException(
                                "SHA-256 mismatch for ${sourceName}: " +
                                    "expected ${expected?.take(12)}…, got ${actual.take(12)}…",
                            )
                        }
                        out.writeBytes(bytes)
                        fetched = true
                        break
                    } catch (e: Exception) {
                        lastError = e
                    }
                }
                if (!fetched) {
                    throw IOException(
                        "Could not download ${sourceName} (OFL font): ${lastError?.message}",
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------
// v1.4.0: raster launcher icons. Until now the APK carried ONLY
// mipmap-anydpi-v26/ic_launcher.xml — a vector adaptive icon with NO PNG
// fallback at any density. Google Chrome (and the Downloads / package
// installer sheets on several devices) crashes at the end of an APK
// download when the app icon has no raster drawable to decode, so the
// download of SortView itself killed Chrome and the APK never installed.
// This task renders the SortView logo — the indigo #3D5AF1 tile, a white
// 2×2 sorting grid and a white transfer arrow — with anti-aliased
// Graphics2D into the five standard launcher densities. The anydpi-v26
// adaptive icon stays for API 26+ theming.
// v1.4.1 hardening: headless AWT set explicitly, resDir precomputed
// outside the task, a plain for-loop (no forEach/return@forEach), and
// every written PNG is size-verified (>100 bytes) so a silent ImageIO
// failure breaks the build instead of shipping a broken icon.
// ---------------------------------------------------------------------
val launcherPngSizes = mapOf(
    "mdpi" to 48,
    "hdpi" to 72,
    "xhdpi" to 96,
    "xxhdpi" to 144,
    "xxxhdpi" to 192,
)

// v1.4.1: resolved once at configuration time — task actions must not
// re-resolve project paths at execution time.
val resDir = file("src/main/res")

val generateLauncherPngs = tasks.register("generateLauncherPngs") {
    description = "Render the raster launcher PNGs (48..192 px) Chrome needs."
    onlyIf {
        launcherPngSizes.keys.any { d -> !File(resDir, "mipmap-$d/ic_launcher.png").isFile }
    }
    doLast {
        System.setProperty("java.awt.headless", "true")
        for ((density, px) in launcherPngSizes) {
            val outDir = File(resDir, "mipmap-$density")
            val out = File(outDir, "ic_launcher.png")
            if (out.isFile && out.length() > 0) continue
            outDir.mkdirs()
            val img = java.awt.image.BufferedImage(px, px, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            val g = img.createGraphics()
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(java.awt.RenderingHints.KEY_STROKE_CONTROL, java.awt.RenderingHints.VALUE_STROKE_PURE)
            try {
                // Rounded indigo tile (#3D5AF1).
                g.color = java.awt.Color(0x3D, 0x5A, 0xF1)
                g.fill(java.awt.geom.RoundRectangle2D.Float(
                    0f, 0f, px.toFloat(), px.toFloat(),
                    px * 0.22f, px * 0.22f,
                ))
                // The 2×2 sorting grid: two solid + two semi-transparent
                // white cells.
                val cell = px * 0.26f
                val gap = px * 0.10f
                val x0 = px * 0.18f
                val y0 = px * 0.18f
                val corner = px * 0.07f
                g.color = java.awt.Color.WHITE
                g.fill(java.awt.geom.RoundRectangle2D.Float(x0, y0, cell, cell, corner, corner))
                g.fill(java.awt.geom.RoundRectangle2D.Float(
                    x0 + cell + gap, y0 + cell + gap, cell, cell, corner, corner,
                ))
                g.color = java.awt.Color(255, 255, 255, 150)
                g.fill(java.awt.geom.RoundRectangle2D.Float(
                    x0 + cell + gap, y0, cell, cell, corner, corner,
                ))
                g.fill(java.awt.geom.RoundRectangle2D.Float(
                    x0, y0 + cell + gap, cell, cell, corner, corner,
                ))
                // White transfer arrow across the grid (file moving out).
                g.color = java.awt.Color.WHITE
                g.stroke = java.awt.BasicStroke(px * 0.055f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND)
                val ax0 = px * 0.30f
                val ay0 = px * 0.74f
                val ax1 = px * 0.74f
                val ay1 = px * 0.30f
                g.drawLine((ax0).toInt(), (ay0).toInt(), (ax1).toInt(), (ay1).toInt())
                // Arrow head.
                val head = px * 0.14f
                g.fill(java.awt.Polygon(
                    intArrayOf((ax1).toInt(), (ax1 - head).toInt(), (ax1).toInt(), (ax1 - head * 0.35f).toInt()),
                    intArrayOf((ay1 - head * 0.1f).toInt(), (ay1 + head * 0.45f).toInt(), (ay1 + head * 0.75f).toInt(), (ay1 + head * 0.1f).toInt()),
                    4,
                ))
            } finally {
                g.dispose()
            }
            javax.imageio.ImageIO.write(img, "png", out)
            // v1.4.1: ImageIO.write returns false (and writes nothing) when
            // no PNG writer accepts the call — verify the output is a real
            // file with a real payload instead of shipping a broken icon.
            if (!out.isFile || out.length() < 100) {
                throw IOException(
                    "generateLauncherPngs: $density/ic_launcher.png was not written " +
                        "(${if (out.isFile) "${out.length()} bytes" else "no file"})",
                )
            }
        }
    }
}

// v1.4.1: wired LAST, with typed TaskProvider references — see the note
// above downloadVazirmatn for why the string form broke the build.
tasks.named("preBuild") {
    dependsOn(downloadVazirmatn, generateLauncherPngs)
}
