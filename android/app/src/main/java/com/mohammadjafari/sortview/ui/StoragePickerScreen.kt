package com.mohammadjafari.sortview.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.Build
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.PickerCrumb
import com.mohammadjafari.sortview.fs.PickerDirListing
import com.mohammadjafari.sortview.fs.PickerEntry
import com.mohammadjafari.sortview.fs.PickerListing
import com.mohammadjafari.sortview.fs.PickerSort
import com.mohammadjafari.sortview.fs.StorageVolumeInfo
import com.mohammadjafari.sortview.fs.StorageVolumes
import com.mohammadjafari.sortview.fs.VolumeKind
import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * v1.5.1: the FULL-SCREEN storage picker (ui/StoragePickerScreen.kt) that
 * replaces the v1.5.0 ModalBottomSheet. The sheet had a fatal Compose
 * modifier-order bug — `.verticalScroll(...).heightIn(max = 440.dp)` —
 * which CLAMPED THE CONTENT to 440 dp (modifiers wrap outside-in, so the
 * inner heightIn cut the scrollable's child): only the first 5–8 folders
 * were visible, scrolling never revealed `Download` / `Pictures` /
 * `Documents`, and the sheet's drag gesture fought the inner scroll.
 *
 * The picker is now a Material 3 full-screen Dialog surface:
 *  - page 1 — a storages dashboard: one full card per REAL volume (the
 *    v1.5.1 probe fix keeps the fake `/storage/emulated` and
 *    `/storage/self` entries out) with a usage bar, exact
 *    «X آزاد از Y (pct٪)» text, a read-only badge, LIVE mount/unmount
 *    listening (StorageManager.registerStorageVolumeCallback on API 30+,
 *    a media BroadcastReceiver on API 26–29) + a refresh button;
 *    quick-access chips (computed on Dispatchers.IO) and the
 *    «پوشه‌های اخیر» ring (last 5 picks — android_prefs.json, never
 *    config.json, via the safe co-writer ui/PickerSupport.kt);
 *  - page 2 — a LazyColumn folder/file browser: clickable breadcrumb
 *    (computed ONCE per directory on IO), instant name search, sort
 *    (name / newest / largest), hidden-entry toggle, «+ پوشه جدید»,
 *    a direct-select tick button per folder row, thumbnails for
 *    images/videos (Coil + the picker's ThumbnailEngine through
 *    ui/PickerSupport.kt) and a MediaGroup badge for everything else;
 *  - the listing core (fs/PickerListing.kt) pays exactly ONE
 *    dir.listFiles() — never one per subfolder (the v1.5.0 child-count
 *    scan that hammered FUSE 50x before the first row rendered);
 *  - a complete BackHandler: back goes up one level, at the volume root
 *    back to the storages page, and there it closes the picker;
 *  - picking the WHOLE storage while «شامل فایل‌های زیرپوشه‌ها» is on
 *    raises a short warning (continue / turn subfolders off) — a root
 *    scan can otherwise take minutes;
 *  - «انتخاب با فایل‌منیجر سیستم (پیشرفته)» keeps the OpenDocumentTree
 *    escape hatch (TreeUriResolver) one tap away.
 *
 * No path-typing field anywhere — picking folders stays fully graphical.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StoragePickerScreen(
    vm: SortViewModel,
    onDismiss: () -> Unit,
    onPicked: (File) -> Unit,
    onOpenSystemPicker: () -> Unit,
    /** True for SOURCE picks — the root-pick warning reads includeSubfolders. */
    rootPickWarns: Boolean,
) {
    val context = LocalContext.current
    val st by vm.state.collectAsState()
    val support = remember(context) {
        PickerSupport(context.applicationContext as Application)
    }

    // v1.5.1 review fix (remember for rootPickWarns): the source-pick
    // signal is frozen ONCE per picker open — exactly what this file's
    // KDoc and StorageBrowserSheet promise («read once when the picker
    // opens»). Without remember, every recomposition re-derives the
    // flag live from the ViewModel state, so a mid-session flip of
    // categoryDialogPath (or a parent recomposition passing a new value)
    // could silently change the root-pick warning behavior while folders
    // are being browsed.
    val warnsOnRootPick = remember { rootPickWarns }

    // ---- state ------------------------------------------------------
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

    // ---- effects ----------------------------------------------------
    // Volume discovery: initial load + every mount/unmount tick + the
    // refresh button (they all bump volumeTick).
    LaunchedEffect(volumeTick) {
        volumes = withContext(Dispatchers.IO) {
            StorageVolumes.listVolumes(context)
        }
    }

    // Live storage watching. API 30+: StorageManager callback. API 26–29:
    // the classic media mount/unmount/eject broadcasts. Either way the
    // cards re-scan as soon as an SD card / USB drive appears or leaves.
    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        var api30Callback: StorageManager.StorageVolumeCallback? = null
        var receiver: BroadcastReceiver? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && sm != null) {
            api30Callback = object : StorageManager.StorageVolumeCallback() {
                override fun onStateChanged(volume: StorageVolume) {
                    volumeTick++
                }
            }
            try {
                sm.registerStorageVolumeCallback(
                    androidx.core.content.ContextCompat.getMainExecutor(context),
                    api30Callback,
                )
            } catch (_: Exception) {
                api30Callback = null
            }
        }
        if (api30Callback == null) {
            receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    volumeTick++
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_MEDIA_MOUNTED)
                addAction(Intent.ACTION_MEDIA_UNMOUNTED)
                addAction(Intent.ACTION_MEDIA_EJECT)
                // v1.5.1 review fix (the API 26–29 watcher never fired):
                // these protected broadcasts carry file:// data URIs, and an
                // IntentFilter with actions but NO data scheme can never
                // match a data-bearing broadcast (IntentFilter.match fails
                // on the scheme step) — on Android 8–10 the storages
                // dashboard sat silent through every SD-card / USB-OTG
                // mount-unmount, only the manual refresh button worked.
                // addDataScheme("file") is the canonical pairing for these
                // broadcasts. The API 30+ path above needs no intent
                // matching (StorageVolumeCallback) and is untouched.
                addDataScheme("file")
            }
            try {
                androidx.core.content.ContextCompat.registerReceiver(
                    context,
                    receiver,
                    filter,
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            } catch (_: Exception) {
                receiver = null
            }
        }
        onDispose {
            if (api30Callback != null && sm != null) {
                try {
                    sm.unregisterStorageVolumeCallback(api30Callback)
                } catch (_: Exception) {
                }
            }
            if (receiver != null) {
                try {
                    context.unregisterReceiver(receiver)
                } catch (_: Exception) {
                }
            }
        }
    }

    // Quick-access chips of the INTERNAL volume — IO, never the render path.
    LaunchedEffect(volumes) {
        quickShortcuts = withContext(Dispatchers.IO) {
            volumes.firstOrNull { it.kind == VolumeKind.INTERNAL }
                ?.let { StorageVolumes.commonShortcuts(it.root) }
                ?: emptyList()
        }
    }

    // «پوشه‌های اخیر» — the last five PICKED folders, validated on IO
    // (gone folders drop out silently) and only ones inside a known volume.
    // Reloaded whenever the volume list changes (picks close the picker, so
    // the next open re-reads the fresh ring anyway).
    LaunchedEffect(volumes) {
        recentDirs = withContext(Dispatchers.IO) {
            support.recentPickerPaths()
                .asSequence()
                .mapNotNull { p -> runCatching { File(p).canonicalFile }.getOrNull() }
                .filter { it.isDirectory }
                .filter { matchVolume(volumes, it) != null }
                .distinctBy { it.absolutePath }
                .take(5)
                .toList()
        }
    }

    // ONE listFiles() per directory (PickerListing) + the breadcrumb,
    // both on IO; reloaded on navigation, hidden-toggle, sort or refresh.
    // The current == dir guard keeps a fast navigation race from painting
    // a stale listing over the NEW folder.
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

    // ---- helpers ----------------------------------------------------
    fun openBrowse(f: File) {
        val vol = matchVolume(volumes, f)
        browseRoot = vol?.root ?: anchorRoot(f)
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
        val root = browseRoot
        if (warnsOnRootPick && root != null && Paths.samePath(f, root) && st.includeSubfolders) {
            // Picking the WHOLE storage with «شامل فایل‌های زیرپوشه‌ها» on
            // would recurse the entire volume — warn once, let the user
            // continue or turn the switch off first.
            pendingRootPick = f
        } else {
            performPick(f)
        }
    }

    fun goUp() {
        val cur = current
        val root = browseRoot
        if (cur != null && root != null && !Paths.samePath(cur, root)) {
            current = cur.parentFile?.takeIf { it.isDirectory } ?: root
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

    // The visible (quick-search filtered) listing — recomputed only when
    // the listing itself or the query changes, never per frame.
    val shown = remember(listing, query) {
        val l = listing
        when {
            l == null || query.isBlank() -> l
            else -> PickerDirListing(
                folders = l.folders.filter {
                    PickerListing.nameMatches(it.file.name, query)
                },
                files = l.files.filter { PickerListing.nameMatches(it.file.name, query) },
                locked = l.locked,
                unreadable = l.unreadable,
            )
        }
    }

    // ---- full-screen host -------------------------------------------
    val topBarTitle = if (mode == PickerMode.STORAGES) {
        stringResource(R.string.picker_storages_title)
    } else {
        val cur = current
        val vol = cur?.let { matchVolume(volumes, it) }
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
            // Inside the dialog content so the dialog window's back
            // dispatcher routes to it: back walks up the hierarchy instead
            // of killing the whole picker.
            BackHandler { goBack() }

            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = topBarTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = { goBack() }) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back),
                                )
                            }
                        },
                        actions = {
                            if (mode == PickerMode.BROWSE) {
                                IconButton(
                                    onClick = {
                                        if (searchOpen) {
                                            searchOpen = false
                                            query = ""
                                        } else {
                                            searchOpen = true
                                        }
                                    },
                                ) {
                                    Icon(
                                        Icons.Filled.Search,
                                        contentDescription = stringResource(R.string.picker_search),
                                    )
                                }
                                IconButton(onClick = { showNewFolder = true; newFolderError = 0 }) {
                                    Icon(
                                        Icons.Filled.Add,
                                        contentDescription = stringResource(R.string.browser_new_folder),
                                    )
                                }
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(Icons.Filled.MoreVert, contentDescription = null)
                                    }
                                    DropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(R.string.picker_sort),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            },
                                            onClick = {},
                                            enabled = false,
                                        )
                                        sortMenuItem(PickerSort.NAME, sort) {
                                            sort = PickerSort.NAME
                                            menuOpen = false
                                        }
                                        sortMenuItem(PickerSort.NEWEST, sort) {
                                            sort = PickerSort.NEWEST
                                            menuOpen = false
                                        }
                                        sortMenuItem(PickerSort.LARGEST, sort) {
                                            sort = PickerSort.LARGEST
                                            menuOpen = false
                                        }
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.picker_show_hidden)) },
                                            onClick = {
                                                showHidden = !showHidden
                                                menuOpen = false
                                            },
                                            trailingIcon = {
                                                Checkbox(
                                                    checked = showHidden,
                                                    onCheckedChange = null,
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.btn_refresh)) },
                                            onClick = {
                                                menuOpen = false
                                                listingTick++
                                            },
                                            trailingIcon = {
                                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                            },
                                        )
                                    }
                                }
                            } else {
                                IconButton(onClick = { volumeTick++ }) {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = stringResource(R.string.btn_refresh),
                                    )
                                }
                            }
                        },
                    )
                },
                bottomBar = {
                    if (mode == PickerMode.BROWSE) {
                        PickerBottomBar(shown) { current?.let { requestPick(it) } }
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
                        support = support,
                        listing = shown,
                        crumbs = crumbs,
                        volumeLabelOfRoot = current?.let { cur ->
                            matchVolume(volumes, cur)?.let { pickerVolumeLabel(it.kind) }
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

        // ---- new-folder dialog --------------------------------------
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
                    // Dive straight into the folder just created.
                    current = target
                },
                onError = { newFolderError = R.string.err_new_folder },
            )
        }

        // ---- whole-storage warning ----------------------------------
        pendingRootPick?.let { target ->
            AlertDialog(
                onDismissRequest = { pendingRootPick = null },
                title = { Text(stringResource(R.string.picker_root_warn_title)) },
                text = { Text(stringResource(R.string.picker_root_warn_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        pendingRootPick = null
                        performPick(target)
                    }) {
                        Text(stringResource(R.string.picker_root_warn_continue))
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        pendingRootPick = null
                        vm.setIncludeSubfolders(false)
                        performPick(target)
                    }) {
                        Text(stringResource(R.string.picker_root_warn_disable))
                    }
                },
            )
        }
    }
}

/** The picker's two pages. */
private enum class PickerMode { STORAGES, BROWSE }

// ---------------------------------------------------------------------
// page 1 — the storages dashboard
// ---------------------------------------------------------------------

@Composable
private fun StoragesPage(
    padding: PaddingValues,
    volumes: List<StorageVolumeInfo>,
    quickShortcuts: List<File>,
    recentDirs: List<File>,
    onOpenVolume: (StorageVolumeInfo) -> Unit,
    onOpenShortcut: (File) -> Unit,
    onOpenRecent: (File) -> Unit,
    onOpenSystemPicker: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(volumes, key = { "vol:" + it.root.absolutePath }) { v ->
            VolumeCard(v) { onOpenVolume(v) }
        }
        if (quickShortcuts.isNotEmpty()) {
            item { SectionLabel(stringResource(R.string.picker_quick)) }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickShortcuts.forEach { s ->
                        Surface(
                            onClick = { onOpenShortcut(s) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                            ),
                        ) {
                            Text(
                                text = s.name,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
        if (recentDirs.isNotEmpty()) {
            item { SectionLabel(stringResource(R.string.picker_recent)) }
            items(recentDirs, key = { "recent:" + it.absolutePath }) { d ->
                RecentRow(d) { onOpenRecent(d) }
            }
        }
        item {
            Surface(
                onClick = onOpenSystemPicker,
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.picker_open_system_advanced),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

/** One full storage card: glyph, name, real path, usage bar, space text. */
@Composable
private fun VolumeCard(v: StorageVolumeInfo, onClick: () -> Unit) {
    val context = LocalContext.current
    val usedFraction = if (v.totalBytes > 0) {
        ((v.totalBytes - v.freeBytes).toFloat() / v.totalBytes).coerceIn(0f, 1f)
    } else {
        0f
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = storageGlyphPainter(
                            v.kind,
                            MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = pickerVolumeLabel(v.kind),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!v.canWrite) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.vol_read_only),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    // The mount point must read LEFT-TO-RIGHT even in the
                    // Persian UI, otherwise the path scrambles.
                    LtrText(
                        text = v.root.absolutePath,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (v.totalBytes > 0 && v.freeBytes >= 0) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { usedFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (usedFraction > 0.9f) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    trackColor = MaterialTheme.colorScheme.surface,
                )
                Spacer(Modifier.height(6.dp))
                val pct = if (v.totalBytes > 0) {
                    ((v.freeBytes * 100) / v.totalBytes).toInt().coerceIn(0, 100)
                } else {
                    0
                }
                Text(
                    text = context.resolveStatus(
                        statusOf(
                            R.string.vol_free_pct,
                            "free" to Paths.fileSizeText(v.freeBytes),
                            "total" to Paths.fileSizeText(v.totalBytes),
                            "pct" to pct,
                        ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** «پوشه‌های اخیر» row: the folder name plus its full (LTR) path. */
@Composable
private fun RecentRow(dir: File, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = pickerFolderPainter(MaterialTheme.colorScheme.primary),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = dir.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LtrText(
                    text = dir.absolutePath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------
// page 2 — the folder / file browser
// ---------------------------------------------------------------------

@Composable
private fun BrowsePage(
    padding: PaddingValues,
    support: PickerSupport,
    listing: PickerDirListing?,
    crumbs: List<PickerCrumb>,
    volumeLabelOfRoot: String?,
    query: String,
    searchOpen: Boolean,
    onQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    onJump: (File) -> Unit,
    onEnter: (File) -> Unit,
    onTick: (File) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
    ) {
        val context = LocalContext.current
        if (searchOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    label = { Text(stringResource(R.string.picker_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onCloseSearch) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                    )
                }
            }
        }

        // Breadcrumb — computed once per directory change (IO), rendered
        // from state; the first segment always shows the localized volume
        // label and jumps to the volume root.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            crumbs.forEachIndexed { i, seg ->
                if (i > 0) {
                    Text(
                        text = "  ›  ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val last = i == crumbs.lastIndex
                Text(
                    text = if (i == 0 && volumeLabelOfRoot != null) {
                        volumeLabelOfRoot
                    } else {
                        seg.label
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (last) FontWeight.Bold else FontWeight.Normal,
                    color = if (last) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onJump(seg.target) }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                listing == null -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                }
                listing.locked -> {
                    ListingNote(text = stringResource(R.string.browser_locked))
                }
                listing.unreadable -> {
                    ListingNote(text = stringResource(R.string.browser_unreadable))
                }
                listing.folderCount == 0 && listing.fileCount == 0 -> {
                    ListingNote(
                        text = if (query.isBlank()) {
                            stringResource(R.string.browser_empty_dir)
                        } else {
                            context.resolveStatus(
                                statusOf(R.string.picker_no_match, "q" to query),
                            )
                        },
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        val showHeaders = listing.folderCount > 0 && listing.fileCount > 0
                        if (showHeaders) {
                            item(key = "hdr-folders") {
                                SectionLabel(stringResource(R.string.picker_folders_header))
                            }
                        }
                        items(
                            listing.folders,
                            key = { "d:" + it.file.absolutePath },
                        ) { entry ->
                            FolderRow(
                                entry = entry,
                                onEnter = { onEnter(entry.file) },
                                onTick = { onTick(entry.file) },
                            )
                        }
                        if (showHeaders) {
                            item(key = "hdr-files") {
                                SectionLabel(stringResource(R.string.picker_files_header))
                            }
                        }
                        items(
                            listing.files,
                            key = { "f:" + it.file.absolutePath },
                        ) { entry ->
                            FileRow(entry = entry, support = support)
                        }
                    }
                }
            }
        }
    }
}

/** One folder row: glyph (or the OS-lock glyph) + name + direct-select tick. */
@Composable
private fun FolderRow(
    entry: PickerEntry,
    onEnter: () -> Unit,
    onTick: () -> Unit,
) {
    val locked = StorageVolumes.isOsLockedDir(entry.file)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEnter)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = if (locked) {
                lockPainter(MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                pickerFolderPainter(MaterialTheme.colorScheme.primary)
            },
            contentDescription = null,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = entry.file.name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // Direct select: pick this folder without diving into it.
        IconButton(onClick = onTick, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.Filled.Check,
                contentDescription = stringResource(R.string.picker_select_folder),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** One file row: thumbnail / group badge + name + size (dimmed preview). */
@Composable
private fun FileRow(entry: PickerEntry, support: PickerSupport) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThumbBox(entry, support, modifier = Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.file.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.sizeBytes >= 0) {
                Text(
                    text = Paths.fileSizeText(entry.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Thumbnail of one file row: Coil for images, the engine for videos. */
@Composable
private fun ThumbBox(entry: PickerEntry, support: PickerSupport, modifier: Modifier) {
    val group = entry.group ?: MediaGroup.OTHER
    val dimmed = modifier.clip(RoundedCornerShape(8.dp)).alpha(0.85f)
    when (entry.group) {
        MediaGroup.IMAGE -> {
            SubcomposeAsyncImage(
                model = entry.file,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = dimmed,
                loading = { GroupBadge(group, Modifier.fillMaxSize()) },
                error = { GroupBadge(group, Modifier.fillMaxSize()) },
            )
        }
        MediaGroup.VIDEO -> {
            var bmp by remember(entry.file.absolutePath) {
                mutableStateOf<Bitmap?>(null)
            }
            LaunchedEffect(entry.file.absolutePath) {
                bmp = support.loadThumbnail(
                    entry.file.path,
                    entry.file.name.substringAfterLast('.', ""),
                    Paths.DEFAULT_THUMB,
                )
            }
            val b = bmp
            if (b != null) {
                Image(
                    bitmap = b.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = dimmed,
                )
            } else {
                GroupBadge(group, dimmed)
            }
        }
        else -> GroupBadge(group, dimmed)
    }
}

/** The desktop-parity gradient type card (MediaGroup colors + label). */
@Composable
private fun GroupBadge(group: MediaGroup, modifier: Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(group.topColor), Color(group.bottomColor)),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = group.cardLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------
// dialogs / small pieces
// ---------------------------------------------------------------------

@Composable
private fun NewFolderDialog(
    current: File?,
    errorRes: Int,
    onDismiss: () -> Unit,
    onCreated: (File) -> Unit,
    onError: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browser_new_folder)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.field_name)) },
                    singleLine = true,
                )
                if (errorRes != 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(errorRes),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && current != null,
                onClick = {
                    val dir = current ?: return@TextButton
                    scope.launch {
                        // Desktop parity: sanitize the stem, then
                        // unique_destination — never overwrite.
                        val base = File(dir, Paths.safeFilenameStem(name))
                        val target = Paths.uniqueDestination(base)
                        val ok = withContext(Dispatchers.IO) {
                            try {
                                target.mkdirs()
                            } catch (_: Exception) {
                                false
                            }
                        }
                        if (ok) onCreated(target) else onError()
                    }
                },
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/** One sort radio row of the overflow menu. */
@Composable
private fun sortMenuItem(mode: PickerSort, current: PickerSort, onPick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(sortLabel(mode))) },
        onClick = onPick,
        trailingIcon = {
            RadioButton(selected = current == mode, onClick = null)
        },
    )
}

@Composable
private fun sortLabel(mode: PickerSort): Int = when (mode) {
    PickerSort.NAME -> R.string.sort_name
    PickerSort.NEWEST -> R.string.sort_newest
    PickerSort.LARGEST -> R.string.sort_largest
}

/** «X پوشه • Y فایل» — the filtered numbers the user actually sees. */
@Composable
private fun PickerBottomBar(listing: PickerDirListing?, onUse: () -> Unit) {
    val context = LocalContext.current
    Surface(tonalElevation = 2.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (listing == null) {
                    ""
                } else {
                    context.resolveStatus(
                        statusOf(
                            R.string.picker_folders_files,
                            "folders" to listing.folderCount,
                            "files" to listing.fileCount,
                        ),
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onUse,
                enabled = listing != null && !listing.locked && !listing.unreadable,
            ) {
                Text(stringResource(R.string.browser_use_this_folder))
            }
        }
    }
}

/** Small uppercase-ish section label (quick access / recents / headers). */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

/** Centred one-line note for the empty / locked / unreadable list states. */
@Composable
private fun ListingNote(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Text pinned to LTR direction (paths inside the RTL UI). */
@Composable
private fun LtrText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------
// painters (canvas-drawn — no material-icons-extended dependency)
// ---------------------------------------------------------------------

/** Localized label of a volume kind («حافظه داخلی» / «کارت SD» / …). */
@Composable
private fun pickerVolumeLabel(kind: VolumeKind): String = stringResource(
    when (kind) {
        VolumeKind.INTERNAL -> R.string.vol_internal
        VolumeKind.SD_CARD -> R.string.vol_sd
        VolumeKind.USB_OTG -> R.string.vol_usb
    },
)

/**
 * The folder glyph — canvas-drawn because material-icons-core ships no
 * Folder icon and material-icons-extended would add ~10 MB of unminified
 * APK weight (the same reasoning as the undo/mute painters in v1.2.0).
 */
private fun pickerFolderPainter(tint: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val path = Path().apply {
            // Back tab of the folder.
            moveTo(3f, 7f)
            lineTo(3f, 5.8f)
            quadraticTo(3f, 5f, 3.8f, 5f)
            lineTo(8.6f, 5f)
            quadraticTo(9.2f, 5f, 9.6f, 5.4f)
            lineTo(10.9f, 6.8f)
            lineTo(20.2f, 6.8f)
            quadraticTo(21f, 6.8f, 21f, 7.6f)
            lineTo(21f, 18.2f)
            quadraticTo(21f, 19f, 20.2f, 19f)
            lineTo(3.8f, 19f)
            quadraticTo(3f, 19f, 3f, 18.2f)
            close()
        }
        drawPath(path, tint, style = Fill)
    }
}

/** The OS-lock glyph for Android/data & Android/obb rows. */
private fun lockPainter(tint: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        // Shackle.
        drawArc(
            color = tint,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(8f, 4.5f),
            size = Size(8f, 8f),
            style = Stroke(2f),
        )
        // Body.
        drawRoundRect(
            color = tint,
            topLeft = Offset(5.5f, 11f),
            size = Size(13f, 9f),
            cornerRadius = CornerRadius(2f, 2f),
            style = Fill,
        )
    }
}

/** Phone / SD card / USB drive glyphs for the volume cards. */
private fun storageGlyphPainter(kind: VolumeKind, tint: Color): Painter =
    object : Painter() {
        override val intrinsicSize: Size = Size(24f, 24f)

        override fun DrawScope.onDraw() {
            when (kind) {
                VolumeKind.INTERNAL -> {
                    // A filled rounded phone silhouette.
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(6.5f, 3f),
                        size = Size(11f, 18f),
                        cornerRadius = CornerRadius(2.5f, 2.5f),
                        style = Fill,
                    )
                }
                VolumeKind.SD_CARD -> {
                    // The notched SD outline + its contact pins.
                    val body = Path().apply {
                        moveTo(6.5f, 4.5f)
                        lineTo(12.5f, 4.5f)
                        lineTo(17f, 9f)
                        lineTo(17f, 18.5f)
                        quadraticTo(17f, 20f, 15.5f, 20f)
                        lineTo(8f, 20f)
                        quadraticTo(6.5f, 20f, 6.5f, 18.5f)
                        close()
                    }
                    drawPath(body, tint, style = Stroke(1.6f))
                    for (i in 0 until 3) {
                        drawRect(
                            color = tint,
                            topLeft = Offset(9f + i * 2.2f, 6f),
                            size = Size(1.4f, 3.2f),
                            style = Fill,
                        )
                    }
                }
                VolumeKind.USB_OTG -> {
                    // Connector + drive body, a one-tint stick silhouette.
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(8f, 3.5f),
                        size = Size(8f, 6.5f),
                        cornerRadius = CornerRadius(1f, 1f),
                        style = Fill,
                    )
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(6f, 11.5f),
                        size = Size(12f, 9f),
                        cornerRadius = CornerRadius(2f, 2f),
                        style = Fill,
                    )
                }
            }
        }
    }

// ---------------------------------------------------------------------
// path helpers
// ---------------------------------------------------------------------

/** The volume whose root contains [dir] (canonical prefix match). */
private fun matchVolume(volumes: List<StorageVolumeInfo>, dir: File): StorageVolumeInfo? {
    val path = try {
        dir.canonicalFile.absolutePath.trimEnd('/') + "/"
    } catch (_: Exception) {
        dir.absolutePath.trimEnd('/') + "/"
    }
    var best: StorageVolumeInfo? = null
    var bestLen = -1
    for (v in volumes) {
        val rootPath = try {
            v.root.canonicalFile.absolutePath.trimEnd('/') + "/"
        } catch (_: Exception) {
            v.root.absolutePath.trimEnd('/') + "/"
        }
        if (path.startsWith(rootPath) && rootPath.length > bestLen) {
            best = v
            bestLen = rootPath.length
        }
    }
    return best
}

/**
 * Nearest /storage anchor of a path when no discovered volume matches:
 * walks up (max 8 levels) to the child of /storage; the path itself is
 * the fallback. Only used when the caller hands in a path outside every
 * known volume — the recents ring filters those out before this runs.
 */
private fun anchorRoot(f: File): File {
    var cur = f
    for (i in 0 until 8) {
        val parent = cur.parentFile ?: break
        val parentPath = parent.absolutePath.trimEnd('/')
        if (parentPath == "/storage") return cur
        if (parentPath == "/" || parentPath.isEmpty()) break
        cur = parent
    }
    return cur
}
