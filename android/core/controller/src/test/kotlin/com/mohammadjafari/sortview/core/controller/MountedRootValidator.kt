package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.fs.DestinationPathValidator
import java.io.File

internal class MountedRootValidator(private val root: File) : DestinationPathValidator {
    private fun normalized(file: File): String =
        runCatching { file.canonicalPath }.getOrDefault(file.absolutePath).trimEnd('/')

    override fun volumeRootFor(path: File): File? {
        val rootPath = normalized(root)
        val targetPath = normalized(path)
        return if (targetPath == rootPath || targetPath.startsWith("$rootPath/")) root else null
    }

    override fun isValidDestination(destination: File): Boolean =
        destination.isAbsolute && volumeRootFor(destination) != null && normalized(destination) != normalized(root)
}
