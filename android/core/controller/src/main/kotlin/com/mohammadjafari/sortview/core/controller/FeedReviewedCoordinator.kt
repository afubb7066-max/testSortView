package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortUiState
import com.mohammadjafari.sortview.data.session.ReviewedStore
import com.mohammadjafari.sortview.fs.Paths
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Connects the per-folder reviewed store to the settled Feed page.
 * Existing marks are fingerprint-checked only for the settled page, on IO;
 * ordinary folder scans never query the reviewed store or stat every file.
 * Explicit mark/undo actions stat only the selected file.
 */
class FeedReviewedCoordinator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SortUiState>,
    private val storeForFolder: (folderPath: String, volumeId: String) -> ReviewedStore,
    private val volumeIdForFolder: (File) -> String = Paths::storageVolumeId,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val lock = ReentrantLock()
    private val storeMutex = Mutex()

    private var requestGeneration = 0L
    private var activeStore: ReviewedStore? = null
    private var lastStore: ReviewedStore? = null
    private var openJob: Job? = null

    /** Start loading the reviewed set for a newly selected source folder. */
    fun openFolder(folderPath: String) {
        val path = folderPath
        lock.withLock {
            requestGeneration++
            val generation = requestGeneration
            val previousStore = lastStore
            openJob?.cancel()
            activeStore = null
            state.update {
                it.copy(
                    reviewedStoreReady = false,
                    reviewedCount = 0,
                    reviewedPaths = emptySet(),
                    checkedReviewedPaths = emptySet(),
                )
            }
            if (path.isEmpty()) {
                openJob = previousStore?.let { store ->
                    scope.launch(ioDispatcher) {
                        storeMutex.withLock { store.flush() }
                    }
                }
                return
            }

            openJob = scope.launch(ioDispatcher) {
                try {
                    storeMutex.withLock {
                        previousStore?.flush()
                        if (!isCurrentRequest(generation)) return@withLock
                        val volumeId = volumeIdForFolder(File(path))
                        require(volumeId.isNotBlank()) { "volumeId must not be blank" }
                        val store = storeForFolder(path, volumeId)
                        val paths = store.reviewedPaths()
                        lock.withLock {
                            if (requestGeneration == generation) {
                                activeStore = store
                                lastStore = store
                                state.update {
                                    it.copy(
                                        reviewedStoreReady = true,
                                        reviewedCount = paths.size,
                                        reviewedPaths = paths,
                                        checkedReviewedPaths = emptySet(),
                                    )
                                }
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    lock.withLock {
                        if (requestGeneration == generation) {
                            activeStore = null
                            state.update {
                                it.copy(
                                    reviewedStoreReady = false,
                                    reviewedCount = 0,
                                    reviewedPaths = emptySet(),
                                    checkedReviewedPaths = emptySet(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** Validate one settled page if it has a saved mark; never invoked by scanning. */
    fun checkPage(path: String) {
        if (path.isBlank()) return
        val snapshot = currentSnapshot() ?: return
        if (path !in state.value.reviewedPaths) return
        scope.launch(ioDispatcher) {
            try {
                storeMutex.withLock {
                    if (!isCurrent(snapshot)) return@withLock
                    val file = File(path)
                    val fingerprint = fingerprintOrNull(file)
                    if (fingerprint == null) {
                        snapshot.store.unmark(path)
                        publish(snapshot, snapshot.store.reviewedPaths(), path, isReviewed = false)
                    } else {
                        val reviewed = snapshot.store.isReviewed(path, fingerprint.size, fingerprint.mtime)
                        publish(snapshot, snapshot.store.reviewedPaths(), path, isReviewed = reviewed)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A transient filesystem failure leaves the saved mark intact for a later page visit.
            }
        }
    }

    /** Toggle the visible file and return whether it had been reviewed before the change. */
    suspend fun toggle(path: String): Boolean = withContext(ioDispatcher) {
        require(path.isNotBlank()) { "path must not be blank" }
        storeMutex.withLock {
            val snapshot = currentSnapshot()
                ?: throw IllegalStateException("reviewed store is not ready")
            if (!isCurrent(snapshot)) throw IllegalStateException("reviewed folder changed")
            val fingerprint = fingerprintOrThrow(File(path))
            val wasReviewed = snapshot.store.isReviewed(path, fingerprint.size, fingerprint.mtime)
            if (wasReviewed) {
                snapshot.store.unmark(path)
            } else {
                snapshot.store.mark(path, fingerprint.size, fingerprint.mtime)
            }
            publish(snapshot, snapshot.store.reviewedPaths(), path, isReviewed = !wasReviewed)
            wasReviewed
        }
    }

    /** Set a previous reviewed state, used by the Snackbar Undo action. */
    suspend fun setReviewed(path: String, reviewed: Boolean) = withContext(ioDispatcher) {
        require(path.isNotBlank()) { "path must not be blank" }
        storeMutex.withLock {
            val snapshot = currentSnapshot()
                ?: throw IllegalStateException("reviewed store is not ready")
            if (!isCurrent(snapshot)) throw IllegalStateException("reviewed folder changed")
            if (reviewed) {
                val fingerprint = fingerprintOrThrow(File(path))
                snapshot.store.mark(path, fingerprint.size, fingerprint.mtime)
            } else {
                snapshot.store.unmark(path)
            }
            publish(snapshot, snapshot.store.reviewedPaths(), path, isReviewed = reviewed)
        }
    }

    /** Clear all marks for the active folder and synchronously flush the empty set. */
    suspend fun clear() = withContext(ioDispatcher) {
        storeMutex.withLock {
            val snapshot = currentSnapshot()
                ?: throw IllegalStateException("reviewed store is not ready")
            if (!isCurrent(snapshot)) throw IllegalStateException("reviewed folder changed")
            snapshot.store.clear()
            val paths = snapshot.store.reviewedPaths()
            publish(snapshot, paths, path = null, isReviewed = false)
            check(snapshot.store.flush()) { "could not persist cleared reviewed set" }
        }
    }

    private fun currentSnapshot(): StoreSnapshot? = lock.withLock {
        val store = activeStore ?: return null
        if (!state.value.reviewedStoreReady) return null
        StoreSnapshot(requestGeneration, store)
    }

    private fun isCurrent(snapshot: StoreSnapshot): Boolean = lock.withLock {
        requestGeneration == snapshot.generation && activeStore === snapshot.store &&
            state.value.reviewedStoreReady
    }

    private fun isCurrentRequest(generation: Long): Boolean = lock.withLock {
        requestGeneration == generation
    }

    private fun publish(
        snapshot: StoreSnapshot,
        paths: Set<String>,
        path: String?,
        isReviewed: Boolean,
    ) {
        lock.withLock {
            if (requestGeneration != snapshot.generation || activeStore !== snapshot.store) return
            state.update { current ->
                var checked = current.checkedReviewedPaths intersect paths
                if (path != null) {
                    checked = if (isReviewed) checked + path else checked - path
                }
                current.copy(
                    reviewedCount = paths.size,
                    reviewedPaths = paths,
                    checkedReviewedPaths = checked,
                )
            }
        }
    }

    private fun fingerprintOrThrow(file: File): Fingerprint =
        fingerprintOrNull(file) ?: throw FileNotFoundException(file.absolutePath)

    private fun fingerprintOrNull(file: File): Fingerprint? {
        if (!file.isFile) return null
        val size = file.length()
        val mtime = file.lastModified()
        if (size < 0L || mtime < 0L) return null
        return Fingerprint(size, mtime)
    }

    private data class Fingerprint(val size: Long, val mtime: Long)

    private data class StoreSnapshot(
        val generation: Long,
        val store: ReviewedStore,
    )
}
