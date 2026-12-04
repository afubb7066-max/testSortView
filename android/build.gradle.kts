// Root build file for the SortView Android port.
// Desktop reference implementation lives in ../desktop (Python/PyQt6, not built here).
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21" apply false
}

val diagLogs = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.CopyOnWriteArrayList<String>>()

allprojects {
    tasks.configureEach {
        val bucket = diagLogs.computeIfAbsent(path) { java.util.concurrent.CopyOnWriteArrayList() }
        logging.addStandardErrorListener { chunk ->
            chunk.toString().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                if (bucket.size < 20) bucket.add("ERR: ${it.take(240)}")
            }
        }
        logging.addStandardOutputListener { chunk ->
            chunk.toString().lineSequence().map { it.trim() }.filter {
                it.startsWith("e:") || it.contains("FAILED") || it.contains("Error") || it.contains("Exception")
            }.forEach {
                if (bucket.size < 20) bucket.add("OUT: ${it.take(240)}")
            }
        }
    }
    tasks.withType(org.gradle.api.tasks.testing.Test::class.java).configureEach {
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.SHORT
        }
    }
}

gradle.taskGraph.afterTask(object : org.gradle.api.Action<org.gradle.api.Task> {
    override fun execute(t: org.gradle.api.Task) {
        val fail = t.state.failure ?: return
        println("::error::TASK_FAILED ${t.path}: ${fail.message?.replace('\n', ' ')?.take(240)}")
        var cause = fail.cause
        var depth = 0
        while (cause != null && depth < 4) {
            println("::error::CAUSE[$depth]: ${cause.javaClass.simpleName}: ${cause.message?.replace('\n', ' ')?.take(240)}")
            cause = cause.cause
            depth++
        }
        diagLogs[t.path]?.take(12)?.forEach { line ->
            println("::error::$line")
        }
    }
})
