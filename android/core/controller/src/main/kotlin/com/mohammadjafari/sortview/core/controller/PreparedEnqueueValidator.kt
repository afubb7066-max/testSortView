package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.TransferEnqueueRequest
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.Paths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class PreparedEnqueueCheck(
    val queueable: List<TransferEnqueueRequest>,
    val sameFolderPaths: List<String>,
    val invalidPaths: List<String>,
)

/** Revalidates every per-file destination and same-folder condition away from the UI thread. */
internal class PreparedEnqueueValidator(
    private val destinationValidator: DestinationPathValidator,
) {
    suspend fun validate(requests: List<TransferEnqueueRequest>): PreparedEnqueueCheck =
        withContext(Dispatchers.IO) {
            val queueable = mutableListOf<TransferEnqueueRequest>()
            val sameFolder = mutableListOf<String>()
            val invalid = mutableListOf<String>()
            requests.forEach { request ->
                val valid = try {
                    destinationValidator.isValidDestination(File(request.dstDir))
                } catch (_: Exception) {
                    false
                }
                when {
                    !valid -> invalid += request.src
                    Paths.samePath(File(request.src).parentFile, File(request.dstDir)) -> sameFolder += request.src
                    else -> queueable += request
                }
            }
            PreparedEnqueueCheck(queueable, sameFolder, invalid)
        }
}
