package com.mohammadjafari.sortview.data.session

import com.mohammadjafari.sortview.data.store.AtomicJsonStore
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.serialization.Serializable

/** Per-folder feed state. The reviewed-file set deliberately lives elsewhere. */
@Serializable
data class FolderSession(
    val folderPath: String,
    val volumeId: String,
    val lastOpened: Long = 0L,
    val lastViewedPath: String? = null,
    val lastViewedIndex: Int = 0,
    val randomSeed: Long = 0L,
    val sortMode: String = DEFAULT_SORT_MODE,
    val activeFilter: String = "",
) {
    companion object {
        const val DEFAULT_SORT_MODE = "name"
    }
}

/**
 * Atomic, bounded session persistence for folders.
 *
 * Each canonical `(volumeId, folderPath)` pair has its own JSON file under
 * `filesDir/sessions/`. Opening a folder updates its LRU timestamp; saving
 * view state does not, so a delayed pager flush cannot make an old folder
 * look newly opened. All filesystem work is synchronous and callers must
 * use this store from an IO dispatcher.
 */
class FolderSessionStore(
    filesDir: File,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val sessionsDir = File(filesDir, SESSIONS_DIRECTORY)
    private val lock = ReentrantLock()
    private val maxFolders = MAX_FOLDERS

    /** Read a saved session without changing its LRU timestamp; absent sessions return null. */
    fun load(folderPath: String, volumeId: String): FolderSession? = lock.withLock {
        readSession(identity(folderPath, volumeId))
    }

    /**
     * Load or create a session and mark this folder as the most recently
     * opened. A monotonic timestamp breaks same-millisecond ties and guards
     * against a wall clock moving backwards.
     */
    fun open(folderPath: String, volumeId: String): FolderSession = lock.withLock {
        val identity = identity(folderPath, volumeId)
        val current = readSession(identity) ?: emptySession(identity)
        val latestOpened = listSessionsLocked().maxOfOrNull { it.lastOpened } ?: Long.MIN_VALUE
        val opened = current.copy(
            lastOpened = nextOpenedAt(nowMillis(), latestOpened),
        )
        writeSession(identity, opened)
        trimToCapacity()
        opened
    }

    /** Persist a complete session snapshot without modifying [FolderSession.lastOpened]. */
    fun save(session: FolderSession): FolderSession = lock.withLock {
        val identity = identity(session.folderPath, session.volumeId)
        val normalized = normalize(session, identity)
        writeSession(identity, normalized)
        trimToCapacity()
        normalized
    }

    /** Apply a state transition atomically with respect to other operations on this store. */
    fun update(
        folderPath: String,
        volumeId: String,
        transform: (FolderSession) -> FolderSession,
    ): FolderSession = lock.withLock {
        val identity = identity(folderPath, volumeId)
        val current = readSession(identity) ?: emptySession(identity)
        val updated = normalize(transform(current), identity)
        writeSession(identity, updated)
        trimToCapacity()
        updated
    }

    /** Return valid sessions ordered from least to most recently opened. */
    fun listSessions(): List<FolderSession> = lock.withLock { listSessionsLocked() }

    private fun readSession(identity: FolderIdentity): FolderSession? {
        val file = fileFor(identity)
        if (!file.isFile) return null
        val loaded = jsonStore(file, emptySession(identity)).load()
        if (matches(loaded, identity)) {
            return runCatching { normalize(loaded, identity) }
                .getOrElse {
                    quarantine(file)
                    emptySession(identity)
                }
        }

        // A valid JSON document under the wrong identity is not safe to reuse.
        quarantine(file)
        return emptySession(identity)
    }

    private fun listSessionsLocked(): List<FolderSession> = sessionFiles().mapNotNull { file ->
        val loaded = jsonStore(file, FolderSession(folderPath = "", volumeId = "")).load()
        if (loaded.folderPath.isBlank() || loaded.volumeId.isBlank()) {
            if (file.exists()) quarantine(file)
            return@mapNotNull null
        }
        val identity = runCatching { identity(loaded.folderPath, loaded.volumeId) }.getOrNull()
        if (identity == null || !matches(loaded, identity) || file.name != identity.fileName) {
            if (file.exists()) quarantine(file)
            return@mapNotNull null
        }
        runCatching { normalize(loaded, identity) }.getOrElse {
            if (file.exists()) quarantine(file)
            null
        }
    }.sortedWith(
        compareBy<FolderSession> { it.lastOpened }
            .thenBy { it.volumeId }
            .thenBy { it.folderPath },
    )

    private fun writeSession(identity: FolderIdentity, session: FolderSession) {
        jsonStore(fileFor(identity), emptySession(identity)).updateAndFlush { session }
    }

    private fun jsonStore(file: File, default: FolderSession) = AtomicJsonStore(
        file = file,
        serializer = FolderSession.serializer(),
        defaultFactory = { default },
        currentSchemaVersion = SESSION_SCHEMA_VERSION,
    )

    private fun trimToCapacity() {
        val sessions = listSessionsLocked()
        if (sessions.size <= maxFolders) return

        val keepFileNames = sessions
            .sortedWith(
                compareByDescending<FolderSession> { it.lastOpened }
                    .thenBy { folderKey(it.volumeId, it.folderPath) },
            )
            .take(maxFolders)
            .mapTo(HashSet()) { identity(it.folderPath, it.volumeId).fileName }

        for (file in sessionFiles()) {
            if (file.name !in keepFileNames && !file.delete() && file.exists()) {
                throw IOException("Could not evict old folder session: ${file.absolutePath}")
            }
        }
    }

    private fun sessionFiles(): List<File> =
        sessionsDir.listFiles()
            ?.filter { it.isFile && SESSION_FILE_PATTERN.matches(it.name) }
            ?.sortedBy { it.name }
            .orEmpty()

    private fun quarantine(file: File) {
        if (!file.exists()) return
        val corruptName = file.name + AtomicJsonStore.CORRUPT_SUFFIX
        var destination = File(file.parentFile, corruptName)
        var suffix = 0
        while (destination.exists()) {
            suffix++
            destination = File(
                file.parentFile,
                "$corruptName.${nowMillis()}.$suffix",
            )
        }
        if (!file.renameTo(destination) && file.exists()) {
            throw IOException("Could not quarantine invalid folder session: ${file.absolutePath}")
        }
    }

    private fun emptySession(identity: FolderIdentity) = FolderSession(
        folderPath = identity.folderPath,
        volumeId = identity.volumeId,
    )

    private fun normalize(session: FolderSession, identity: FolderIdentity): FolderSession {
        require(session.lastOpened >= 0L) { "lastOpened must be non-negative" }
        require(session.lastViewedIndex >= 0) { "lastViewedIndex must be non-negative" }
        return session.copy(
            folderPath = identity.folderPath,
            volumeId = identity.volumeId,
        )
    }

    private fun matches(session: FolderSession, identity: FolderIdentity): Boolean =
        session.folderPath == identity.folderPath && session.volumeId == identity.volumeId

    private fun fileFor(identity: FolderIdentity): File = File(sessionsDir, identity.fileName)

    private fun identity(folderPath: String, volumeId: String): FolderIdentity {
        val stableVolumeId = volumeId.trim()
        require(stableVolumeId.isNotEmpty()) { "volumeId must not be blank" }
        val canonicalPath = canonicalPath(folderPath)
        val key = sha256("$stableVolumeId|$canonicalPath")
        return FolderIdentity(canonicalPath, stableVolumeId, key, "$key.json")
    }

    private fun nextOpenedAt(now: Long, latestOpened: Long): Long {
        require(now >= 0L) { "clock must return a non-negative timestamp" }
        if (latestOpened == Long.MAX_VALUE) return Long.MAX_VALUE
        return maxOf(now, if (latestOpened == Long.MIN_VALUE) 0L else latestOpened + 1L)
    }

    private data class FolderIdentity(
        val folderPath: String,
        val volumeId: String,
        val key: String,
        val fileName: String,
    )

    companion object {
        const val MAX_FOLDERS = 30
        const val SESSIONS_DIRECTORY = "sessions"
        private const val SESSION_SCHEMA_VERSION = 1
        private val SESSION_FILE_PATTERN = Regex("^[0-9a-f]{64}\\.json$")

        /** Stable SHA-256 key used by per-folder stores; path is canonicalized first. */
        fun folderKey(volumeId: String, folderPath: String): String {
            val stableVolumeId = volumeId.trim()
            require(stableVolumeId.isNotEmpty()) { "volumeId must not be blank" }
            return sha256("$stableVolumeId|${canonicalPath(folderPath)}")
        }

        private fun canonicalPath(path: String): String {
            require(path.isNotBlank()) { "folderPath must not be blank" }
            val file = File(path)
            return runCatching { file.canonicalPath }
                .getOrElse { file.absoluteFile.toPath().normalize().toString() }
        }

        private fun sha256(value: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(StandardCharsets.UTF_8))
            return digest.joinToString("") { byte ->
                val unsigned = byte.toInt() and 0xff
                HEX[unsigned ushr 4].toString() + HEX[unsigned and 0x0f]
            }
        }

        private val HEX = "0123456789abcdef".toCharArray()
    }
}
