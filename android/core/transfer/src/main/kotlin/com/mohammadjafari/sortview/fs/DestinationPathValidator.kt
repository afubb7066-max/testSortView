package com.mohammadjafari.sortview.fs

import java.io.File

/**
 * App-supplied storage policy for category destinations.
 *
 * The core transfer/controller modules know only this port; Android's mounted
 * volume discovery and writeability checks stay in the app layer. A valid
 * destination must be a writable folder strictly below a mounted volume root.
 */
interface DestinationPathValidator {
    fun isValidDestination(destination: File): Boolean

    /** Deepest mounted volume root containing [path], or null when unmatched. */
    fun volumeRootFor(path: File): File? = null

    /** Optional migration hook for a narrowly-recognized legacy bad path. */
    fun repairMalformedDestination(path: File, categoryName: String): File? = null
}

/** Permissive JVM default: require an absolute path; production injects the Android volume policy. */
object AbsoluteDestinationPathValidator : DestinationPathValidator {
    override fun isValidDestination(destination: File): Boolean = destination.isAbsolute
}

internal fun DestinationPathValidator.requireValidDestination(destination: File, message: String) {
    if (!isValidDestination(destination)) throw InvalidDestinationException(message)
}

internal fun File.ensureWritableDestinationDirectory(message: String) {
    val writable = runCatching {
        (isDirectory || mkdirs()) && isDirectory && canWrite()
    }.getOrDefault(false)
    if (!writable) throw InvalidDestinationException(message)
}
