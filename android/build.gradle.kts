// Root build file for the SortView Android port.
// Desktop reference implementation lives in ../desktop (Python/PyQt6, not built here).
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21" apply false
}

if (System.getenv("GITHUB_ACTIONS") == "true") {
    val errLines = java.util.Collections.synchronizedList(mutableListOf<String>())
    allprojects {
        tasks.configureEach {
            val buf = StringBuilder()
            val listener = org.gradle.api.logging.StandardOutputListener { seq ->
                buf.append(seq)
                while (true) {
                    val idx = buf.indexOf("\n")
                    if (idx < 0) break
                    val line = buf.substring(0, idx).trim()
                    buf.delete(0, idx + 1)
                    if (line.startsWith("e: ") || line.contains("Unresolved reference") || line.contains("Type mismatch") || line.contains("error:")) {
                        if (errLines.size < 15) errLines.add(line)
                    }
                }
            }
            logging.addStandardErrorListener(listener)
            logging.addStandardOutputListener(listener)
        }
    }
    gradle.taskGraph.afterTask(object : org.gradle.api.Action<org.gradle.api.Task> {
        override fun execute(task: org.gradle.api.Task) {
            val f = task.state.failure ?: return
            var root: Throwable = f
            while (root.cause != null && root.cause !== root) root = root.cause!!
            println("::error::TASK ${task.path} FAILED: ${root.javaClass.simpleName}: ${root.message?.replace("\n", " | ")}")
            errLines.forEach { println("::error::${it.replace("\n", " | ")}") }
        }
    })
}
