package com.mohammadjafari.sortview

import android.app.Application
import android.content.Context
import com.mohammadjafari.sortview.data.AndroidPrefs
import com.mohammadjafari.sortview.data.AppConfigStore
import com.mohammadjafari.sortview.data.CategorySets
import com.mohammadjafari.sortview.data.integrity.IntegrityIgnoreStore
import com.mohammadjafari.sortview.data.integrity.createDiskProbeCache
import com.mohammadjafari.sortview.data.session.FolderSessionStore
import com.mohammadjafari.sortview.data.session.ReviewedStore
import com.mohammadjafari.sortview.data.undo.UndoJournalCoordinator
import com.mohammadjafari.sortview.data.undo.UndoJournalStore
import com.mohammadjafari.sortview.fs.AndroidStorageDestinationValidator
import com.mohammadjafari.sortview.fs.DestinationPathValidator
import com.mohammadjafari.sortview.fs.TransferCoordinator
import com.mohammadjafari.sortview.fs.TransferMessages
import com.mohammadjafari.sortview.integrity.AndroidIntegrityEnvironmentMonitor
import com.mohammadjafari.sortview.media.ThumbnailEngine
import com.mohammadjafari.sortview.media.probe.AutoIntegrityMonitor
import com.mohammadjafari.sortview.media.probe.DefaultAndroidProbeDelegate
import com.mohammadjafari.sortview.media.probe.FileProbe
import com.mohammadjafari.sortview.media.probe.IntegrityScanner
import com.mohammadjafari.sortview.media.probe.ProbeCache
import com.mohammadjafari.sortview.scan.FolderScanner
import com.mohammadjafari.sortview.scan.ScanCache
import java.io.File
import kotlinx.coroutines.CoroutineScope

/**
 * Manual DI wiring root owned by [SortViewApp] (Modularization Phase 3).
 *
 * Replaces global mutable singletons (`TransferHub`) and ad-hoc `Context`-bound
 * instantiations across screens/ViewModels/services. Every pure store and engine
 * receives explicit [File] directories and resolved resources from here.
 */
class AppGraph(private val app: Application) {

    val appConfigStore: AppConfigStore by lazy {
        AppConfigStore(app.filesDir)
    }

    val androidPrefs: AndroidPrefs by lazy {
        AndroidPrefs(app.filesDir)
    }

    val folderSessionStore: FolderSessionStore by lazy {
        FolderSessionStore(app.filesDir)
    }

    /** A separate reviewed-file set for one folder; its lifecycle belongs to the requesting ViewModel. */
    fun createReviewedStore(folderPath: String, volumeId: String, scope: CoroutineScope): ReviewedStore =
        ReviewedStore(app.filesDir, folderPath, volumeId, scope)

    /** Mounted-volume knowledge lives in the Android app and is injected into pure domain code. */
    val destinationValidator: DestinationPathValidator by lazy {
        AndroidStorageDestinationValidator(app)
    }

    val categorySets: CategorySets by lazy {
        CategorySets(app.filesDir, app.contentResolver)
    }

    val thumbnailEngine: ThumbnailEngine by lazy {
        ThumbnailEngine(app.cacheDir)
    }

    /**
     * Scan listings are disposable data but must survive process death and
     * Android's cache cleanup, so keep them in the app's persistent
     * no-backup area. Import entries written by older releases under
     * cacheDir once, when they are still available.
     */
    val scanCache: ScanCache by lazy {
        val cache = ScanCache(File(app.noBackupFilesDir, "scan"))
        val migrationMarker = File(app.noBackupFilesDir, "scan_cache_migrated")
        if (!migrationMarker.exists()) {
            cache.importEntriesFrom(File(app.cacheDir, "scan"))
            try {
                migrationMarker.createNewFile()
            } catch (_: Exception) {
            }
        }
        cache
    }

    val thumbsDir: File
        get() = File(app.cacheDir, "thumbs")

    val undoJournalStore: UndoJournalStore by lazy {
        UndoJournalStore(app.filesDir)
    }

    val undoJournalCoordinator: UndoJournalCoordinator by lazy {
        UndoJournalCoordinator(undoJournalStore)
    }

    val transferCoordinator: TransferCoordinator by lazy {
        TransferCoordinator(
            messages = TransferMessages(
                cancelled = app.getString(R.string.msg_cancelled),
                sourceMissing = app.getString(R.string.msg_source_missing),
                alreadyInDestination = app.getString(R.string.msg_already_in_destination),
                sizeMismatch = app.getString(R.string.msg_copy_size_mismatch),
                invalidDestination = app.getString(R.string.err_invalid_category_destination),
                undoJournalWriteFailed = app.getString(R.string.msg_undo_journal_write_failed),
            ),
            destinationValidator = destinationValidator,
            journalPort = undoJournalCoordinator,
        )
    }

    val integrityIgnoreStore: IntegrityIgnoreStore by lazy {
        IntegrityIgnoreStore(File(app.filesDir, "integrity_ignore.json"))
    }

    val probeCache: ProbeCache by lazy {
        createDiskProbeCache(File(app.cacheDir, "probe_cache.json"))
    }

    private val integrityEnvironmentMonitor by lazy { AndroidIntegrityEnvironmentMonitor(app) }

    fun createIntegrityScanner(
        parallelism: Int = 2,
        respectIgnoreList: Boolean = true,
    ): IntegrityScanner = IntegrityScanner(
        fileProbe = FileProbe(platform = DefaultAndroidProbeDelegate, cache = probeCache),
        ignoreStore = if (respectIgnoreList) integrityIgnoreStore else null,
        cache = probeCache,
        parallelism = parallelism,
    )

    fun observeIntegrityEnvironment(scanner: IntegrityScanner): AutoCloseable {
        val policy = AutoIntegrityMonitor(scanner::setPausedByConstraints)
        return integrityEnvironmentMonitor.observe { environment -> policy.update(environment) }
    }

    /** Keeps concrete folder traversal in the application wiring layer, not UI screens. */
    suspend fun scanIntegrityCandidates(
        folder: File,
        recursive: Boolean,
        onFound: suspend (File) -> Unit,
    ) {
        FolderScanner().scan(folder, recursive, onFound)
    }
}

/** Resolves the process-scoped [AppGraph] from any Android [Context]. */
val Context.appGraph: AppGraph
    get() = (applicationContext as SortViewApp).graph
