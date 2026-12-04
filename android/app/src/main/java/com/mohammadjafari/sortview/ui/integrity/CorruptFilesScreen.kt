package com.mohammadjafari.sortview.ui.integrity

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.appGraph
import com.mohammadjafari.sortview.data.Category
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.probe.ProbeDepth
import com.mohammadjafari.sortview.scan.FolderScanner
import com.mohammadjafari.sortview.ui.SortViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Full-screen Corrupt Files inspector & safe category mover (S26 + S27).
 *
 * Strictly separates DEFINITELY_CORRUPT (pre-selected) from SUSPECT
 * (unchecked by default), displays the exact localized corruption reason,
 * supports "It's fine — ignore" persistence, and moves selected files to
 * any user category through [SortViewModel.movePathsToCategory] with Undo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorruptFilesScreen(
    vm: SortViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val appState by vm.state.collectAsState()
    val feedPrefs by vm.feedPrefs.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }

    val graph = remember(context) { context.appGraph }
    val ignoreStore = graph.integrityIgnoreStore
    val scanner = remember(graph) { graph.createIntegrityScanner() }

    val scanState by scanner.state.collectAsState()
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var selectedDepth by remember { mutableStateOf(ProbeDepth.QUICK) }
    var activeTab by remember { mutableIntStateOf(0) } // 0 = definite, 1 = suspect
    var typeFilter by remember { mutableStateOf(IntegrityTypeFilter.ALL) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showMoveSheet by remember { mutableStateOf(false) }
    var pendingConfirmCategory by remember { mutableStateOf<Category?>(null) }
    var pausedByLifecycle by remember { mutableStateOf(false) }

    fun startScan(depth: ProbeDepth) {
        scanJob?.cancel()
        pausedByLifecycle = false
        selectedDepth = depth
        selectedPaths = emptySet()
        val folder = appState.candidateFolder
        val recursive = appState.includeSubfolders
        val volHint = folder.take(24)
        if (folder.isEmpty()) return
        scanJob = scope.launch {
            val finalState = scanner.scanDiscovered(depth = depth, volumeId = volHint) { emit ->
                // Walk the selected source directly instead of relying on the
                // sort grid's filtered/cached listing. Streaming lets probing
                // begin while a large recursive tree is still being enumerated.
                FolderScanner().scan(File(folder), recursive) { file -> emit(file) }
            }
            // Pre-select DEFINITELY_CORRUPT images/videos only; docs/archives/audio & SUSPECT stay manual (R7).
            selectedPaths = if (finalState.failed) {
                emptySet()
            } else {
                finalState.definitelyCorrupt
                    .filter { it.result.kind == MediaGroup.IMAGE || it.result.kind == MediaGroup.VIDEO }
                    .mapTo(LinkedHashSet()) { it.path }
            }
        }
    }

    LaunchedEffect(appState.candidateFolder, appState.includeSubfolders) {
        scanJob?.cancel()
        scanner.reset()
        pausedByLifecycle = false
        selectedPaths = emptySet()
        if (appState.candidateFolder.isNotEmpty()) {
            startScan(ProbeDepth.QUICK)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val cur = scanner.state.value
            if (event == Lifecycle.Event.ON_STOP && cur.running && !cur.paused) {
                pausedByLifecycle = true
                scanner.pause()
            } else if (event == Lifecycle.Event.ON_START && pausedByLifecycle) {
                pausedByLifecycle = false
                if (cur.running && cur.paused) scanner.resume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            scanJob?.cancel()
        }
    }

    BackHandler {
        scanJob?.cancel()
        onBack()
    }

    val visibleList = remember(scanState, activeTab, typeFilter) {
        val raw = if (activeTab == 0) scanState.definitelyCorrupt else scanState.suspect
        raw.filter { matchesTypeFilter(it.result.kind, typeFilter) }
    }

    val undoLabel = stringResource(R.string.corrupt_undo_btn)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.corrupt_screen_title)) },
                navigationIcon = {
                    IconButton(onClick = { scanJob?.cancel(); onBack() }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (scanState.running) {
                        IconButton(onClick = { scanJob?.cancel() }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_cancel))
                        }
                    } else if (appState.candidateFolder.isNotEmpty()) {
                        IconButton(onClick = { startScan(selectedDepth) }) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.corrupt_rescan))
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (selectedPaths.isNotEmpty()) {
                Surface(tonalElevation = 4.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = { showMoveSheet = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.Send, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.corrupt_move_selected_btn, selectedPaths.size))
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            ScanControlHeader(
                selectedDepth = selectedDepth,
                scanState = scanState,
                hasSourceFolder = appState.candidateFolder.isNotEmpty(),
                onStart = { startScan(it) },
                onTogglePause = {
                    pausedByLifecycle = false
                    if (scanState.paused) scanner.resume() else scanner.pause()
                },
            )

            ScanInfoBanner(
                wrongExtCount = scanState.wrongExtension.size,
                deferredCount = scanState.deferredCount,
                ignoredCount = scanState.ignoredCount,
                unsupportedCount = scanState.unsupportedCount,
                failed = scanState.failed,
            )

            TabRow(selectedTabIndex = activeTab) {
                Tab(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    text = {
                        Text(
                            stringResource(R.string.corrupt_tab_definite, scanState.definitelyCorrupt.size),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
                Tab(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    text = {
                        Text(
                            stringResource(R.string.corrupt_tab_suspect, scanState.suspect.size),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }

            TypeFilterBar(current = typeFilter, onSelect = { typeFilter = it })

            if (visibleList.isNotEmpty()) {
                val allVisibleSelected = visibleList.all { it.path in selectedPaths }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (activeTab == 0) {
                            stringResource(R.string.corrupt_definite_desc)
                        } else {
                            stringResource(R.string.corrupt_suspect_desc)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            selectedPaths = if (allVisibleSelected) {
                                selectedPaths - visibleList.mapTo(HashSet()) { it.path }
                            } else {
                                selectedPaths + visibleList.map { it.path }
                            }
                        },
                    ) {
                        Text(
                            if (allVisibleSelected) {
                                stringResource(R.string.corrupt_deselect_all)
                            } else {
                                stringResource(R.string.corrupt_select_all)
                            },
                        )
                    }
                }
            }

            HorizontalDivider()

            if (appState.candidateFolder.isEmpty()) {
                EmptyCenterNote(stringResource(R.string.corrupt_pick_folder_first))
            } else if (visibleList.isEmpty() && scanState.failed) {
                EmptyCenterNote(stringResource(R.string.corrupt_scan_failed))
            } else if (visibleList.isEmpty() && scanState.cancelled) {
                EmptyCenterNote(stringResource(R.string.corrupt_scan_cancelled))
            } else if (visibleList.isEmpty() && !scanState.running) {
                EmptyCenterNote(
                    if (activeTab == 0) {
                        stringResource(R.string.corrupt_empty_definite)
                    } else {
                        stringResource(R.string.corrupt_empty_suspect)
                    },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(visibleList, key = { it.path }) { finding ->
                        FindingRow(
                            finding = finding,
                            checked = finding.path in selectedPaths,
                            onToggle = {
                                selectedPaths = if (finding.path in selectedPaths) {
                                    selectedPaths - finding.path
                                } else {
                                    selectedPaths + finding.path
                                }
                            },
                            onIgnore = {
                                val targetPath = finding.path
                                scanner.removePaths(setOf(targetPath))
                                selectedPaths = selectedPaths - targetPath
                                scope.launch(Dispatchers.IO) {
                                    ignoreStore.ignore(File(targetPath))
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showMoveSheet) {
        CorruptMoveSheet(
            selectedCount = selectedPaths.size,
            categories = appState.categories,
            avatars = feedPrefs.categoryAvatars,
            sourceFolder = appState.candidateFolder,
            onQuickCreateCategory = { name, parentDir -> vm.quickAddCategory(name, parentDir) },
            onSelectCategory = { cat ->
                showMoveSheet = false
                pendingConfirmCategory = cat
            },
            onDismiss = { showMoveSheet = false },
        )
    }

    pendingConfirmCategory?.let { targetCat ->
        val count = selectedPaths.size
        CorruptMoveConfirmDialog(
            selectedCount = count,
            targetCategory = targetCat,
            onConfirm = {
                val pathsToMove = selectedPaths.toList()
                pendingConfirmCategory = null
                vm.movePathsToCategory(pathsToMove, targetCat.path)
                scanner.removePaths(pathsToMove.toSet())
                selectedPaths = emptySet()
                scope.launch {
                    val res = snackbarHost.showSnackbar(
                        message = context.getString(R.string.corrupt_moved_snackbar, count, targetCat.name),
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Long,
                    )
                    if (res == SnackbarResult.ActionPerformed) {
                        vm.undoLastMove()
                    }
                }
            },
            onDismiss = { pendingConfirmCategory = null },
        )
    }
}
