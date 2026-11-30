// v1.4.1: buildSrc hosts the launcher-PNG renderer because java.desktop
// (java.awt.*) is NOT resolvable inside android/app/build.gradle.kts once
// the Android Gradle plugin is applied — AGP changes the Kotlin DSL script
// compilation classpath and every java.awt reference fails with
// "Unresolved reference: awt", killing ALL Gradle invocations (even
// testDebugUnitTest) at script compilation. That is the real v1.4.0 CI
// break. Normal Kotlin/JVM compilation (buildSrc) sees the full JDK, so
// the renderer lives here and the generateLauncherPngs task just calls it.
// No pinned toolchain: buildSrc inherits the JDK that runs the build
// (temurin 17 on CI).
plugins {
    kotlin("jvm") version "2.0.21"
}

repositories {
    mavenCentral()
}
