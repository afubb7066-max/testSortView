package com.mohammadjafari.sortview.ui

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.anchorStorageRoot
import com.mohammadjafari.sortview.core.model.canPickCurrentFolder
import com.mohammadjafari.sortview.core.model.matchVolumeRoot
import com.mohammadjafari.sortview.core.model.resolveParentOrExit
import com.mohammadjafari.sortview.core.model.sanitizeRecentDirs
import com.mohammadjafari.sortview.core.model.shouldWarnOnRootPick
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.PickerCrumb
import com.mohammadjafari.sortview.fs.PickerDirListing
import com.mohammadjafari.sortview.fs.PickerListing
import com.mohammadjafari.sortview.fs.PickerSort
import com.mohammadjafari.sortview.fs.StorageVolumeInfo
import com.mohammadjafari.sortview.fs.StorageVolumes
import com.mohammadjafari.sortview.fs.VolumeKind
import com.mohammadjafari.sortview.ui.picker.BrowsePage
import com.mohammadjafari.sortview.ui.picker.NewFolderDialog
import com.mohammadjafari.sortview.ui.picker.PickerBottomBar
import com.mohammadjafari.sortview.ui.picker.PickerTopBar
import com.mohammadjafari.sortview.ui.picker.RootPickWarningDialog
import com.mohammadjafari.sortview.ui.picker.StorageVolumeWatcherEffect
import com.mohammadjafari.sortview.ui.picker.StoragesPage
import com.mohammadjafari.sortview.ui.picker.pickerVolumeLabel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full-screen Material 3 storage picker coordinator (decomposed in Phase 4B).
 *
 * UI pages, chrome, icons, dialogs, and the storage volume watcher live under
 * `ui/picker/`; pure path, volume-matching, usage-math, and naming helpers live
 * in `:core:model` (`PickerLogic.kt`).
 */
@Composable
internal fun StoragePickerScreen(
    vm: SortViewModel,
    onDismiss: () -> Unit,
    onPicked: (File) -> Unit,
    onOpenSystemPicker: () -> Unit,
    /** True for SOURCE picks — the root-pick warning reads includeSubfolders. */
    rootPickWarns: Boolean,
    /** Destination picks must stay below the mounted volume root. */
    allowVolumeRootPick: Boolean,
) {
    val context = LocalContext.current
    val st by vm.state.collectAsState()
    val support = remember(context) {
        PickerSupport(context.applicationContext as Application)
    }
    // Frozen once per picker open so mid-session state flips cannot alter warnings.
    val warnsOnRootPick = remember { rootPickWarns }

    var mode by remember { mutableStateOf(PickerMode.STORAGES) }
    var volumes by remember { mutableStateOf<List<StorageVolumeInfo>>(emptyList()) }
    var volumeTick by remember { mutableIntStateOf(0) }
    var browseRoot by remember { mutableStateOf<File?>(null) }
    var current by remember { mutableStateOf<File?>(null) }
    var listing by remember { mutableStateOf<PickerDirListing?>(null) }
    var listingTick by remember { mutableIntStateOf(0) }
    var crumbs by remember { mutableStateOf<List<PickerCrumb>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(PickerSort.NAME) }
    var showHidden by remember { mutableStateOf(false) }
    var quickShortcuts by remember { mutableStateOf<List<File>>(emptyList()) }
    var recentDirs by remember { mutableStateOf<List<File>>(emptyList()) }
    var menuOpen by remember { mutableStateOf(false) }
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderError by remember { mutableIntStateOf(0) }
    var pendingRootPick by remember { mutableStateOf<File?>(null) }

    StorageVolumeWatcherEffect(onVolumeChange = { volumeTick++ })

    LaunchedEffect(volumeTick) {
        volumes = withContext(Dispatchers.IO) { StorageVolumes.listVolumes(context) }
    }

    LaunchedEffect(volumes) {
        quickShortcuts = withContext(Dispatchers.IO) {
            volumes.firstOrNull { it.kind == VolumeKind.INTERNAL }
                ?.let { StorageVolumes.commonShortcuts(it.root) }
                ?: emptyList()
        }
    }

    LaunchedEffect(volumes) {
        recentDirs = withContext(Dispatchers.IO) {
            sanitizeRecentDirs(
                rawPaths = support.recentPickerPaths(),
                maxCount = 5,
                isAllowed = { dir -> matchVolumeRoot(volumes, dir) { it.root } != null },
            )
        }
    }

    LaunchedEffect(current, showHidden, sort, listingTick) {
        val dir = current ?: return@LaunchedEffect
        listing = null
        crumbs = emptyList()
        val root = browseRoot ?: dir
        val result = withContext(Dispatchers.IO) {
            val l = PickerListing.list(dir, showHidden, sort)
            val c = PickerListing.breadcrumb(root, dir, root.name)
            l to c
        }
        if (current == dir) {
            listing = result.first
            crumbs = result.second
        }
    }

    fun openBrowse(f: File) {
        val vol = matchVolumeRoot(volumes, f) { it.root }
        browseRoot = vol?.root ?: anchorStorageRoot(f)
        current = f
        mode = PickerMode.BROWSE
        query = ""
        searchOpen = false
    }

    fun performPick(f: File) {
        support.rememberPickerPath(f.absolutePath)
        onPicked(f)
    }

    fun requestPick(f: File) {
        if (shouldWarnOnRootPick(warnsOnRootPick, f, browseRoot, st.includeSubfolders)) {
            pendingRootPick = f
        } else {
            performPick(f)
        }
    }

    fun goUp() {
        val next = resolveParentOrExit(current, browseRoot)
        if (next != null) {
            current = next
        } else {
            mode = PickerMode.STORAGES
            current = null
            browseRoot = null
            listing = null
            crumbs = emptyList()
            query = ""
            searchOpen = false
        }
    }

    fun goBack() {
        when {
            searchOpen -> {
                searchOpen = false
                query = ""
            }
            mode == PickerMode.BROWSE -> goUp()
            else -> onDismiss()
        }
    }

    val shown = remember(listing, query) {
        val l = listing
        when {
            l == null || query.isBlank() -> l
            else -> PickerDirListing(
                folders = l.folders.filter { PickerListing.nameMatches(it.file.name, query) },
                files = l.files.filter { PickerListing.nameMatches(it.file.name, query) },
                locked = l.locked,
                unreadable = l.unreadable,
            )
        }
    }

    val topBarTitle = if (mode == PickerMode.STORAGES) {
        stringResource(R.string.picker_storages_title)
    } else {
        val cur = current
        val vol = cur?.let { matchVolumeRoot(volumes, it) { v -> v.root } }
        when {
            cur == null -> stringResource(R.string.browser_title)
            vol != null && Paths.samePath(cur, vol.root) -> pickerVolumeLabel(vol.kind)
            else -> cur.name
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            BackHandler { goBack() }

            Scaffold(
                topBar = {
                    PickerTopBar(
                        title = topBarTitle,
                        isBrowseMode = mode == PickerMode.BROWSE,
                        sort = sort,
                        showHidden = showHidden,
                        menuOpen = menuOpen,
                        onBack = { goBack() },
                        onToggleSearch = {
                            if (searchOpen) {
                                searchOpen = false
                                query = ""
                            } else {
                                searchOpen = true
                            }
                        },
                        onOpenNewFolder = {
                            showNewFolder = true
                            newFolderError = 0
                        },
                        onMenuOpenChange = { menuOpen = it },
                        onSelectSort = { sort = it },
                        onToggleShowHidden = { showHidden = !showHidden },
                        onRefreshListing = { listingTick++ },
                        onRefreshVolumes = { volumeTick++ },
                    )
                },
                bottomBar = {
                    if (mode == PickerMode.BROWSE) {
                        val canUseCurrent = canPickCurrentFolder(
                            current = current,
                            browseRoot = browseRoot,
                            allowRootPick = allowVolumeRootPick,
                        )
                        PickerBottomBar(
                            listing = shown,
                            canUseCurrentFolder = canUseCurrent,
                            showDestinationRootHint = !allowVolumeRootPick && current != null && !canUseCurrent,
                            onUse = { current?.let { requestPick(it) } },
                        )
                    }
                },
            ) { padding ->
                when (mode) {
                    PickerMode.STORAGES -> StoragesPage(
                        padding = padding,
                        volumes = volumes,
                        quickShortcuts = quickShortcuts,
                        recentDirs = recentDirs,
                        onOpenVolume = { openBrowse(it.root) },
                        onOpenShortcut = { openBrowse(it) },
                        onOpenRecent = { openBrowse(it) },
                        onOpenSystemPicker = {
                            onDismiss()
                            onOpenSystemPicker()
                        },
                    )
                    PickerMode.BROWSE -> BrowsePage(
                        padding = padding,
                        onLoadThumbnail = { path, ext, reqPx ->
                            support.loadThumbnail(path, ext, reqPx)
                        },
                        listing = shown,
                        crumbs = crumbs,
                        volumeLabelOfRoot = current?.let { cur ->
                            matchVolumeRoot(volumes, cur) { v -> v.root }
                                ?.let { pickerVolumeLabel(it.kind) }
                        },
                        query = query,
                        searchOpen = searchOpen,
                        onQueryChange = { query = it },
                        onCloseSearch = {
                            searchOpen = false
                            query = ""
                        },
                        onJump = { current = it },
                        onEnter = { current = it },
                        onTick = { requestPick(it) },
                    )
                }
            }
        }

        if (showNewFolder) {
            NewFolderDialog(
                current = current,
                errorRes = newFolderError,
                onDismiss = {
                    showNewFolder = false
                    newFolderError = 0
                },
                onCreated = { target ->
                    showNewFolder = false
                    newFolderError = 0
                    current = target
                },
                onError = { newFolderError = R.string.err_new_folder },
            )
        }

        pendingRootPick?.let { target ->
            RootPickWarningDialog(
                onContinue = {
                    pendingRootPick = null
                    performPick(target)
                },
                onDisableSubfoldersAndContinue = {
                    pendingRootPick = null
                    vm.setIncludeSubfolders(false)
                    performPick(target)
                },
                onDismiss = { pendingRootPick = null },
            )
        }
    }
}

/** The picker's two pages. */
private enum class PickerMode { STORAGES, BROWSE }
