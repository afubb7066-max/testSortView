package com.mohammadjafari.sortview.fs

import com.mohammadjafari.sortview.core.controller.FeedDestinationPathResolver
import com.mohammadjafari.sortview.core.model.DateSubfolderFormat
import com.mohammadjafari.sortview.media.groupForExtension
import java.io.File

/** App-layer bridge from media metadata to the platform-neutral per-file destination port. */
internal class DateSubfolderDestinationResolver(
    private val readCandidates: (File) -> FileDateCandidates = { file ->
        DateExtractor.extract(file, groupForExtension(file.extension))
    },
) : FeedDestinationPathResolver {
    override fun resolveDestinationPath(sourcePath: String, categoryPath: String, formatKey: String): String {
        val layout = DateSubfolderFormat.fromStorageKey(formatKey)
        if (layout == DateSubfolderFormat.OFF) return categoryPath
        val relativePath = DateSubfolderResolver.resolve(readCandidates(File(sourcePath)), layout) ?: return categoryPath
        return File(categoryPath, relativePath).path
    }
}
