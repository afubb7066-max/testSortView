package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Resolves a per-file transfer directory from its category and persisted date-layout key. */
fun interface FeedDestinationPathResolver {
    fun resolveDestinationPath(sourcePath: String, categoryPath: String, formatKey: String): String
}

/** Default behavior for tests and non-Android callers that do not configure date folders. */
object CategoryRootDestinationPathResolver : FeedDestinationPathResolver {
    override fun resolveDestinationPath(sourcePath: String, categoryPath: String, formatKey: String): String =
        categoryPath
}

/** Resolve metadata and path segments on IO before validating/enqueueing a prepared batch. */
suspend fun FeedDestinationPathResolver.resolveRequests(
    sourcePaths: List<String>,
    categoryPath: String,
    formatKey: String,
): List<TransferEnqueueRequest> = withContext(Dispatchers.IO) {
    sourcePaths.map { source ->
        TransferEnqueueRequest(source, resolveDestinationPath(source, categoryPath, formatKey))
    }
}
