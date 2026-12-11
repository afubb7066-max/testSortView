package com.mohammadjafari.sortview.fs

import java.io.File
import java.util.LinkedHashMap

/** Short-lived destination checks avoid repeating expensive FUSE/mount probes for each small file. */
internal class TransferDestinationValidationCache(
    private val destinationValidator: DestinationPathValidator,
    private val invalidDestinationMessage: String,
) {
    private val lock = Any()
    private val checkedAtNanos = LinkedHashMap<String, Long>(16, 0.75f, true)

    fun ensureReady(destination: File, journal: TransferJournalCheckpoint?) {
        val key = cacheKey(destination)
        synchronized(lock) {
            val checkedAt = checkedAtNanos[key]
            if (checkedAt != null && System.nanoTime() - checkedAt in 0L until CACHE_TTL_NANOS) return
            checkedAtNanos.remove(key)
            try {
                destinationValidator.requireValidDestination(destination, invalidDestinationMessage)
                TransferDestinationDirectoryCreator.ensureWritable(
                    destination = destination,
                    message = invalidDestinationMessage,
                    journal = journal,
                )
                checkedAtNanos[key] = System.nanoTime()
                while (checkedAtNanos.size > MAX_CACHED_DESTINATIONS) {
                    val oldest = checkedAtNanos.entries.iterator()
                    if (!oldest.hasNext()) break
                    oldest.next()
                    oldest.remove()
                }
            } catch (error: Exception) {
                checkedAtNanos.remove(key)
                throw error
            }
        }
    }

    fun invalidate(destination: File) {
        synchronized(lock) { checkedAtNanos.remove(cacheKey(destination)) }
    }

    private fun cacheKey(destination: File): String =
        destination.toPath().toAbsolutePath().normalize().toString()

    private companion object {
        const val CACHE_TTL_NANOS = 15_000_000_000L
        const val MAX_CACHED_DESTINATIONS = 64
    }
}

/** Concurrent workers reserve unique destination names before they attempt a filesystem move. */
internal class TransferDestinationReservations {
    private val lock = Any()
    private val reservedPaths = HashSet<String>()

    fun reserve(source: File, destinationDirectory: File): File {
        val wanted = File(destinationDirectory, source.name)
        return synchronized(lock) {
            val destination = Paths.uniqueDestination(wanted, reservedPaths)
            reservedPaths.add(destination.absolutePath)
            destination
        }
    }

    fun release(destination: File) {
        synchronized(lock) { reservedPaths.remove(destination.absolutePath) }
    }
}
