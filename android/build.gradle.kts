// Root build file for the SortView Android port.
// Desktop reference implementation lives in ../desktop (Python/PyQt6, not built here).
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21" apply false
}

// Surface the exact failed JVM test in the GitHub Actions check annotations,
// so CI failures remain diagnosable even if runner log archives are unavailable.
subprojects {
    tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
        val testTaskPath = path
        addTestListener(object : org.gradle.api.tasks.testing.TestListener {
            override fun beforeSuite(suite: org.gradle.api.tasks.testing.TestDescriptor) = Unit
            override fun afterSuite(
                suite: org.gradle.api.tasks.testing.TestDescriptor,
                result: org.gradle.api.tasks.testing.TestResult,
            ) = Unit
            override fun beforeTest(test: org.gradle.api.tasks.testing.TestDescriptor) {
                val runnerTemp = System.getenv("RUNNER_TEMP")?.takeIf { it.isNotBlank() } ?: return
                val testLabel = "$testTaskPath ${test.className ?: "?"}.${test.name}"
                runCatching {
                    java.io.File(runnerTemp, "jvm-test-progress.log").appendText(
                        "${java.time.Instant.now()} $testLabel${System.lineSeparator()}",
                    )
                }
            }
            override fun afterTest(
                test: org.gradle.api.tasks.testing.TestDescriptor,
                result: org.gradle.api.tasks.testing.TestResult,
            ) {
                if (result.resultType == org.gradle.api.tasks.testing.TestResult.ResultType.FAILURE) {
                    val detail = result.exceptions.joinToString(" | ") { error ->
                        "${error.javaClass.simpleName}: ${error.message?.lineSequence()?.firstOrNull().orEmpty()}"
                    }
                    val message = "$testTaskPath ${test.className ?: "?"}.${test.name}: $detail"
                        .take(1500)
                        .replace("%", "%25")
                        .replace("\r", "%0D")
                        .replace("\n", "%0A")
                        .replace(":", "%3A")
                        .replace(",", "%2C")
                    println("::error title=JUnit test failure::$message")
                }
            }
        })
    }
}

gradle.addListener(object : org.gradle.api.execution.TaskExecutionListener {
    override fun beforeExecute(task: org.gradle.api.Task) = Unit

    override fun afterExecute(task: org.gradle.api.Task, state: org.gradle.api.tasks.TaskState) {
        val failure = state.failure ?: return
        val details = generateSequence(failure as Throwable?) { it.cause }
            .map { "${it.javaClass.simpleName}: ${it.message?.lineSequence()?.firstOrNull().orEmpty()}" }
            .joinToString(" <- ")
            .take(1500)
            .replace("%", "%25")
            .replace("\r", "%0D")
            .replace("\n", "%0A")
            .replace(":", "%3A")
            .replace(",", "%2C")
        println("::error title=Gradle task failure::$task $details")
    }
})
