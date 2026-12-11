package com.mohammadjafari.sortview.core.controller

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.data.session.FolderSession
import com.mohammadjafari.sortview.data.session.FolderSessionStore
import com.mohammadjafari.sortview.fs.Paths
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Connects the per-folder store to the feed's current pager position.
 * Folder opens and debounced writes run on IO; [flush] is synchronous so a
 * lifecycle owner can make pending state durable before returning from ON_STOP.
 */
class FeedSessionCoordinator(
    private val scope: CoroutineScope,
    private val store: FolderSessionStore,
    private val volumeIdForFolder: (File) -> String = Paths::storageVolumeId,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val debounceMillis: Long = POSITION_DEBOUNCE_MS,
) {

    private val lock = Any()
    private val storeMutex = Mutex()
    private val _session = MutableStateFlow<FolderSession?>(null)
    val session: StateFlow<FolderSession?> = _session

    private var activeSession: FolderSession? = null
    private var openJob: Job? = null
    private var requestGeneration = 0L
    private var writeVersion = 0L
    private val pendingWrites = LinkedHashMap<SessionKey, PendingWrite>()
    private val sortWriteJobs = LinkedHashMap<SessionKey, Job>()
    private val filterWriteJobs = LinkedHashMap<SessionKey, Job>()
    private val saveJobs = LinkedHashMap<SessionKey, Job>()
    private val scheduledVersions = HashMap<SessionKey, Long>()

    init {
        require(debounceMillis > 0L) { "debounceMillis must be positive" }
    }

    /** Open a folder using the stable volume key derived from its filesystem path. */
    fun openFolder(folderPath: String) = requestOpen(folderPath, suppliedVolumeId = null)

    /** Explicit volume ID overload, useful for callers that already resolved the mount. */
    fun openFolder(folderPath: String, volumeId: String) =
        requestOpen(folderPath, suppliedVolumeId = volumeId)

    /** Update the active folder's sort mode and seed, publishing immediately and persisting on IO. */
    fun updateSort(session: FolderSession, sortMode: String, randomSeed: Long) {
        require(sortMode.isNotBlank()) { "sortMode must not be blank" }
        val key = session.key()
        synchronized(lock) {
            val current = activeSession?.takeIf { it.key() == key } ?: return
            if (current.sortMode == sortMode && current.randomSeed == randomSeed) return
            val updated = current.copy(sortMode = sortMode, randomSeed = randomSeed)
            activeSession = updated
            _session.value = updated

            sortWriteJobs[key]?.cancel()
            lateinit var scheduled: Job
            scheduled = scope.launch(ioDispatcher, start = CoroutineStart.LAZY) {
                var saved: FolderSession? = null
                try {
                    storeMutex.withLock {
                        synchronized(lock) {
                            if (sortWriteJobs[key] !== scheduled) return@withLock
                        }
                        saved = store.update(updated.folderPath, updated.volumeId) {
                            it.copy(sortMode = updated.sortMode, randomSeed = updated.randomSeed)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Session persistence is best effort; the active UI keeps its in-memory choice.
                } finally {
                    synchronized(lock) {
                        if (sortWriteJobs[key] === scheduled) {
                            sortWriteJobs.remove(key)
                            val current = activeSession
                            val persisted = saved
                            if (current?.key() == key && persisted != null) {
                                val reconciled = current.copy(
                                    sortMode = persisted.sortMode,
                                    randomSeed = persisted.randomSeed,
                                )
                                activeSession = reconciled
                                _session.value = reconciled
                            }
                        }
                    }
                }
            }
            sortWriteJobs[key] = scheduled
            scheduled.start()
        }
    }

    /** Update the active filter snapshot immediately and persist it on IO in the folder session. */
    fun updateFilter(session: FolderSession, activeFilter: String) {
        val key = session.key()
        synchronized(lock) {
            val current = activeSession?.takeIf { it.key() == key } ?: return
            if (current.activeFilter == activeFilter) return
            val updated = current.copy(activeFilter = activeFilter)
            activeSession = updated
            _session.value = updated

            filterWriteJobs[key]?.cancel()
            lateinit var scheduled: Job
            scheduled = scope.launch(ioDispatcher, start = CoroutineStart.LAZY) {
                var saved: FolderSession? = null
                try {
                    storeMutex.withLock {
                        synchronized(lock) {
                            if (filterWriteJobs[key] !== scheduled) return@withLock
                        }
                        saved = store.update(updated.folderPath, updated.volumeId) {
                            it.copy(activeFilter = updated.activeFilter)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // The feed keeps the selection in memory; a later update or lifecycle flush retries.
                } finally {
                    synchronized(lock) {
                        if (filterWriteJobs[key] === scheduled) {
                            filterWriteJobs.remove(key)
                            val latest = activeSession
                            val persisted = saved
                            if (latest?.key() == key && persisted != null) {
                                val reconciled = latest.copy(activeFilter = persisted.activeFilter)
                                activeSession = reconciled
                                _session.value = reconciled
                            }
                        }
                    }
                }
            }
            filterWriteJobs[key] = scheduled
            scheduled.start()
        }
    }

    private fun requestOpen(folderPath: String, suppliedVolumeId: String?) {
        val path = folderPath.trim()
        synchronized(lock) {
            requestGeneration++
            val generation = requestGeneration
            openJob?.cancel()
            activeSession = null
            _session.value = null
            if (path.isEmpty()) {
                openJob = null
                return
            }
            openJob = scope.launch(ioDispatcher) {
                try {
                    currentCoroutineContext().ensureActive()
                    val volumeId = (suppliedVolumeId ?: volumeIdForFolder(File(path))).trim()
                    if (volumeId.isEmpty()) return@launch
                    val key = SessionKey(canonicalFolderPath(path), volumeId)
                    val opened = storeMutex.withLock {
                        if (!isCurrentRequest(generation)) return@withLock null
                        // A previous visit may still have a debounced position. Save it
                        // before open() advances this session's LRU timestamp.
                        val pending = synchronized(lock) { pendingWrites[key] }
                        if (pending != null) {
                            val saved = persistPosition(pending.session)
                            finishWrite(key, pending.version, saved)
                        }
                        store.open(path, volumeId)
                    } ?: return@launch
                    synchronized(lock) {
                        if (generation == requestGeneration) {
                            activeSession = opened
                            _session.value = opened
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // A session-store failure must not prevent the feed itself from opening.
                }
            }
        }
    }

    /** Queue a pager position; repeated changes replace the pending snapshot. */
    fun recordPosition(session: FolderSession, viewedPath: String, index: Int) {
        if (viewedPath.isBlank() || index < 0) return
        val key = session.key()
        synchronized(lock) {
            val current = activeSession ?: return
            if (current.key() != key) return
            val base = pendingWrites[key]?.session ?: current
            if (base.lastViewedPath == viewedPath && base.lastViewedIndex == index) return
            val pending = PendingWrite(
                version = ++writeVersion,
                session = base.copy(lastViewedPath = viewedPath, lastViewedIndex = index),
            )
            pendingWrites[key] = pending
            saveJobs[key]?.cancel()
            scheduledVersions[key] = pending.version
            saveJobs[key] = scope.launch(ioDispatcher) {
                delay(debounceMillis)
                persistPending(key, pending.version)
                synchronized(lock) {
                    if (scheduledVersions[key] == pending.version) {
                        scheduledVersions.remove(key)
                        saveJobs.remove(key)
                    }
                }
            }
        }
    }

    /**
     * Persist all queued positions before returning. Returns false if any
     * write fails; failed snapshots stay queued for a later retry.
     */
    fun flush(): Boolean {
        val keys = synchronized(lock) {
            saveJobs.values.forEach { it.cancel() }
            saveJobs.clear()
            scheduledVersions.clear()
            pendingWrites.keys.toList()
        }

        return try {
            runBlocking(ioDispatcher) {
                // Wait for the latest sort/filter snapshots before flushing pager positions.
                while (true) {
                    val jobs = synchronized(lock) {
                        (sortWriteJobs.values + filterWriteJobs.values).toList()
                    }
                    if (jobs.isEmpty()) break
                    jobs.forEach { it.join() }
                }
                if (keys.isEmpty()) return@runBlocking true
                storeMutex.withLock {
                    var allSaved = true
                    for (key in keys) {
                        val pending = synchronized(lock) { pendingWrites[key] } ?: continue
                        try {
                            val saved = persistPosition(pending.session)
                            finishWrite(key, pending.version, saved)
                        } catch (_: Exception) {
                            allSaved = false
                        }
                    }
                    allSaved
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun persistPending(key: SessionKey, version: Long) {
        try {
            val saved = storeMutex.withLock {
                val pending = synchronized(lock) {
                    pendingWrites[key]?.takeIf { it.version == version }
                } ?: return@withLock null
                persistPosition(pending.session)
            } ?: return
            finishWrite(key, version, saved)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the dirty snapshot for ON_STOP or a subsequent page update to retry.
        }
    }

    private fun persistPosition(session: FolderSession): FolderSession =
        store.update(session.folderPath, session.volumeId) {
            it.copy(lastViewedPath = session.lastViewedPath, lastViewedIndex = session.lastViewedIndex)
        }

    private fun finishWrite(key: SessionKey, version: Long, saved: FolderSession) {
        synchronized(lock) {
            if (pendingWrites[key]?.version != version) return
            pendingWrites.remove(key)
            val current = activeSession
            if (current?.key() == key) {
                val merged = saved.copy(
                    sortMode = current.sortMode,
                    randomSeed = current.randomSeed,
                    activeFilter = current.activeFilter,
                )
                activeSession = merged
                _session.value = merged
            }
        }
    }

    private fun isCurrentRequest(generation: Long): Boolean =
        synchronized(lock) { generation == requestGeneration }

    private fun FolderSession.key() = SessionKey(folderPath, volumeId)

    private fun canonicalFolderPath(path: String): String {
        val folder = File(path)
        return runCatching { folder.canonicalPath }
            .getOrElse { folder.absoluteFile.toPath().normalize().toString() }
    }

    private data class SessionKey(val folderPath: String, val volumeId: String)

    private data class PendingWrite(val version: Long, val session: FolderSession)

    companion object {
        const val POSITION_DEBOUNCE_MS = 500L

        /**
         * Restore the saved path when it still belongs to the current feed.
         * A missing saved path means the listing changed (for example, files
         * were moved out of the source folder), so its old numeric index is
         * no longer meaningful and must not jump the user deep into the new
         * list. The index remains a fallback only for legacy sessions that
         * have never stored a path.
         */
        fun restoreIndex(session: FolderSession, files: List<SortFile>): Int {
            if (files.isEmpty()) return 0
            val savedPath = session.lastViewedPath?.takeIf(String::isNotBlank)
            if (savedPath != null) {
                return files.indexOfFirst { it.path == savedPath }
                    .takeIf { it >= 0 }
                    ?: 0
            }
            return session.lastViewedIndex.coerceIn(0, files.lastIndex)
        }
    }
}
