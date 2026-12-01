package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.fs.StorageVolumeInfo
import com.mohammadjafari.sortview.fs.StorageVolumes
import com.mohammadjafari.sortview.fs.VolumeKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * v1.5.0: the in-app graphical folder picker — a Material bottom sheet
 * that works purely on java.io.File with the app's MANAGE_EXTERNAL_STORAGE
 * grant. It replaces the SYSTEM picker (OpenDocumentTree / DocumentsUI) as
 * the PRIMARY way to pick folders, because Android 11+ hard-blocks the
 * storage roots, Download and the first-level folders inside DocumentsUI
 * with its "for your privacy" message — a lock the app cannot lift, while
 * plain File I/O on the very same paths is fully allowed.
 *
 * Features (desktop file-manager parity):
 *  - volume cards on top («حافظه داخلی» / «کارت SD» / «فلش USB») with the
 *    free/total space of each — one tap switches volumes (fs/
 *    StorageVolumes.kt: StorageManager.storageVolumes on API 30+, the
 *    getExternalFilesDirs + /storage probe fallback on API 26–29);
 *  - one-tap first-level shortcuts (Download / DCIM / Pictures / Movies /
 *    Music / Documents) while browsing a volume root;
 *  - clickable breadcrumb path (volume label › folder › folder …);
 *  - folder rows with the item count, natural-sorted, loaded on
 *    Dispatchers.IO;
 *  - «+ پوشه جدید» — the name goes through Paths.safeFilenameStem and
 *    Paths.uniqueDestination (never overwrites), then the browser dives
 *    straight into the new folder;
 *  - a clear explanation (instead of a dead list) for Android/data and
 *    Android/obb — closed at the OS level on Android 11+ for EVERY app;
 *  - the big «استفاده از این پوشه» button hands the REAL path to the
 *    caller;
 *  - the overflow menu keeps «باز کردن با فایل‌منیجر سیستم»
 *    (OpenDocumentTree) as the escape hatch for special providers.
 *
 * No path-typing field anywhere — picking folders stays fully graphical.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StorageBrowserSheet(
    onDismiss: () -> Unit,
    onPicked: (File) -> Unit,
    initialDir: String?,
    onOpenSystemPicker: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        // ---- state -----------------------------------------------------
        var volumes by remember { mutableStateOf<List<StorageVolumeInfo>>(emptyList()) }
        var current by remember { mutableStateOf<File?>(null) }
        var listing by remember { mutableStateOf<DirListing?>(null) }
        var showNewFolder by remember { mutableStateOf(false) }
        var newFolderName by remember { mutableStateOf("") }
        var newFolderError by remember { mutableIntStateOf(0) }
        var menuOpen by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            volumes = withContext(Dispatchers.IO) { StorageVolumes.listVolumes(context) }
        }
        // First location: the caller's hint (last browsed / configured
        // folder when it still exists), else the internal storage root.
        LaunchedEffect(volumes, initialDir) {
            if (current != null || volumes.isEmpty()) return@LaunchedEffect
            val hint = initialDir?.takeIf { it.isNotBlank() }
                ?.let { runCatching { File(it).canonicalFile }.getOrNull() }
                ?.takeIf { it.isDirectory }
            current = hint
                ?: volumes.firstOrNull { it.kind == VolumeKind.INTERNAL }?.root
                ?: volumes.firstOrNull()?.root
        }
        LaunchedEffect(current) {
            val dir = current ?: return@LaunchedEffect
            listing = null
            listing = withContext(Dispatchers.IO) { loadListing(dir) }
        }

        // ---- derived ---------------------------------------------------
        val cur = current
        val curVolume = cur?.let { c -> matchVolume(volumes, c) }
        val volumeRoot = curVolume?.root
        val atVolumeRoot = cur != null && volumeRoot != null &&
            Paths.samePath(cur, volumeRoot)
        val showShortcuts = volumeRoot != null && atVolumeRoot

        // ---- sheet body ------------------------------------------------
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f)
                .navigationBarsPadding()
                .padding(horizontal = 6.dp),
        ) {
            // header: title + new-folder + overflow
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.browser_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = { showNewFolder = true; newFolderError = 0 }) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.browser_new_folder))
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = null)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.browser_open_system)) },
                            onClick = {
                                menuOpen = false
                                onDismiss()
                                onOpenSystemPicker()
                            },
                        )
                    }
                }
            }

            // volume cards: one tap switches the browsed storage
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                volumes.forEach { v ->
                    val selected = curVolume != null && Paths.samePath(curVolume.root, v.root)
                    Surface(
                        onClick = { current = v.root },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier,
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = volumeLabel(v.kind),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (v.freeBytes >= 0) {
                                Text(
                                    text = context.resolveStatus(
                                        statusOf(
                                            R.string.browser_free_of,
                                            "free" to Paths.fileSizeText(v.freeBytes),
                                            "total" to if (v.totalBytes > 0) Paths.fileSizeText(v.totalBytes) else "?",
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
            }

            // breadcrumb bar: up arrow + clickable path segments
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val parent = cur?.parentFile?.takeIf { it.isDirectory }
                IconButton(
                    onClick = { current = parent },
                    enabled = parent != null && !atVolumeRoot,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Filled.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.browser_up),
                        modifier = Modifier.size(22.dp),
                    )
                }
                breadcrumbSegments(volumes, cur, volumeKindLabels()).forEachIndexed { i, seg ->
                    if (i > 0) {
                        Text(
                            text = "  ›  ",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val last = i == breadcrumbSegments(volumes, cur, volumeKindLabels()).lastIndex
                    Text(
                        text = seg.label,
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
                            .clickable(enabled = seg.target != null) {
                                seg.target?.let { current = it }
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }

            // one-tap first-level shortcuts while inside a volume root
            if (showShortcuts && volumeRoot != null) {
                val shortcuts = remember(volumeRoot) { StorageVolumes.commonShortcuts(volumeRoot) }
                if (shortcuts.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        shortcuts.forEach { s ->
                            Surface(
                                onClick = { current = s },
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
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            // folder list (content-sized, scrolls + caps at 440 dp)
            val l = listing
            Box(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                when {
                    cur == null || l == null -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(160.dp),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator() }
                    }
                    l.locked -> {
                        ListingNote(text = stringResource(R.string.browser_locked))
                    }
                    l.unreadable -> {
                        ListingNote(text = stringResource(R.string.browser_unreadable))
                    }
                    l.entries.isEmpty() -> {
                        ListingNote(text = stringResource(R.string.browser_no_subfolders))
                    }
                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .heightIn(max = 440.dp),
                        ) {
                            l.entries.forEach { e ->
                                FolderRow(dir = e.dir, childCount = e.childCount) {
                                    current = e.dir
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }

            // footer: current path + the big pick button
            Text(
                text = cur?.absolutePath ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
            )
            Button(
                onClick = { cur?.let { onPicked(it) } },
                enabled = cur != null && l?.locked != true && l?.unreadable != true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.browser_use_this_folder))
            }
        }

        // ---- new-folder dialog -----------------------------------------
        if (showNewFolder) {
            AlertDialog(
                onDismissRequest = {
                    showNewFolder = false
                    newFolderName = ""
                },
                title = { Text(stringResource(R.string.browser_new_folder)) },
                text = {
                    Column {
                        OutlinedTextField(
                            value = newFolderName,
                            onValueChange = { newFolderName = it },
                            label = { Text(stringResource(R.string.field_name)) },
                            singleLine = true,
                        )
                        if (newFolderError != 0) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(newFolderError),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = newFolderName.isNotBlank() && cur != null,
                        onClick = {
                            val dir = cur ?: return@TextButton
                            scope.launch {
                                // Desktop parity: sanitize the stem, then
                                // unique_destination — never overwrite.
                                val base = File(dir, Paths.safeFilenameStem(newFolderName))
                                val target = Paths.uniqueDestination(base)
                                val ok = withContext(Dispatchers.IO) {
                                    try {
                                        target.mkdirs()
                                    } catch (_: Exception) {
                                        false
                                    }
                                }
                                if (ok) {
                                    showNewFolder = false
                                    newFolderName = ""
                                    newFolderError = 0
                                    current = target
                                } else {
                                    newFolderError = R.string.err_new_folder
                                }
                            }
                        },
                    ) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showNewFolder = false
                        newFolderName = ""
                    }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }
    }
}

// ---------------------------------------------------------------------
// supporting pieces
// ---------------------------------------------------------------------

/** One browsable subfolder: the directory plus its entry count. */
internal data class DirListing(
    val entries: List<Entry>,
    val locked: Boolean,
    val unreadable: Boolean,
) {
    data class Entry(val dir: File, val childCount: Int)
}

/**
 * IO listing of [dir]: subfolders only (folders are what a picker picks),
 * each with its total entry count (files + subdirs — the "how full is
 * this folder" hint), natural-sorted by name. [DirListing.locked] marks
 * the OS-level Android/data & Android/obb cases; [DirListing.unreadable]
 * marks every other listFiles() failure.
 */
private fun loadListing(dir: File): DirListing {
    val locked = StorageVolumes.isOsLockedDir(dir)
    val kids = try {
        dir.listFiles()
    } catch (_: Exception) {
        null
    }
    if (kids == null) {
        // Empty array = readable-and-empty; null = unreadable. For the
        // kernel-locked roots report the dedicated explanation instead.
        return DirListing(emptyList(), locked = locked, unreadable = !locked)
    }
    val folders = kids.filter { it.isDirectory }
    val entries = folders
        .map { f ->
            val count = try {
                f.listFiles()?.size ?: 0
            } catch (_: Exception) {
                0
            }
            DirListing.Entry(f, count)
        }
        .sortedWith { a, b -> Paths.compareNatural(a.dir.name, b.dir.name) }
    return DirListing(entries, locked = false, unreadable = false)
}

/** Localized label of a volume kind («حافظه داخلی» / «کارت SD» / …). */
@Composable
internal fun volumeLabel(kind: VolumeKind): String = stringResource(
    when (kind) {
        VolumeKind.INTERNAL -> R.string.vol_internal
        VolumeKind.SD_CARD -> R.string.vol_sd
        VolumeKind.USB_OTG -> R.string.vol_usb
    },
)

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

/** One clickable breadcrumb segment. */
private data class Crumb(val label: String, val target: File?)

/**
 * Breadcrumb segments of [dir]: the volume label first (jump to the
 * volume root), then every intermediate folder by name. When [dir] lives
 * outside every known volume the segments are the path parts themselves.
 * [labels] carries the composition-resolved localized volume names.
 */
private fun breadcrumbSegments(
    volumes: List<StorageVolumeInfo>,
    dir: File?,
    labels: Map<VolumeKind, String>,
): List<Crumb> {
    if (dir == null) return emptyList()
    val canon = try {
        dir.canonicalFile
    } catch (_: Exception) {
        dir
    }
    val volume = matchVolume(volumes, canon)
    val root = volume?.root
    val rel = if (root != null) {
        val rootPath = try {
            root.canonicalFile.absolutePath.trimEnd('/')
        } catch (_: Exception) {
            root.absolutePath.trimEnd('/')
        }
        val fullPath = canon.absolutePath.trimEnd('/')
        if (fullPath.length > rootPath.length && fullPath.startsWith(rootPath)) {
            fullPath.substring(rootPath.length + 1)
        } else {
            ""
        }
    } else {
        null
    }
    val crumbs = ArrayList<Crumb>()
    if (root != null) {
        crumbs.add(Crumb(labels[volume.kind] ?: volume.kind.name, root))
        if (!rel.isNullOrEmpty()) {
            var acc = root
            for (part in rel.split('/').filter { it.isNotEmpty() }) {
                acc = File(acc, part)
                crumbs.add(Crumb(part, acc))
            }
        }
    } else {
        // No matching volume — degrade to the path segments themselves.
        var acc: File? = null
        for (part in canon.absolutePath.trimEnd('/').split('/').filter { it.isNotEmpty() }) {
            acc = if (acc == null) File("/$part") else File(acc, part)
            crumbs.add(Crumb(part, acc))
        }
    }
    return crumbs
}

/** Localized labels of the three volume kinds (composition-resolved). */
@Composable
internal fun volumeKindLabels(): Map<VolumeKind, String> = mapOf(
    VolumeKind.INTERNAL to stringResource(R.string.vol_internal),
    VolumeKind.SD_CARD to stringResource(R.string.vol_sd),
    VolumeKind.USB_OTG to stringResource(R.string.vol_usb),
)

/**
 * The folder glyph — canvas-drawn because material-icons-core ships no
 * Folder icon and material-icons-extended would add ~10 MB of unminified
 * APK weight (the same reasoning as the undo/mute painters above).
 */
internal fun folderPainter(tint: Color): Painter = object : Painter() {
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

/** One folder row: glyph + name + item count. */
@Composable
private fun FolderRow(dir: File, childCount: Int, onClick: () -> Unit) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = folderPainter(MaterialTheme.colorScheme.primary),
            contentDescription = null,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = dir.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = context.resolveStatus(statusOf(R.string.browser_items, "n" to childCount)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Centred one-line note for the empty / locked / unreadable list states. */
@Composable
private fun ListingNote(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 160.dp)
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
