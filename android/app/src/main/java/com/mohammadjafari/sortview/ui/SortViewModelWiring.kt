package com.mohammadjafari.sortview.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.appGraph
import com.mohammadjafari.sortview.integrity.AutoQuickScanCoordinator
import com.mohammadjafari.sortview.integrity.FeedQualityProbeCoordinator
import com.mohammadjafari.sortview.fs.TreeUriResolver
import com.mohammadjafari.sortview.fs.DateSubfolderDestinationResolver
import com.mohammadjafari.sortview.transfer.TransferService
import com.mohammadjafari.sortview.core.controller.AppSettings
import com.mohammadjafari.sortview.core.controller.CategoryController
import com.mohammadjafari.sortview.core.controller.CategorySetController
import com.mohammadjafari.sortview.core.controller.FeedController
import com.mohammadjafari.sortview.core.controller.FeedReviewedCoordinator
import com.mohammadjafari.sortview.core.controller.FeedSessionCoordinator
import com.mohammadjafari.sortview.core.controller.FolderScanLifecycle
import com.mohammadjafari.sortview.core.controller.ScanController
import com.mohammadjafari.sortview.core.controller.ThumbnailCacheController
import com.mohammadjafari.sortview.core.controller.TransferEnginePort
import com.mohammadjafari.sortview.core.controller.UndoController
import com.mohammadjafari.sortview.ui.controller.AndroidAvatarImageAdapter
import com.mohammadjafari.sortview.ui.controller.CategorySetsStore
import com.mohammadjafari.sortview.ui.controller.ThumbEnginePort
import kotlinx.coroutines.Job
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update

/** Holds the domain controllers wired to a [SortViewModel] instance. */
internal class SortControllerBundle(
    val scan: ScanController<Bitmap>,
    val thumbnailCache: ThumbnailCacheController,
    val undoCtl: UndoController,
    val settings: AppSettings,
    val feed: FeedController,
    val feedSession: FeedSessionCoordinator,
    val feedReviewed: FeedReviewedCoordinator,
    val autoQuickScan: AutoQuickScanCoordinator,
    val feedQuality: FeedQualityFilterBridge,
    val category: CategoryController,
    val categorySets: CategorySetController,
)

/**
 * Constructs and wires the domain controllers against [app]'s `AppGraph`
 * and Android bridges (`MediaScannerConnection`, `TransferService`).
 */
internal fun createSortControllerBundle(
    app: Application,
    scope: CoroutineScope,
    state: MutableStateFlow<SortUiState>,
    closePreview: () -> Unit,
): SortControllerBundle {
    val graph = app.appGraph
    val dateDestinationResolver = DateSubfolderDestinationResolver()
    lateinit var undoCtl: UndoController

    val thumbs = ThumbEnginePort(graph.thumbnailEngine)
    val autoScanner = graph.createIntegrityScanner(parallelism = 1)
    val environmentSubscription = graph.observeIntegrityEnvironment(autoScanner)
    val qualityScanner = graph.createIntegrityScanner(parallelism = 1, respectIgnoreList = false)
    val qualityEnvironmentSubscription = graph.observeIntegrityEnvironment(qualityScanner)
    scope.coroutineContext[Job]?.invokeOnCompletion {
        environmentSubscription.close()
        qualityEnvironmentSubscription.close()
    }
    var autoQuickScanCoordinator: AutoQuickScanCoordinator? = null
    val scan = ScanController(
        scope = scope,
        state = state,
        scanCache = graph.scanCache,
        thumbs = thumbs,
        undoActive = { undoCtl.isActive },
        folderScanLifecycle = object : FolderScanLifecycle {
            override fun onScanStarted(folderPath: String) =
                checkNotNull(autoQuickScanCoordinator).onScanStarted(folderPath)
            override fun onListingReady(folderPath: String) =
                checkNotNull(autoQuickScanCoordinator).onListingReady(folderPath)
        },
    )
    val thumbnailCache = ThumbnailCacheController(
        scope = scope,
        state = state,
        thumbs = thumbs,
        thumbsDir = graph.thumbsDir,
        scanFolder = scan::scanFolder,
    )

    undoCtl = UndoController(
        scope = scope,
        state = state,
        transfer = TransferEnginePort(graph.transferCoordinator.engine),
        scan = scan,
        scanMediaPaths = { paths ->
            MediaScannerConnection.scanFile(app, paths.toTypedArray(), null, null)
        },
        startTransferService = { TransferService.start(app) },
        hub = graph.transferCoordinator,
        destinationValidator = graph.destinationValidator,
        undoJournalCoordinator = graph.undoJournalCoordinator,
    )

    val settings = AppSettings(
        scope = scope,
        state = state,
        store = graph.appConfigStore,
        deviceLanguage = {
            app.resources.configuration.locales.get(0).language
        },
        scan = scan,
        destinationValidator = graph.destinationValidator,
    )

    val androidPrefs = graph.androidPrefs

    val feed = FeedController(
        scope = scope,
        state = state,
        loadPrefs = { androidPrefs.load() },
        savePrefs = { androidPrefs.save(it) },
        config = settings,
        undo = undoCtl,
        destinationValidator = graph.destinationValidator,
        destinationResolver = dateDestinationResolver,
    )
    autoQuickScanCoordinator = AutoQuickScanCoordinator(scope, state, feed.feedPrefs, autoScanner)
    val autoQuickScan = checkNotNull(autoQuickScanCoordinator)
    val feedQualityProbe = FeedQualityProbeCoordinator(scope, qualityScanner, graph.probeCache)
    val feedSession = FeedSessionCoordinator(
        scope = scope,
        store = graph.folderSessionStore,
    )
    val feedQuality = FeedQualityFilterBridge(feedSession, feedQualityProbe)
    val feedReviewed = FeedReviewedCoordinator(
        scope = scope,
        state = state,
        storeForFolder = { folder, volumeId ->
            graph.createReviewedStore(folder, volumeId, scope)
        },
    )

    val categorySets = CategorySetController(
        scope = scope,
        state = state,
        sets = CategorySetsStore(graph.categorySets),
        config = settings,
        destinationValidator = graph.destinationValidator,
    )

    val category = CategoryController(
        scope = scope,
        state = state,
        avatarsDir = File(app.filesDir, "category_avatars"),
        avatarImages = AndroidAvatarImageAdapter(app.contentResolver),
        defaultCategoryName = { app.getString(R.string.untitled) },
        config = settings,
        undo = undoCtl,
        closePreview = closePreview,
        forgetCategory = { path -> feed.forgetCategoryIfPresent(path) },
        onAvatarSaved = { categoryPath, avatarFile -> feed.recordCategoryAvatar(categoryPath, avatarFile) },
        destinationValidator = graph.destinationValidator,
        onCategoryPathEdited = feed::moveCategoryDateSubfolderFormat,
        resolveDestinationPath = { sourcePath, categoryPath ->
            dateDestinationResolver.resolveDestinationPath(
                sourcePath, categoryPath, feed.effectiveDateSubfolderFormat(categoryPath),
            )
        },
    )

    return SortControllerBundle(
        scan = scan,
        thumbnailCache = thumbnailCache,
        undoCtl = undoCtl,
        settings = settings,
        feed = feed,
        feedSession = feedSession,
        feedReviewed = feedReviewed,
        autoQuickScan = autoQuickScan,
        feedQuality = feedQuality,
        category = category,
        categorySets = categorySets,
    )
}

/**
 * Runs [SortViewModel] cold-start initialization: attaches transfer collectors,
 * reconciles moves completed while UI was closed, restores persisted config,
 * and opens the saved folder via disk scan cache when present.
 */
internal fun SortControllerBundle.bootstrap(
    state: MutableStateFlow<SortUiState>,
    scope: CoroutineScope,
) {
    scope.launch {
        // Publish the saved config before crash-journal recovery, which may
        // take several seconds. The root UI remains on its startup placeholder
        // until recovery and initial folder setup are finished below.
        val folder = settings.applyInitialRestore()
        settings.saveConfig()

        // Journal recovery must still finish before opening the scan cache:
        // restored transfer paths cannot race the initial listing.
        val recoveryIncomplete = undoCtl.recoverJournalAtStartup()
        undoCtl.attach()
        undoCtl.reconcileOrphanedTransfers()
        if (folder.isNotEmpty()) {
            feedSession.openFolder(folder)
            feedReviewed.openFolder(folder)
            scan.openFolderWithCache(folder)
        } else {
            state.update { it.copy(status = statusOf(R.string.msg_please_select_folder)) }
        }
        if (recoveryIncomplete) {
            state.update { it.copy(status = statusOf(com.mohammadjafari.sortview.core.model.MsgKey.MSG_UNDO_RECOVERY_INCOMPLETE)) }
        }
        state.update { it.copy(startupReady = true) }
    }
}

/**
 * Resolves a SAF document-tree [uri] to a local filesystem directory and
 * persists the read/write grant when available; reports non-local URIs in [state].
 */
internal fun resolveLocalTreeUri(
    app: Application,
    uri: Uri,
    state: MutableStateFlow<SortUiState>,
): File? {
    val resolved = TreeUriResolver.resolve(app, uri)
    if (resolved == null || !resolved.isDirectory) {
        state.update { it.copy(status = statusOf(R.string.err_uri_not_local)) }
        return null
    }
    try {
        app.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
    } catch (_: Exception) {
    }
    return resolved
}
