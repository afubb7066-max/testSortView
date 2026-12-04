import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("java-library")
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.annotation:annotation:1.8.1")
    testImplementation("junit:junit:4.13.2")
}

// Keep CI (`gradle -p android testDebugUnitTest`) running pure-JVM module tests automatically.
tasks.register("testDebugUnitTest") {
    dependsOn("test")
}
