package com.example.memoapp.ui.screen

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import com.example.memoapp.data.BackgroundWallpaperStorage
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.theme.WallpaperPaletteExtractor
import com.example.memoapp.widget.MemoWidgetRefresher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NoteListScreen(
    viewModel: MemoViewModel,
    snackbarHostState: SnackbarHostState,
    onShowMessage: (String, String?, (() -> Unit)?) -> Unit,
    onOpenNote: (Long, Boolean) -> Unit,
    onRequestNotificationPermission: () -> Unit = {},
    quickActionType: String? = null,
    quickActionSeq: Long = 0L,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val notes by viewModel.notes.collectAsState()
    val allNotesForAi by viewModel.allNotesForAi.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val searchHistory by viewModel.searchHistory.collectAsState()
    val allTags by viewModel.tags.collectAsState()
    val tagsWithCount by viewModel.tagsWithCount.collectAsState()
    val noteCounts by viewModel.noteCounts.collectAsState()
    val selectedFilter by viewModel.selectedFilter.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val layoutMode by viewModel.layoutMode.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val fontScaleMode by viewModel.fontScaleMode.collectAsState()
    val backgroundSettings by viewModel.backgroundSettings.collectAsState()
    val aiSettings by viewModel.aiSettings.collectAsState()
    val workspaceChatMessages by viewModel.workspaceChatMessages.collectAsState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var showSortMenu by rememberSaveable { mutableStateOf(false) }
    var showOverflowMenu by rememberSaveable { mutableStateOf(false) }
    var showTemplateSheet by rememberSaveable { mutableStateOf(false) }
    var showAppearanceDialog by rememberSaveable { mutableStateOf(false) }
    var showAboutDialog by rememberSaveable { mutableStateOf(false) }
    var showAiVoiceSheet by rememberSaveable { mutableStateOf(false) }
    var showAiSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var showAiWorkspaceSheet by rememberSaveable { mutableStateOf(false) }
    var showBatchAiSheet by rememberSaveable { mutableStateOf(false) }
    var showVisionCaptureSheet by rememberSaveable { mutableStateOf(false) }
    var showDrawerTagManager by rememberSaveable { mutableStateOf(false) }
    var handledListQuickActionSeq by rememberSaveable { mutableLongStateOf(0L) }

    LaunchedEffect(quickActionSeq, quickActionType) {
        if (quickActionSeq > handledListQuickActionSeq && quickActionType != null) {
            handledListQuickActionSeq = quickActionSeq
            when (quickActionType) {
                MemoWidgetRefresher.ACTION_QUICK_VOICE_MEMO -> showAiVoiceSheet = true
                MemoWidgetRefresher.ACTION_QUICK_AI_WORKSPACE -> showAiWorkspaceSheet = true
                MemoWidgetRefresher.ACTION_QUICK_VISION_MEMO -> showVisionCaptureSheet = true
            }
        }
    }

    var showBatchTagDialog by rememberSaveable { mutableStateOf(false) }
    var homeCommandText by rememberSaveable { mutableStateOf("") }
    var pendingAiCommand by remember { mutableStateOf<String?>(null) }
    var actionTargetNote by remember { mutableStateOf<NoteWithTags?>(null) }
    var permanentlyDeletingNote by remember { mutableStateOf<NoteWithTags?>(null) }
    var showEmptyTrashDialog by rememberSaveable { mutableStateOf(false) }
    var selectionMode by rememberSaveable(selectedFilter) { mutableStateOf(false) }
    var selectedNoteIds by rememberSaveable(
        selectedFilter,
        stateSaver = Saver<Set<Long>, LongArray>(
            save = { it.toLongArray() },
            restore = { it.toSet() },
        ),
    ) { mutableStateOf(emptySet<Long>()) }
    var showBatchPermanentDeleteDialog by remember { mutableStateOf(false) }
    val isTrashView = selectedFilter.type == NoteFilterType.TRASH

    fun launchHomeAiCommand(raw: String) {
        val clean = raw.trim()
        homeCommandText = ""
        focusManager.clearFocus()
        if (clean.isNotEmpty()) {
            pendingAiCommand = clean
        }
        showAiWorkspaceSheet = true
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupArchive(
                openOutputStream = { context.contentResolver.openOutputStream(uri) },
                onSuccess = { result ->
                    val summary = if (result.exportedImages > 0) {
                        "已导出 ${result.exportedNotes} 篇备忘录（含 ${result.exportedImages} 张图片）"
                    } else {
                        "已导出 ${result.exportedNotes} 篇备忘录"
                    }
                    onShowMessage(summary, null, null)
                },
                onError = { err ->
                    onShowMessage("导出失败：${err.message ?: "无法写入文件"}", null, null)
                },
            )
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importBackupStream(
                openInputStream = { context.contentResolver.openInputStream(uri) },
                wallpaperSaver = { bytes -> BackgroundWallpaperStorage.saveWallpaperBytes(context, bytes) },
                onSuccess = { result ->
                    val summary = buildString {
                        append("已导入 ${result.importedNotes} 篇备忘录")
                        if (result.restoredImages > 0) {
                            append("、恢复 ${result.restoredImages} 张图片")
                        }
                        if (result.restoredAppearanceApplied) {
                            append("，并还原主题壁纸设置")
                        }
                        if (result.skippedDuplicates > 0) {
                            append("，跳过 ${result.skippedDuplicates} 篇重复")
                        }
                    }
                    onShowMessage(summary, null, null)
                },
                onError = { err ->
                    onShowMessage("导入失败：${err.message ?: "备份文件无效"}", null, null)
                },
            )
        }
    }

    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val path = BackgroundWallpaperStorage.importWallpaperFromUri(context, uri)
                    val palette = withContext(Dispatchers.IO) {
                        WallpaperPaletteExtractor.extractPaletteFromFile(path)
                    }
                    path to palette
                }
                    .onSuccess { (path, palette) ->
                        viewModel.setCustomBackgroundPath(
                            path = path,
                            customAccentArgb = palette?.accentArgb,
                            customSecondaryArgb = palette?.secondaryArgb,
                        )
                        onShowMessage("已应用自定义背景与专属配色", null, null)
                    }
                    .onFailure { err ->
                        onShowMessage("设置背景失败：${err.message ?: "无法读取图片"}", null, null)
                    }
            }
        }
    }

    fun launchExportBackup() {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(Date())
        exportBackupLauncher.launch("memo-backup-$stamp.zip")
    }

    fun launchImportBackup() {
        importBackupLauncher.launch(
            arrayOf(
                "application/zip",
                "application/json",
                "application/octet-stream",
                "text/plain",
                "*/*",
            ),
        )
    }

    LaunchedEffect(notes) {
        if (notes.isEmpty()) {
            showBatchPermanentDeleteDialog = false
            showBatchTagDialog = false
            selectionMode = false
            selectedNoteIds = emptySet()
        } else {
            val validIds = notes.map { it.note.id }.toSet()
            val pruned = selectedNoteIds.intersect(validIds)
            if (pruned.isEmpty()) {
                showBatchPermanentDeleteDialog = false
                showBatchTagDialog = false
            }
            if (pruned != selectedNoteIds) {
                selectedNoteIds = pruned
            }
        }
    }

    // 侧边抽屉或批量选择激活时优先响应系统返回键
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }
    BackHandler(enabled = selectionMode && !drawerState.isOpen) {
        selectionMode = false
        selectedNoteIds = emptySet()
    }

    NoteListDialogHost(
        context = context,
        viewModel = viewModel,
        notes = notes,
        allNotesForAi = allNotesForAi,
        allTags = allTags,
        noteCounts = noteCounts,
        themeMode = themeMode,
        fontScaleMode = fontScaleMode,
        backgroundSettings = backgroundSettings,
        aiSettings = aiSettings,
        workspaceChatMessages = workspaceChatMessages,
        actionTargetNote = actionTargetNote,
        permanentlyDeletingNote = permanentlyDeletingNote,
        showEmptyTrashDialog = showEmptyTrashDialog,
        showBatchPermanentDeleteDialog = showBatchPermanentDeleteDialog,
        selectedNoteIds = selectedNoteIds,
        showAppearanceDialog = showAppearanceDialog,
        showAiVoiceSheet = showAiVoiceSheet,
        showAboutDialog = showAboutDialog,
        showAiSettingsDialog = showAiSettingsDialog,
        showAiWorkspaceSheet = showAiWorkspaceSheet,
        pendingAiCommand = pendingAiCommand,
        showBatchAiSheet = showBatchAiSheet,
        showVisionCaptureSheet = showVisionCaptureSheet,
        showDrawerTagManager = showDrawerTagManager,
        showTemplateSheet = showTemplateSheet,
        showBatchTagDialog = showBatchTagDialog,
        onDismissActionTarget = { actionTargetNote = null },
        onStartSelectionForNote = { noteId ->
            selectionMode = true
            selectedNoteIds = setOf(noteId)
        },
        onRequestDeleteNote = { permanentlyDeletingNote = it },
        onDismissSingleDelete = { permanentlyDeletingNote = null },
        onDismissEmptyTrash = { showEmptyTrashDialog = false },
        onDismissBatchDelete = { showBatchPermanentDeleteDialog = false },
        onClearSelection = {
            selectionMode = false
            selectedNoteIds = emptySet()
        },
        onPickCustomWallpaper = { wallpaperPickerLauncher.launch("image/*") },
        onDismissAppearance = { showAppearanceDialog = false },
        onOpenAiSettings = { showAiSettingsDialog = true },
        onDismissAiVoice = { showAiVoiceSheet = false },
        onDismissAbout = { showAboutDialog = false },
        onDismissAiSettings = { showAiSettingsDialog = false },
        onDismissAiWorkspace = { showAiWorkspaceSheet = false },
        onConsumePendingAiCommand = { pendingAiCommand = null },
        onDismissBatchAi = { showBatchAiSheet = false },
        onDismissVisionCapture = { showVisionCaptureSheet = false },
        onDismissDrawerTagManager = { showDrawerTagManager = false },
        onDismissTemplateSheet = { showTemplateSheet = false },
        onDismissBatchTagDialog = { showBatchTagDialog = false },
        onShowMessage = onShowMessage,
        onOpenNote = onOpenNote,
        onRequestNotificationPermission = onRequestNotificationPermission,
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !selectionMode,
        drawerContent = {
            NoteFilterDrawer(
                selectedFilter = selectedFilter,
                noteCounts = noteCounts,
                tagsWithCount = tagsWithCount,
                backgroundSettings = backgroundSettings,
                onSelectFilter = {
                    viewModel.setFilter(it)
                    scope.launch { drawerState.close() }
                },
                onManageTags = {
                    scope.launch { drawerState.close() }
                    showDrawerTagManager = true
                },
                onOpenTemplates = {
                    scope.launch { drawerState.close() }
                    showTemplateSheet = true
                },
                onOpenAppearance = {
                    scope.launch { drawerState.close() }
                    showAppearanceDialog = true
                },
                onOpenWorkspaceAi = {
                    scope.launch { drawerState.close() }
                    showAiWorkspaceSheet = true
                },
                onOpenAiSettings = {
                    scope.launch { drawerState.close() }
                    showAiSettingsDialog = true
                },
                onExportBackup = {
                    scope.launch { drawerState.close() }
                    launchExportBackup()
                },
                onImportBackup = {
                    scope.launch { drawerState.close() }
                    launchImportBackup()
                },
            )
        },
    ) {
        Scaffold(
            topBar = {
                val allSelected = notes.isNotEmpty() && notes.all { it.note.id in selectedNoteIds }
                NoteListTopBar(
                    selectionMode = selectionMode,
                    selectedCount = selectedNoteIds.size,
                    allSelected = allSelected,
                    hasNotes = notes.isNotEmpty(),
                    notesCount = notes.size,
                    filterTitle = selectedFilter.title,
                    query = query,
                    isTrashView = isTrashView,
                    sortOrder = sortOrder,
                    layoutMode = layoutMode,
                    showSortMenu = showSortMenu,
                    showOverflowMenu = showOverflowMenu,
                    onExitSelectionMode = {
                        selectionMode = false
                        selectedNoteIds = emptySet()
                    },
                    onToggleSelectAll = {
                        selectedNoteIds = if (allSelected) {
                            emptySet()
                        } else {
                            notes.map { it.note.id }.toSet()
                        }
                    },
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onOpenAiWorkspace = { showAiWorkspaceSheet = true },
                    onToggleLayoutMode = viewModel::toggleLayoutMode,
                    onShowSortMenuChange = { showSortMenu = it },
                    onSelectSortOrder = viewModel::setSortOrder,
                    onShowOverflowMenuChange = { showOverflowMenu = it },
                    onOpenVisionCapture = { showVisionCaptureSheet = true },
                    onOpenTemplates = { showTemplateSheet = true },
                    onEnterSelectionMode = {
                        selectionMode = true
                        selectedNoteIds = emptySet()
                    },
                    onOpenAppearance = { showAppearanceDialog = true },
                    onOpenAiSettings = { showAiSettingsDialog = true },
                    onExportBackup = ::launchExportBackup,
                    onImportBackup = ::launchImportBackup,
                    onOpenAbout = { showAboutDialog = true },
                )
            },
            bottomBar = {
                if (selectionMode) {
                    val selectedNotes = notes.filter { it.note.id in selectedNoteIds }
                    NoteListSelectionBottomBar(
                        selectedNotes = selectedNotes,
                        selectedFilterType = selectedFilter.type,
                        isTrashView = isTrashView,
                        onRestoreSelected = { targetIds ->
                            selectionMode = false
                            selectedNoteIds = emptySet()
                            viewModel.restoreNotes(targetIds) { count ->
                                if (count > 0) {
                                    onShowMessage("已恢复 $count 篇备忘录", null, null)
                                }
                            }
                        },
                        onRequestBatchPermanentDelete = { showBatchPermanentDeleteDialog = true },
                        onTogglePinSelected = { targetIds, nextPinned ->
                            selectionMode = false
                            selectedNoteIds = emptySet()
                            viewModel.setPinnedBatch(targetIds, nextPinned) { count ->
                                if (count > 0) {
                                    onShowMessage(
                                        if (nextPinned) "已置顶 $count 篇" else "已取消置顶 $count 篇",
                                        null,
                                        null,
                                    )
                                }
                            }
                        },
                        onOpenBatchTag = { showBatchTagDialog = true },
                        onToggleArchiveSelected = { targetIds, nextArchived ->
                            selectionMode = false
                            selectedNoteIds = emptySet()
                            viewModel.setArchivedBatch(targetIds, nextArchived) { count ->
                                if (count > 0) {
                                    if (nextArchived) {
                                        onShowMessage("已归档 $count 篇", "撤销") {
                                            viewModel.setArchivedBatch(targetIds, archived = false)
                                        }
                                    } else {
                                        onShowMessage("已取消归档 $count 篇", null, null)
                                    }
                                }
                            }
                        },
                        onOpenBatchAi = { showBatchAiSheet = true },
                        onTrashSelected = { targetIds ->
                            selectionMode = false
                            selectedNoteIds = emptySet()
                            viewModel.moveNotesToTrash(targetIds) { count ->
                                if (count > 0) {
                                    onShowMessage("已将 $count 篇移入最近删除", "撤销") {
                                        viewModel.restoreNotes(targetIds)
                                    }
                                }
                            }
                        },
                    )
                } else {
                    HomeAiCommandBar(
                        commandText = homeCommandText,
                        onCommandTextChange = { homeCommandText = it },
                        onOpenAiWorkspace = { showAiWorkspaceSheet = true },
                        onSendCommand = ::launchHomeAiCommand,
                    )
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (!isTrashView && !selectionMode && !isImeVisible) {
                    NoteListFloatingActionButtons(
                        onOpenVoiceAi = { showAiVoiceSheet = true },
                        onCreateNote = { viewModel.createNote { noteId -> onOpenNote(noteId, true) } },
                    )
                }
            },
            containerColor = Color.Transparent,
        ) { padding ->
            NoteListFeedContent(
                notes = notes,
                query = query,
                searchHistory = searchHistory,
                selectedFilter = selectedFilter,
                layoutMode = layoutMode,
                selectionMode = selectionMode,
                selectedNoteIds = selectedNoteIds,
                isTrashView = isTrashView,
                trashCount = noteCounts.trashCount,
                contentPadding = padding,
                onQueryChange = viewModel::setSearchQuery,
                onSearchSubmit = {
                    viewModel.recordSearchQuery(query)
                    focusManager.clearFocus()
                },
                onSelectSearchHistory = { item ->
                    viewModel.setSearchQuery(item)
                    viewModel.recordSearchQuery(item)
                },
                onRemoveSearchHistory = viewModel::removeSearchHistoryItem,
                onClearSearchHistory = viewModel::clearSearchHistory,
                onRequestEmptyTrash = { showEmptyTrashDialog = true },
                onAskAiWithQuery = { currentQuery ->
                    viewModel.setSearchQuery("")
                    launchHomeAiCommand(currentQuery)
                },
                onCreateNote = { viewModel.createNote { onOpenNote(it, true) } },
                onResetFilterOrQuery = {
                    if (query.isNotBlank()) viewModel.setSearchQuery("")
                    else viewModel.setFilter(NoteFilter.All)
                },
                onToggleNoteSelection = { noteId ->
                    selectedNoteIds = if (noteId in selectedNoteIds) {
                        selectedNoteIds - noteId
                    } else {
                        selectedNoteIds + noteId
                    }
                },
                onOpenNoteFromList = { noteId ->
                    if (query.isNotBlank()) {
                        viewModel.recordSearchQuery(query)
                    }
                    onOpenNote(noteId, false)
                },
                onShowNoteActions = { actionTargetNote = it },
            )
        }
    }
}
