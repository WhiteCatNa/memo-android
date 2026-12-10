package com.example.memoapp.ui.screen

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.BackgroundWallpaperStorage
import com.example.memoapp.data.NoteCounts
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteLayoutMode
import com.example.memoapp.data.NoteSortOrder
import com.example.memoapp.data.NoteTemplates
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TagWithCount
import com.example.memoapp.ui.MemoViewModel
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.text.style.TextAlign
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoDialogShape
import com.example.memoapp.ui.components.MemoPillShape
import com.example.memoapp.ui.components.MinimalSearchBar
import com.example.memoapp.ui.components.NoteRow
import com.example.memoapp.ui.components.drawableResOrNull
import com.example.memoapp.ui.dialogs.AiBatchSheet
import com.example.memoapp.ui.dialogs.AiSettingsDialog
import com.example.memoapp.ui.dialogs.AiVoiceMemoSheet
import com.example.memoapp.ui.dialogs.AiWorkspaceSheet
import com.example.memoapp.ui.dialogs.BatchTagDialog
import com.example.memoapp.ui.dialogs.AboutDialog
import com.example.memoapp.ui.dialogs.AppearanceDialog
import com.example.memoapp.ui.dialogs.TagManagerDialog
import com.example.memoapp.ui.dialogs.VisionCaptureMemoSheet
import com.example.memoapp.ui.theme.LocalAnimeStyle
import com.example.memoapp.ui.theme.LocalHasAppBackground
import com.example.memoapp.ui.theme.WallpaperPaletteExtractor
import com.example.memoapp.widget.MemoWidgetRefresher
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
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
    val allActiveNotes by viewModel.allActiveNotes.collectAsState()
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
    val hasAppBackground = LocalHasAppBackground.current
    val animeStyle = LocalAnimeStyle.current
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

    fun launchHomeAiCommand(raw: String) {
        val clean = raw.trim()
        homeCommandText = ""
        focusManager.clearFocus()
        if (clean.isNotEmpty()) {
            pendingAiCommand = clean
        }
        showAiWorkspaceSheet = true
    }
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
                    val palette = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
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

    actionTargetNote?.let { target ->
        val note = target.note
        ModalBottomSheet(
            onDismissRequest = { actionTargetNote = null },
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 20.dp, bottom = 16.dp),
            ) {
                Text(
                    text = note.title.ifBlank { "无标题备忘录" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                if (note.isTrashed) {
                    BottomSheetActionRow(
                        icon = Icons.Outlined.Restore,
                        label = "恢复备忘录",
                        onClick = {
                            actionTargetNote = null
                            viewModel.restoreNote(note.id) {
                                onShowMessage("已恢复备忘录", null, null)
                            }
                        },
                    )
                    BottomSheetActionRow(
                        icon = Icons.Outlined.Visibility,
                        label = "查看内容",
                        onClick = {
                            actionTargetNote = null
                            onOpenNote(note.id, false)
                        },
                    )
                    BottomSheetActionRow(
                        icon = Icons.Outlined.SelectAll,
                        label = "批量选择",
                        onClick = {
                            actionTargetNote = null
                            selectionMode = true
                            selectedNoteIds = setOf(note.id)
                        },
                    )
                    BottomSheetActionRow(
                        icon = Icons.Outlined.DeleteForever,
                        label = "永久删除",
                        isDestructive = true,
                        onClick = {
                            actionTargetNote = null
                            permanentlyDeletingNote = target
                        },
                    )
                } else {
                    BottomSheetActionRow(
                        icon = Icons.Outlined.PushPin,
                        label = if (note.isPinned) "取消置顶" else "置顶备忘录",
                        onClick = {
                            actionTargetNote = null
                            val nextPinned = !note.isPinned
                            viewModel.setPinned(note.id, nextPinned)
                            onShowMessage(if (nextPinned) "已置顶" else "已取消置顶", null, null)
                        },
                    )
                    BottomSheetActionRow(
                        icon = Icons.Outlined.ContentCopy,
                        label = "复制一份",
                        onClick = {
                            actionTargetNote = null
                            viewModel.duplicateNote(note.id) {
                                onShowMessage("已创建副本", null, null)
                            }
                        },
                    )
                    BottomSheetActionRow(
                        icon = if (note.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                        label = if (note.isArchived) "取消归档" else "移入归档",
                        onClick = {
                            actionTargetNote = null
                            val nextArchived = !note.isArchived
                            viewModel.setArchived(note.id, nextArchived)
                            if (nextArchived) {
                                onShowMessage("已移入归档", "撤销") {
                                    viewModel.setArchived(note.id, archived = false)
                                }
                            } else {
                                onShowMessage("已取消归档", null, null)
                            }
                        },
                    )
                    BottomSheetActionRow(
                        icon = Icons.Outlined.SelectAll,
                        label = "批量选择",
                        onClick = {
                            actionTargetNote = null
                            selectionMode = true
                            selectedNoteIds = setOf(note.id)
                        },
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                    BottomSheetActionRow(
                        icon = Icons.Outlined.DeleteOutline,
                        label = "移入最近删除",
                        isDestructive = true,
                        onClick = {
                            actionTargetNote = null
                            viewModel.moveNoteToTrash(note.id) {
                                onShowMessage("已移入最近删除", "撤销") {
                                    viewModel.restoreNote(note.id)
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    permanentlyDeletingNote?.let { target ->
        AlertDialog(
            onDismissRequest = { permanentlyDeletingNote = null },
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("永久删除备忘录") },
            text = {
                Text(
                    text = "将彻底删除“${target.note.title.ifBlank { "无标题备忘录" }}”及其关联图片，无法恢复。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        permanentlyDeletingNote = null
                        viewModel.deleteNote(target.note.id) {
                            onShowMessage("已永久删除", null, null)
                        }
                    },
                ) {
                    Text("永久删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { permanentlyDeletingNote = null }) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    if (showEmptyTrashDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashDialog = false },
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("清空最近删除") },
            text = {
                Text(
                    text = "将永久清除回收站中的全部 ${noteCounts.trashCount} 篇备忘录及关联图片，无法恢复。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEmptyTrashDialog = false
                        viewModel.emptyTrash { removed ->
                            if (removed > 0) {
                                onShowMessage("已清空 $removed 篇备忘录", null, null)
                            }
                        }
                    },
                ) {
                    Text("全部清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashDialog = false }) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    if (showBatchPermanentDeleteDialog && selectedNoteIds.isNotEmpty()) {
        val targetIds = selectedNoteIds.toList()
        AlertDialog(
            onDismissRequest = { showBatchPermanentDeleteDialog = false },
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("永久删除所选备忘录") },
            text = {
                Text(
                    text = "将彻底删除已选中的 ${targetIds.size} 篇备忘录及关联图片，无法恢复。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatchPermanentDeleteDialog = false
                        selectionMode = false
                        selectedNoteIds = emptySet()
                        viewModel.deleteNotesPermanently(targetIds) { count ->
                            if (count > 0) {
                                onShowMessage("已永久删除 $count 篇备忘录", null, null)
                            }
                        }
                    },
                ) {
                    Text("永久删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchPermanentDeleteDialog = false }) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    if (showAppearanceDialog) {
        AppearanceDialog(
            themeMode = themeMode,
            fontScaleMode = fontScaleMode,
            backgroundSettings = backgroundSettings,
            onSelectThemeMode = viewModel::setThemeMode,
            onSelectFontScaleMode = viewModel::setFontScaleMode,
            onSelectBackgroundPreset = viewModel::setBackgroundPreset,
            onPickCustomWallpaper = { wallpaperPickerLauncher.launch("image/*") },
            onChangeScrimAlpha = viewModel::setBackgroundScrimAlpha,
            onToggleAnimeAccent = viewModel::setAnimeAccentEnabled,
            onInspectStorageStats = viewModel::inspectImageStorageStats,
            onOptimizeStorage = { onDone, onErr ->
                viewModel.optimizeImageStorage(
                    onCompleted = { res ->
                        if (res.compressedCount > 0) {
                            val savedMb = String.format(Locale.getDefault(), "%.1f", res.bytesSaved / (1024f * 1024f))
                            onShowMessage("已无损压缩 ${res.compressedCount} 张大图，释放 $savedMb MB", null, null)
                        } else {
                            onShowMessage("全部图片均已在合理体积内", null, null)
                        }
                        onDone(res)
                    },
                    onError = onErr,
                )
            },
            onDismiss = { showAppearanceDialog = false },
        )
    }

    if (showAiVoiceSheet) {
        AiVoiceMemoSheet(
            aiSettings = aiSettings,
            onOpenSettings = { showAiSettingsDialog = true },
            onTranscribeAudio = viewModel::transcribeVoiceAudio,
            onGenerateDraft = viewModel::generateAiMemoDraft,
            onConfirmSave = { draft ->
                if (draft.reminderAt != null) {
                    onRequestNotificationPermission()
                }
                showAiVoiceSheet = false
                viewModel.saveAiMemoDraft(draft) { noteId ->
                    onShowMessage("已通过 AI 创建备忘录", null, null)
                    onOpenNote(noteId, false)
                }
            },
            onDismiss = { showAiVoiceSheet = false },
        )
    }

    if (showAboutDialog) {
        AboutDialog(
            onDismiss = { showAboutDialog = false },
        )
    }

    if (showAiSettingsDialog) {
        AiSettingsDialog(
            initialSettings = aiSettings,
            onDismiss = { showAiSettingsDialog = false },
            onSave = { updated ->
                viewModel.updateAiSettings(updated)
                showAiSettingsDialog = false
                onShowMessage("已保存 AI 设置", null, null)
            },
            onTestConnection = { candidate, onSuccess, onError ->
                viewModel.testDeepSeekConnection(candidate, onSuccess, onError)
            },
        )
    }

    if (showAiWorkspaceSheet) {
        AiWorkspaceSheet(
            aiSettings = aiSettings,
            allNotes = allNotesForAi,
            onOpenSettings = { showAiSettingsDialog = true },
            onAskWorkspace = { q, focusedIds, onStream, onSuccess, onError ->
                viewModel.askWorkspaceAi(
                    question = q,
                    focusedNoteIds = focusedIds,
                    onStreamUpdate = onStream,
                    onSuccess = onSuccess,
                    onError = onError,
                )
            },
            onGenerateDailyBrief = viewModel::generateDailyBriefAi,
            onSaveDraft = { draft ->
                showAiWorkspaceSheet = false
                viewModel.saveAiMemoDraft(draft) { noteId ->
                    onShowMessage("已保存 AI 生成的备忘录", null, null)
                    onOpenNote(noteId, false)
                }
            },
            onOpenNote = { noteId ->
                showAiWorkspaceSheet = false
                onOpenNote(noteId, false)
            },
            onDismiss = { showAiWorkspaceSheet = false },
            chatMessages = workspaceChatMessages,
            onClearHistory = viewModel::clearWorkspaceChatHistory,
            onExecuteActions = { msgId, actions, onDone, onErr ->
                viewModel.executeWorkspaceAiActions(
                    messageId = msgId,
                    actions = actions,
                    onCompleted = { res ->
                        onShowMessage("已执行 ${res.appliedCount} 项 AI 操作", null, null)
                        onDone(res)
                    },
                    onError = onErr,
                )
            },
            onUndoActions = { msgId, onDone, onErr ->
                viewModel.undoWorkspaceAiActions(
                    messageId = msgId,
                    onCompleted = { reverted ->
                        onShowMessage("已撤销本轮 AI 对 $reverted 篇笔记的改动", null, null)
                        onDone(reverted)
                    },
                    onError = onErr,
                )
            },
            onToggleAutoSpeak = {
                viewModel.updateAiSettings(aiSettings.copy(ttsAutoSpeak = !aiSettings.ttsAutoSpeak))
            },
            onToggleAutoExecute = { enabled ->
                viewModel.updateAiSettings(aiSettings.copy(aiAutoExecuteActions = enabled))
            },
            initialPromptToSend = pendingAiCommand,
            onInitialPromptConsumed = { pendingAiCommand = null },
            onTranscribeAudio = viewModel::transcribeVoiceAudio,
        )
    }

    if (showBatchAiSheet) {
        val selectedList = notes.filter { it.note.id in selectedNoteIds }
        val targetIds = selectedList.map { it.note.id }
        AiBatchSheet(
            aiSettings = aiSettings,
            selectedNotes = selectedList,
            onOpenSettings = { showAiSettingsDialog = true },
            onSummarizeBatch = { onSuccess, onError ->
                viewModel.summarizeNotesBatchAi(targetIds, onSuccess, onError)
            },
            onSuggestTagsBatch = { onSuccess, onError ->
                viewModel.suggestBatchTagsAi(targetIds, onSuccess, onError)
            },
            onSaveSummaryDraft = { draft ->
                showBatchAiSheet = false
                selectionMode = false
                selectedNoteIds = emptySet()
                viewModel.saveAiMemoDraft(draft) { noteId ->
                    onShowMessage("已创建多篇 AI 汇总备忘录", null, null)
                    onOpenNote(noteId, false)
                }
            },
            onApplyBatchTags = { suggestions ->
                showBatchAiSheet = false
                selectionMode = false
                selectedNoteIds = emptySet()
                viewModel.applyBatchTagSuggestions(suggestions) { affected ->
                    onShowMessage(
                        if (affected > 0) "已为 $affected 篇备忘录应用 AI 标签" else "所选笔记已包含全部推荐标签",
                        null,
                        null,
                    )
                }
            },
            onDismiss = { showBatchAiSheet = false },
        )
    }

    if (showVisionCaptureSheet) {
        VisionCaptureMemoSheet(
            aiSettings = aiSettings,
            onOpenSettings = { showAiSettingsDialog = true },
            onExtractDraft = { uri, hint, onOk, onErr ->
                viewModel.extractMemoDraftFromImageUri(
                    context = context,
                    imageUri = uri,
                    hint = hint,
                    onSuccess = onOk,
                    onError = onErr,
                )
            },
            onSaveDraft = { draft, attachUri ->
                showVisionCaptureSheet = false
                viewModel.saveVisionMemoDraft(draft, attachUri) { noteId ->
                    onShowMessage("已从图片生成并保存备忘录", null, null)
                    onOpenNote(noteId, false)
                }
            },
            onDismiss = { showVisionCaptureSheet = false },
        )
    }

    if (showDrawerTagManager) {
        TagManagerDialog(
            allTags = allTags,
            selectedTags = emptyList(),
            manageOnly = true,
            onDismiss = { showDrawerTagManager = false },
            onApply = { showDrawerTagManager = false },
            onCreateTag = viewModel::createTag,
            onUpdateTag = viewModel::updateTag,
            onDeleteTag = viewModel::deleteTag,
        )
    }

    if (showTemplateSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTemplateSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 20.dp, bottom = 18.dp),
            ) {
                Text(
                    text = "从模板新建",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                NoteTemplates.builtIn.forEach { template ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showTemplateSheet = false
                                viewModel.createNoteFromTemplate(template) { noteId ->
                                    onOpenNote(noteId, false)
                                }
                            }
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = template.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = template.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showBatchTagDialog && selectedNoteIds.isNotEmpty()) {
        val targetIds = selectedNoteIds.toList()
        BatchTagDialog(
            allTags = allTags,
            noteCount = targetIds.size,
            onDismiss = { showBatchTagDialog = false },
            onSelectTag = { tag ->
                showBatchTagDialog = false
                selectionMode = false
                selectedNoteIds = emptySet()
                viewModel.addTagToNotesBatch(targetIds, tag.id) { count ->
                    if (count > 0) {
                        onShowMessage("已为 $count 篇添加标签“${tag.name}”", null, null)
                    }
                }
            },
            onCreateAndApply = { name ->
                showBatchTagDialog = false
                selectionMode = false
                selectedNoteIds = emptySet()
                viewModel.createTag(name) { tagId ->
                    viewModel.addTagToNotesBatch(targetIds, tagId) { count ->
                        if (count > 0) {
                            onShowMessage("已新建并添加标签“$name”至 $count 篇", null, null)
                        }
                    }
                }
            },
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !selectionMode,
        drawerContent = {
            MemoDrawer(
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
                val barColor by animateColorAsState(
                    targetValue = when {
                        selectionMode -> MaterialTheme.colorScheme.secondaryContainer
                        hasAppBackground -> MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
                        else -> MaterialTheme.colorScheme.surface
                    },
                    label = "Selection bar",
                )
                if (selectionMode) {
                    val allSelected = notes.isNotEmpty() && notes.all { it.note.id in selectedNoteIds }
                    TopAppBar(
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    selectionMode = false
                                    selectedNoteIds = emptySet()
                                },
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "退出批量选择")
                            }
                        },
                        title = {
                            Text(
                                text = "已选 ${selectedNoteIds.size} 篇",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Medium,
                            )
                        },
                        actions = {
                            TextButton(
                                onClick = {
                                    selectedNoteIds = if (allSelected) {
                                        emptySet()
                                    } else {
                                        notes.map { it.note.id }.toSet()
                                    }
                                },
                            ) {
                                Text(if (allSelected) "取消全选" else "全选")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = barColor,
                            scrolledContainerColor = barColor,
                        ),
                    )
                } else {
                    val topTitle = selectedFilter.title
                    val subtitle = when {
                        query.isNotBlank() -> "搜索结果 · ${notes.size} 篇"
                        isTrashView -> "${notes.size} 篇待清理"
                        else -> "${notes.size} 篇 · ${sortOrder.label}"
                    }

                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Outlined.Menu, contentDescription = "打开分类")
                            }
                        },
                        title = {
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = topTitle,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (animeStyle.enabled) {
                                        Icon(
                                            imageVector = Icons.Outlined.AutoAwesome,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Text(
                                    text = subtitle,
                                    modifier = if (query.isNotBlank()) {
                                        Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MemoPillShape)
                                            .padding(horizontal = 8.dp, vertical = 1.dp)
                                    } else Modifier,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { showAiWorkspaceSheet = true },
                                modifier = Modifier.testTag("list_ai_workspace_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = "AI 全局助手",
                                )
                            }
                            IconButton(onClick = viewModel::toggleLayoutMode) {
                                Icon(
                                    imageVector = if (layoutMode == NoteLayoutMode.LIST) {
                                        Icons.Outlined.GridView
                                    } else {
                                        Icons.Outlined.ViewAgenda
                                    },
                                    contentDescription = if (layoutMode == NoteLayoutMode.LIST) {
                                        "切换双列卡片"
                                    } else {
                                        "切换单列列表"
                                    },
                                )
                            }
                            if (!isTrashView) {
                                Box {
                                    IconButton(onClick = { showSortMenu = true }) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Sort,
                                            contentDescription = "切换排序方式",
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showSortMenu,
                                        onDismissRequest = { showSortMenu = false },
                                        containerColor = MaterialTheme.colorScheme.surface,
                                    ) {
                                        NoteSortOrder.entries.forEach { option ->
                                            DropdownMenuItem(
                                                text = { Text(option.label) },
                                                trailingIcon = {
                                                    if (option == sortOrder) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.Check,
                                                            contentDescription = "当前排序",
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    showSortMenu = false
                                                    viewModel.setSortOrder(option)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Icon(Icons.Outlined.MoreVert, contentDescription = "更多选项")
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false },
                                    containerColor = MaterialTheme.colorScheme.surface,
                                ) {
                                    if (!isTrashView) {
                                        DropdownMenuItem(
                                            text = { Text("拍照 / 相册识图建笔记") },
                                            leadingIcon = {
                                                Icon(Icons.Outlined.CameraAlt, contentDescription = null)
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                showVisionCaptureSheet = true
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("从模板新建") },
                                            leadingIcon = {
                                                Icon(Icons.Outlined.Description, contentDescription = null)
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                showTemplateSheet = true
                                            },
                                        )
                                    }
                                    if (notes.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("批量选择") },
                                            leadingIcon = {
                                                Icon(Icons.Outlined.SelectAll, contentDescription = null)
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                selectionMode = true
                                                selectedNoteIds = emptySet()
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("外观与背景") },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.Palette, contentDescription = null)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            showAppearanceDialog = true
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("AI 语音与 DeepSeek 设置") },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            showAiSettingsDialog = true
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("导出完整备份 (.zip)") },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.FileUpload, contentDescription = null)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            launchExportBackup()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("导入本地备份") },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.FileDownload, contentDescription = null)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            launchImportBackup()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("关于白猫手帐") },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.Info, contentDescription = null)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            showAboutDialog = true
                                        },
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = barColor,
                            scrolledContainerColor = barColor,
                        ),
                    )
                }
            },
            bottomBar = {
                if (selectionMode) {
                    val selectedNotes = notes.filter { it.note.id in selectedNoteIds }
                    val targetIds = selectedNotes.map { it.note.id }
                    val hasSelection = targetIds.isNotEmpty()
                    val allPinned = hasSelection && selectedNotes.all { it.note.isPinned }
                    val allArchived = hasSelection && selectedNotes.all { it.note.isArchived }
                    val unarchiveAction = selectedFilter.type == NoteFilterType.ARCHIVED || allArchived

                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isTrashView) {
                                SelectionBarAction(
                                    icon = Icons.Outlined.Restore,
                                    label = "恢复",
                                    enabled = hasSelection,
                                    onClick = {
                                        selectionMode = false
                                        selectedNoteIds = emptySet()
                                        viewModel.restoreNotes(targetIds) { count ->
                                            if (count > 0) {
                                                onShowMessage("已恢复 $count 篇备忘录", null, null)
                                            }
                                        }
                                    },
                                )
                                SelectionBarAction(
                                    icon = Icons.Outlined.DeleteForever,
                                    label = "永久删除",
                                    enabled = hasSelection,
                                    isDestructive = true,
                                    onClick = { showBatchPermanentDeleteDialog = true },
                                )
                            } else {
                                SelectionBarAction(
                                    icon = Icons.Outlined.PushPin,
                                    label = if (allPinned) "取消置顶" else "置顶",
                                    enabled = hasSelection,
                                    onClick = {
                                        val nextPinned = !allPinned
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
                                )
                                SelectionBarAction(
                                    icon = Icons.Outlined.Tag,
                                    label = "标签",
                                    enabled = hasSelection,
                                    onClick = { showBatchTagDialog = true },
                                )
                                SelectionBarAction(
                                    icon = if (unarchiveAction) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                    label = if (unarchiveAction) "取消归档" else "归档",
                                    enabled = hasSelection,
                                    onClick = {
                                        val nextArchived = !unarchiveAction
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
                                )
                                SelectionBarAction(
                                    icon = Icons.Outlined.AutoAwesome,
                                    label = "AI",
                                    enabled = hasSelection,
                                    onClick = { showBatchAiSheet = true },
                                )
                                SelectionBarAction(
                                    icon = Icons.Outlined.DeleteOutline,
                                    label = "删除",
                                    enabled = hasSelection,
                                    isDestructive = true,
                                    onClick = {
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
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (hasAppBackground) {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            )
                            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
                    ) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            IconButton(
                                onClick = { showAiWorkspaceSheet = true },
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = "打开 AI 对话与操作",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(24.dp),
                                color = if (animeStyle.enabled) {
                                    MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (animeStyle.enabled) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 40.dp)
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (homeCommandText.isEmpty()) {
                                        Text(
                                            text = "输入指令，操作所有笔记…",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = homeCommandText,
                                        onValueChange = { homeCommandText = it },
                                        singleLine = false,
                                        maxLines = 3,
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                        keyboardActions = KeyboardActions(
                                            onSend = {
                                                if (homeCommandText.isNotBlank()) {
                                                    launchHomeAiCommand(homeCommandText)
                                                }
                                            },
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 22.dp)
                                            .testTag("home_ai_command_input"),
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    if (homeCommandText.isNotBlank()) {
                                        launchHomeAiCommand(homeCommandText)
                                    }
                                },
                                enabled = homeCommandText.isNotBlank(),
                                modifier = Modifier.testTag("home_ai_command_send_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Send,
                                    contentDescription = "发送 AI 指令",
                                    tint = if (homeCommandText.isNotBlank()) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (!isTrashView && !selectionMode && !isImeVisible) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FloatingActionButton(
                            onClick = { showAiVoiceSheet = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("voice_ai_fab"),
                            shape = CircleShape,
                            containerColor = if (animeStyle.enabled) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                            contentColor = if (animeStyle.enabled) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            elevation = FloatingActionButtonDefaults.elevation(
                                defaultElevation = 2.dp,
                                pressedElevation = 4.dp,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Mic,
                                contentDescription = "AI 语音速记",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        if (animeStyle.enabled) {
                            Surface(
                                onClick = { viewModel.createNote { noteId -> onOpenNote(noteId, true) } },
                                shape = CircleShape,
                                shadowElevation = 6.dp,
                                color = Color.Transparent,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(animeStyle.gradientStart, animeStyle.gradientEnd),
                                            ),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "新建",
                                        tint = Color.White,
                                    )
                                }
                            }
                        } else {
                            FloatingActionButton(
                                onClick = { viewModel.createNote { noteId -> onOpenNote(noteId, true) } },
                                shape = CircleShape,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                elevation = FloatingActionButtonDefaults.elevation(
                                    defaultElevation = 2.dp,
                                    pressedElevation = 4.dp,
                                ),
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = "新建")
                            }
                        }
                    }
                }
            },
            containerColor = Color.Transparent,
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(4.dp))
                MinimalSearchBar(
                    query = query,
                    onQueryChange = viewModel::setSearchQuery,
                    onSearchSubmit = {
                        viewModel.recordSearchQuery(query)
                        focusManager.clearFocus()
                    },
                )

                if (!selectionMode && !isTrashView && query.isBlank() && searchHistory.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    SearchHistoryRow(
                        history = searchHistory,
                        onSelect = { item ->
                            viewModel.setSearchQuery(item)
                            viewModel.recordSearchQuery(item)
                        },
                        onRemove = viewModel::removeSearchHistoryItem,
                        onClearAll = viewModel::clearSearchHistory,
                    )
                }

                if (isTrashView) {
                    Spacer(Modifier.height(10.dp))
                    TrashInfoBanner(
                        hasItems = noteCounts.trashCount > 0,
                        onEmptyTrash = { showEmptyTrashDialog = true },
                    )
                }

                Spacer(Modifier.height(8.dp))

                fun toggleNoteSelection(noteId: Long) {
                    selectedNoteIds = if (noteId in selectedNoteIds) {
                        selectedNoteIds - noteId
                    } else {
                        selectedNoteIds + noteId
                    }
                }

                fun openNoteFromList(noteId: Long) {
                    if (query.isNotBlank()) {
                        viewModel.recordSearchQuery(query)
                    }
                    onOpenNote(noteId, false)
                }

                if (notes.isEmpty()) {
                    ListEmptyState(
                        filter = selectedFilter,
                        hasQuery = query.isNotBlank(),
                        queryText = query,
                        onAskAiWithQuery = {
                            val currentQuery = query
                            viewModel.setSearchQuery("")
                            launchHomeAiCommand(currentQuery)
                        },
                        onCreate = { viewModel.createNote { onOpenNote(it, true) } },
                        onReset = {
                            if (query.isNotBlank()) viewModel.setSearchQuery("")
                            else viewModel.setFilter(NoteFilter.All)
                        },
                    )
                } else if (layoutMode == NoteLayoutMode.LIST) {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 156.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(notes, key = { it.note.id }) { note ->
                            NoteRow(
                                noteWithTags = note,
                                compact = false,
                                highlightQuery = query,
                                selectionMode = selectionMode,
                                selected = note.note.id in selectedNoteIds,
                                onClick = {
                                    when {
                                        selectionMode -> toggleNoteSelection(note.note.id)
                                        note.note.isTrashed -> actionTargetNote = note
                                        else -> openNoteFromList(note.note.id)
                                    }
                                },
                                onLongClick = {
                                    if (selectionMode) {
                                        toggleNoteSelection(note.note.id)
                                    } else {
                                        actionTargetNote = note
                                    }
                                },
                            )
                        }
                    }
                } else {
                    LazyVerticalStaggeredGrid(
                        columns = StaggeredGridCells.Fixed(2),
                        verticalItemSpacing = 10.dp,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 156.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(notes, key = { it.note.id }) { note ->
                            NoteRow(
                                noteWithTags = note,
                                compact = true,
                                highlightQuery = query,
                                selectionMode = selectionMode,
                                selected = note.note.id in selectedNoteIds,
                                onClick = {
                                    when {
                                        selectionMode -> toggleNoteSelection(note.note.id)
                                        note.note.isTrashed -> actionTargetNote = note
                                        else -> openNoteFromList(note.note.id)
                                    }
                                },
                                onLongClick = {
                                    if (selectionMode) {
                                        toggleNoteSelection(note.note.id)
                                    } else {
                                        actionTargetNote = note
                                    }
                                },
                            )
                        }
                        item(span = StaggeredGridItemSpan.FullLine) {
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListEmptyState(
    filter: NoteFilter,
    hasQuery: Boolean,
    queryText: String = "",
    onAskAiWithQuery: (() -> Unit)? = null,
    onCreate: () -> Unit,
    onReset: () -> Unit,
) {
    val (icon, title, hint) = when {
        hasQuery -> Triple(Icons.Outlined.Search, "未找到相关备忘录", "试试更短的关键词，或清除搜索。")
        else -> when (filter.type) {
            NoteFilterType.ALL -> Triple(Icons.Outlined.Description, "写下第一篇备忘录", "可以从一句话开始。")
            NoteFilterType.PINNED -> Triple(Icons.Outlined.PushPin, "暂无置顶备忘录", "将常用备忘录置顶，即可在这里找到。")
            NoteFilterType.REMINDERS -> Triple(Icons.Outlined.NotificationsNone, "暂无提醒", "为备忘录设置提醒后，可在这里查看。")
            NoteFilterType.UNTAGGED -> Triple(Icons.Outlined.FolderOpen, "暂无未分类备忘录", "还未添加标签的备忘录会出现在这里。")
            NoteFilterType.ARCHIVED -> Triple(Icons.Outlined.Archive, "归档为空", "归档后的备忘录会收在这里。")
            NoteFilterType.TRASH -> Triple(Icons.Outlined.DeleteOutline, "最近删除为空", "删除的备忘录会暂存于此。")
            NoteFilterType.TAG -> Triple(Icons.Outlined.Tag, "标签下暂无备忘录", "给备忘录添加此标签后，即可在这里查看。")
        }
    }
    val create = !hasQuery && filter.type == NoteFilterType.ALL
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 156.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Icon(icon, null, Modifier.padding(14.dp).size(26.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(hint, modifier = Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (hasQuery && queryText.isNotBlank() && onAskAiWithQuery != null) {
            FilledTonalButton(
                onClick = onAskAiWithQuery,
                modifier = Modifier.padding(top = 6.dp),
            ) {
                Text("交给 AI 执行「${queryText.trim().take(16)}」")
            }
        }
        TextButton(onClick = if (create) onCreate else onReset) {
            Text(
                when {
                    create -> "新建备忘录"
                    hasQuery -> "清除搜索"
                    else -> "查看全部备忘录"
                },
            )
        }
    }
}

@Composable
private fun TrashInfoBanner(
    hasItems: Boolean,
    onEmptyTrash: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "此处的备忘录可随时恢复，也可永久清除",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (hasItems) {
                TextButton(onClick = onEmptyTrash) {
                    Text(
                        text = "清空",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomSheetActionRow(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val contentColor = if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = contentColor,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
        )
    }
}

@Composable
private fun SearchHistoryRow(
    history: List<String>,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.History,
            contentDescription = "最近搜索",
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        history.forEach { term ->
            Surface(
                shape = MemoPillShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable { onSelect(term) }
                            .padding(start = 12.dp, end = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = term,
                            modifier = Modifier.widthIn(max = 144.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = { onRemove(term) },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "删除历史词 $term",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        TextButton(onClick = onClearAll) {
            Text(
                text = "清空",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SelectionBarAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        isDestructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(20.dp),
            tint = contentColor,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
        )
    }
}

@Composable
private fun MemoDrawer(
    selectedFilter: NoteFilter,
    noteCounts: NoteCounts,
    tagsWithCount: List<TagWithCount>,
    backgroundSettings: BackgroundSettings = BackgroundSettings(preset = BackgroundPreset.DEFAULT),
    onSelectFilter: (NoteFilter) -> Unit,
    onManageTags: () -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenWorkspaceAi: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val drawerBannerRes = backgroundSettings.preset.drawableResOrNull()
            if (backgroundSettings.hasActiveWallpaper && drawerBannerRes != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .clip(MemoCardShape),
                ) {
                    Image(
                        painter = painterResource(id = drawerBannerRes),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.45f),
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "白猫手帐 · ${backgroundSettings.preset.label}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                        )
                        Text(
                            text = "共 ${noteCounts.allCount} 篇在册记录",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "备忘录",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "共 ${noteCounts.allCount} 篇在册记录",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            DrawerSectionTitle("分类")
            DrawerItem(
                label = "全部",
                icon = Icons.AutoMirrored.Outlined.Notes,
                count = noteCounts.allCount,
                selected = selectedFilter.type == NoteFilterType.ALL,
            ) {
                onSelectFilter(NoteFilter.All)
            }
            DrawerItem(
                label = "已置顶",
                icon = Icons.Outlined.PushPin,
                count = noteCounts.pinnedCount,
                selected = selectedFilter.type == NoteFilterType.PINNED,
            ) {
                onSelectFilter(NoteFilter.Pinned)
            }
            DrawerItem(
                label = "有提醒",
                icon = Icons.Outlined.NotificationsNone,
                count = noteCounts.remindersCount,
                selected = selectedFilter.type == NoteFilterType.REMINDERS,
            ) {
                onSelectFilter(NoteFilter.Reminders)
            }
            DrawerItem(
                label = "未分类",
                icon = Icons.Outlined.FolderOpen,
                count = noteCounts.untaggedCount,
                selected = selectedFilter.type == NoteFilterType.UNTAGGED,
            ) {
                onSelectFilter(NoteFilter.Untagged)
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )

            DrawerSectionTitle("收纳")
            DrawerItem(
                label = "已归档",
                icon = Icons.Outlined.Inventory2,
                count = noteCounts.archivedCount,
                selected = selectedFilter.type == NoteFilterType.ARCHIVED,
            ) {
                onSelectFilter(NoteFilter.Archived)
            }
            DrawerItem(
                label = "最近删除",
                icon = Icons.Outlined.DeleteOutline,
                count = noteCounts.trashCount,
                selected = selectedFilter.type == NoteFilterType.TRASH,
            ) {
                onSelectFilter(NoteFilter.Trash)
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "标签",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onManageTags) {
                    Text("管理", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (tagsWithCount.isEmpty()) {
                Text(
                    text = "暂无标签",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            } else {
                tagsWithCount.forEach { item ->
                    DrawerItem(
                        label = item.tag.name,
                        icon = Icons.Outlined.Tag,
                        count = item.noteCount,
                        selected = selectedFilter.type == NoteFilterType.TAG && selectedFilter.tagId == item.tag.id,
                    ) {
                        onSelectFilter(NoteFilter.tag(item.tag))
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )

            Text(
                text = "工具与偏好",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 4.dp, bottom = 4.dp),
            )
            DrawerItem(
                label = "从模板新建",
                icon = Icons.Outlined.Description,
                count = 0,
                selected = false,
                onClick = onOpenTemplates,
            )
            DrawerItem(
                label = "外观与背景",
                icon = Icons.Outlined.Palette,
                count = 0,
                selected = false,
                onClick = onOpenAppearance,
            )
            DrawerItem(
                label = "AI 全局问答与简报",
                icon = Icons.Outlined.AutoAwesome,
                count = 0,
                selected = false,
                onClick = onOpenWorkspaceAi,
            )
            DrawerItem(
                label = "AI 语音与 DeepSeek 设置",
                icon = Icons.Outlined.Mic,
                count = 0,
                selected = false,
                onClick = onOpenAiSettings,
            )
            DrawerSectionTitle("数据备份")
            DrawerItem(
                label = "导出完整备份 (.zip)",
                icon = Icons.Outlined.FileUpload,
                count = 0,
                selected = false,
                onClick = onExportBackup,
            )
            DrawerItem(
                label = "导入本地备份",
                icon = Icons.Outlined.FileDownload,
                count = 0,
                selected = false,
                onClick = onImportBackup,
            )
        }
    }
}

@Composable
private fun DrawerSectionTitle(title: String) {
    Text(title, modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun DrawerItem(
    label: String,
    icon: ImageVector,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        label = {
            Text(
                text = label,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(19.dp),
            )
        },
        badge = {
            if (count > 0) {
                Text(
                    text = count.toString(),
                    modifier = Modifier.widthIn(min = 28.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        selected = selected,
        onClick = onClick,
        shape = MemoPillShape,
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer,
            unselectedContainerColor = Color.Transparent,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurface,
        ),
    )
}
