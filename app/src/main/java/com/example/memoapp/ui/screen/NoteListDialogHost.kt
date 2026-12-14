package com.example.memoapp.ui.screen

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.FontScaleMode
import com.example.memoapp.data.NoteCounts
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.ThemeMode
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.components.MemoDialogShape
import com.example.memoapp.ui.dialogs.AboutDialog
import com.example.memoapp.ui.dialogs.AiBatchSheet
import com.example.memoapp.ui.dialogs.AiSettingsDialog
import com.example.memoapp.ui.dialogs.AiVoiceMemoSheet
import com.example.memoapp.ui.dialogs.AiWorkspaceSheet
import com.example.memoapp.ui.dialogs.AppearanceDialog
import com.example.memoapp.ui.dialogs.BatchTagDialog
import com.example.memoapp.ui.dialogs.TagManagerDialog
import com.example.memoapp.ui.dialogs.VisionCaptureMemoSheet
import java.util.Locale

@Composable
fun NoteListDialogHost(
    context: Context,
    viewModel: MemoViewModel,
    notes: List<NoteWithTags>,
    allNotesForAi: List<NoteWithTags>,
    allTags: List<TagEntity>,
    noteCounts: NoteCounts,
    themeMode: ThemeMode,
    fontScaleMode: FontScaleMode,
    backgroundSettings: BackgroundSettings,
    aiSettings: AiSettings,
    workspaceChatMessages: List<WorkspaceChatMessage>,
    actionTargetNote: NoteWithTags?,
    permanentlyDeletingNote: NoteWithTags?,
    showEmptyTrashDialog: Boolean,
    showBatchPermanentDeleteDialog: Boolean,
    selectedNoteIds: Set<Long>,
    showAppearanceDialog: Boolean,
    showAiVoiceSheet: Boolean,
    showAboutDialog: Boolean,
    showAiSettingsDialog: Boolean,
    showAiWorkspaceSheet: Boolean,
    pendingAiCommand: String?,
    showBatchAiSheet: Boolean,
    showVisionCaptureSheet: Boolean,
    showDrawerTagManager: Boolean,
    showTemplateSheet: Boolean,
    showBatchTagDialog: Boolean,
    onDismissActionTarget: () -> Unit,
    onStartSelectionForNote: (Long) -> Unit,
    onRequestDeleteNote: (NoteWithTags) -> Unit,
    onDismissSingleDelete: () -> Unit,
    onDismissEmptyTrash: () -> Unit,
    onDismissBatchDelete: () -> Unit,
    onClearSelection: () -> Unit,
    onPickCustomWallpaper: () -> Unit,
    onDismissAppearance: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onDismissAiVoice: () -> Unit,
    onDismissAbout: () -> Unit,
    onDismissAiSettings: () -> Unit,
    onDismissAiWorkspace: () -> Unit,
    onConsumePendingAiCommand: () -> Unit,
    onDismissBatchAi: () -> Unit,
    onDismissVisionCapture: () -> Unit,
    onDismissDrawerTagManager: () -> Unit,
    onDismissTemplateSheet: () -> Unit,
    onDismissBatchTagDialog: () -> Unit,
    onShowMessage: (String, String?, (() -> Unit)?) -> Unit,
    onOpenNote: (Long, Boolean) -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    var pendingSaveError by remember { mutableStateOf<PendingDraftSaveError?>(null) }

    actionTargetNote?.let { target ->
        val note = target.note
        NoteActionsBottomSheet(
            target = target,
            onDismiss = onDismissActionTarget,
            onRestore = {
                onDismissActionTarget()
                viewModel.restoreNote(note.id) {
                    onShowMessage("已恢复备忘录", null, null)
                }
            },
            onViewNote = {
                onDismissActionTarget()
                onOpenNote(note.id, false)
            },
            onStartSelection = {
                onDismissActionTarget()
                onStartSelectionForNote(note.id)
            },
            onPermanentDelete = {
                onDismissActionTarget()
                onRequestDeleteNote(target)
            },
            onTogglePin = {
                onDismissActionTarget()
                val nextPinned = !note.isPinned
                viewModel.setPinned(note.id, nextPinned)
                onShowMessage(if (nextPinned) "已置顶" else "已取消置顶", null, null)
            },
            onDuplicate = {
                onDismissActionTarget()
                viewModel.duplicateNote(note.id) {
                    onShowMessage("已创建副本", null, null)
                }
            },
            onToggleArchive = {
                onDismissActionTarget()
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
            onMoveToTrash = {
                onDismissActionTarget()
                viewModel.moveNoteToTrash(note.id) {
                    onShowMessage("已移入最近删除", "撤销") {
                        viewModel.restoreNote(note.id)
                    }
                }
            },
        )
    }

    NoteListDeleteDialogs(
        permanentlyDeletingNote = permanentlyDeletingNote,
        showEmptyTrashDialog = showEmptyTrashDialog,
        trashCount = noteCounts.trashCount,
        showBatchPermanentDeleteDialog = showBatchPermanentDeleteDialog,
        selectedIdsCount = selectedNoteIds.size,
        onDismissSingleDelete = onDismissSingleDelete,
        onConfirmSingleDelete = { target ->
            onDismissSingleDelete()
            viewModel.deleteNote(target.note.id) {
                onShowMessage("已永久删除", null, null)
            }
        },
        onDismissEmptyTrash = onDismissEmptyTrash,
        onConfirmEmptyTrash = {
            onDismissEmptyTrash()
            viewModel.emptyTrash { removed ->
                if (removed > 0) {
                    onShowMessage("已清空 $removed 篇备忘录", null, null)
                }
            }
        },
        onDismissBatchDelete = onDismissBatchDelete,
        onConfirmBatchDelete = {
            val targetIds = selectedNoteIds.toList()
            onDismissBatchDelete()
            onClearSelection()
            viewModel.deleteNotesPermanently(targetIds) { count ->
                if (count > 0) {
                    onShowMessage("已永久删除 $count 篇备忘录", null, null)
                }
            }
        },
    )

    if (showAppearanceDialog) {
        AppearanceDialog(
            themeMode = themeMode,
            fontScaleMode = fontScaleMode,
            backgroundSettings = backgroundSettings,
            onSelectThemeMode = viewModel::setThemeMode,
            onSelectFontScaleMode = viewModel::setFontScaleMode,
            onSelectBackgroundPreset = { preset: BackgroundPreset -> viewModel.setBackgroundPreset(preset) },
            onPickCustomWallpaper = onPickCustomWallpaper,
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
            onDismiss = onDismissAppearance,
        )
    }

    if (showAiVoiceSheet) {
        AiVoiceMemoSheet(
            aiSettings = aiSettings,
            onOpenSettings = onOpenAiSettings,
            onTranscribeAudio = viewModel::transcribeVoiceAudio,
            onGenerateDraft = viewModel::generateAiMemoDraft,
            onConfirmSave = { draft ->
                if (draft.reminderAt != null) {
                    onRequestNotificationPermission()
                }
                fun retryReminderOnly(noteId: Long) {
                    viewModel.retryDraftPostCommitSideEffects(
                        noteId = noteId,
                        retryReminder = true,
                    ) { retryRes ->
                        if (retryRes.isFullySucceeded) {
                            onShowMessage("已重新设置提醒", null, null)
                        } else {
                            onShowMessage(retryRes.formatPartialSuccessMessage(), "重试提醒") {
                                retryReminderOnly(noteId)
                            }
                        }
                    }
                }
                fun saveVoiceDraft() {
                    viewModel.saveAiMemoDraft(
                        draft = draft,
                        onCreated = { noteId ->
                            onDismissAiVoice()
                            onShowMessage("已通过 AI 创建备忘录", null, null)
                            onOpenNote(noteId, false)
                        },
                        onPartialSuccess = { partial ->
                            onDismissAiVoice()
                            onOpenNote(partial.noteId, false)
                            onShowMessage(partial.formatPartialSuccessMessage(), "重试提醒") {
                                retryReminderOnly(partial.noteId)
                            }
                        },
                        onError = { err ->
                            pendingSaveError = PendingDraftSaveError(
                                title = "保存未完成",
                                message = err.message?.takeIf { it.isNotBlank() }?.let { "保存未完成：$it\n草稿已保留，可直接重试。" }
                                    ?: "保存未完成，草稿已保留，可直接重试。",
                                onRetry = { saveVoiceDraft() },
                            )
                        },
                    )
                }
                saveVoiceDraft()
            },
            onDismiss = onDismissAiVoice,
        )
    }

    if (showAboutDialog) {
        AboutDialog(onDismiss = onDismissAbout)
    }

    if (showAiSettingsDialog) {
        AiSettingsDialog(
            initialSettings = aiSettings,
            onDismiss = onDismissAiSettings,
            onSave = {
                onDismissAiSettings()
                onShowMessage("已保存 AI 设置", null, null)
            },
            onSaveWithResult = { updated -> viewModel.updateAiSettings(updated) },
            onRetryReload = { viewModel.reloadAiSettings() },
            onTestConnection = { candidate, onSuccess, onError ->
                viewModel.testDeepSeekConnection(candidate, onSuccess, onError)
            },
        )
    }

    if (showAiWorkspaceSheet) {
        AiWorkspaceSheet(
            aiSettings = aiSettings,
            allNotes = allNotesForAi,
            onOpenSettings = onOpenAiSettings,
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
                if (draft.reminderAt != null) {
                    onRequestNotificationPermission()
                }
                fun retryReminderOnly(noteId: Long) {
                    viewModel.retryDraftPostCommitSideEffects(
                        noteId = noteId,
                        retryReminder = true,
                    ) { retryRes ->
                        if (retryRes.isFullySucceeded) {
                            onShowMessage("已重新设置提醒", null, null)
                        } else {
                            onShowMessage(retryRes.formatPartialSuccessMessage(), "重试提醒") {
                                retryReminderOnly(noteId)
                            }
                        }
                    }
                }
                fun saveWorkspaceDraft() {
                    viewModel.saveAiMemoDraft(
                        draft = draft,
                        onCreated = { noteId ->
                            onDismissAiWorkspace()
                            onShowMessage("已保存 AI 生成的备忘录", null, null)
                            onOpenNote(noteId, false)
                        },
                        onPartialSuccess = { partial ->
                            onDismissAiWorkspace()
                            onOpenNote(partial.noteId, false)
                            onShowMessage(partial.formatPartialSuccessMessage(), "重试提醒") {
                                retryReminderOnly(partial.noteId)
                            }
                        },
                        onError = { err ->
                            pendingSaveError = PendingDraftSaveError(
                                title = "保存未完成",
                                message = err.message?.takeIf { it.isNotBlank() }?.let { "保存未完成：$it\n草稿已保留，可直接重试。" }
                                    ?: "保存未完成，草稿已保留，可直接重试。",
                                onRetry = { saveWorkspaceDraft() },
                            )
                        },
                    )
                }
                saveWorkspaceDraft()
            },
            onOpenNote = { noteId ->
                onDismissAiWorkspace()
                onOpenNote(noteId, false)
            },
            onDismiss = onDismissAiWorkspace,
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
            onInitialPromptConsumed = onConsumePendingAiCommand,
            onTranscribeAudio = viewModel::transcribeVoiceAudio,
        )
    }

    if (showBatchAiSheet) {
        val selectedList = notes.filter { it.note.id in selectedNoteIds }
        val targetIds = selectedList.map { it.note.id }
        AiBatchSheet(
            aiSettings = aiSettings,
            selectedNotes = selectedList,
            onOpenSettings = onOpenAiSettings,
            onSummarizeBatch = { onSuccess, onError ->
                viewModel.summarizeNotesBatchAi(targetIds, onSuccess, onError)
            },
            onSuggestTagsBatch = { onSuccess, onError ->
                viewModel.suggestBatchTagsAi(targetIds, onSuccess, onError)
            },
            onSaveSummaryDraft = { draft ->
                if (draft.reminderAt != null) {
                    onRequestNotificationPermission()
                }
                fun retryReminderOnly(noteId: Long) {
                    viewModel.retryDraftPostCommitSideEffects(
                        noteId = noteId,
                        retryReminder = true,
                    ) { retryRes ->
                        if (retryRes.isFullySucceeded) {
                            onShowMessage("已重新设置提醒", null, null)
                        } else {
                            onShowMessage(retryRes.formatPartialSuccessMessage(), "重试提醒") {
                                retryReminderOnly(noteId)
                            }
                        }
                    }
                }
                fun saveBatchDraft() {
                    viewModel.saveAiMemoDraft(
                        draft = draft,
                        onCreated = { noteId ->
                            onDismissBatchAi()
                            onClearSelection()
                            onShowMessage("已创建多篇 AI 汇总备忘录", null, null)
                            onOpenNote(noteId, false)
                        },
                        onPartialSuccess = { partial ->
                            onDismissBatchAi()
                            onClearSelection()
                            onOpenNote(partial.noteId, false)
                            onShowMessage(partial.formatPartialSuccessMessage(), "重试提醒") {
                                retryReminderOnly(partial.noteId)
                            }
                        },
                        onError = { err ->
                            pendingSaveError = PendingDraftSaveError(
                                title = "保存未完成",
                                message = err.message?.takeIf { it.isNotBlank() }?.let { "保存未完成：$it\n草稿已保留，可直接重试。" }
                                    ?: "保存未完成，草稿已保留，可直接重试。",
                                onRetry = { saveBatchDraft() },
                            )
                        },
                    )
                }
                saveBatchDraft()
            },
            onApplyBatchTags = { suggestions ->
                onDismissBatchAi()
                onClearSelection()
                viewModel.applyBatchTagSuggestions(suggestions) { affected ->
                    onShowMessage(
                        if (affected > 0) "已为 $affected 篇备忘录应用 AI 标签" else "所选笔记已包含全部推荐标签",
                        null,
                        null,
                    )
                }
            },
            onDismiss = onDismissBatchAi,
        )
    }

    if (showVisionCaptureSheet) {
        VisionCaptureMemoSheet(
            aiSettings = aiSettings,
            onOpenSettings = onOpenAiSettings,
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
                if (draft.reminderAt != null) {
                    onRequestNotificationPermission()
                }
                fun retryVisionSideEffects(
                    noteId: Long,
                    retryReminder: Boolean,
                    retryAttachUri: String?,
                ) {
                    viewModel.retryDraftPostCommitSideEffects(
                        noteId = noteId,
                        retryReminder = retryReminder,
                        attachImageUri = retryAttachUri,
                    ) { retryRes ->
                        if (retryRes.isFullySucceeded) {
                            onShowMessage("已完成补齐保存", null, null)
                        } else {
                            val nextAttach = if (retryRes.hasImageAttachFailure) retryAttachUri else null
                            val actionText = when {
                                retryRes.hasImageAttachFailure && retryRes.hasReminderFailure -> "重试补齐"
                                retryRes.hasImageAttachFailure -> "重试附图"
                                else -> "重试提醒"
                            }
                            onShowMessage(retryRes.formatPartialSuccessMessage(), actionText) {
                                retryVisionSideEffects(noteId, retryRes.hasReminderFailure, nextAttach)
                            }
                        }
                    }
                }
                fun saveVisionDraft() {
                    viewModel.saveVisionMemoDraft(
                        draft = draft,
                        attachImageUri = attachUri,
                        onCreated = { noteId ->
                            onDismissVisionCapture()
                            onShowMessage("已从图片生成并保存备忘录", null, null)
                            onOpenNote(noteId, false)
                        },
                        onPartialSuccess = { partial ->
                            onDismissVisionCapture()
                            onOpenNote(partial.noteId, false)
                            val retryAttach = if (partial.hasImageAttachFailure) attachUri?.toString() else null
                            val actionText = when {
                                partial.hasImageAttachFailure && partial.hasReminderFailure -> "重试补齐"
                                partial.hasImageAttachFailure -> "重试附图"
                                else -> "重试提醒"
                            }
                            onShowMessage(partial.formatPartialSuccessMessage(), actionText) {
                                retryVisionSideEffects(partial.noteId, partial.hasReminderFailure, retryAttach)
                            }
                        },
                        onError = { err ->
                            pendingSaveError = PendingDraftSaveError(
                                title = "保存未完成",
                                message = err.message?.takeIf { it.isNotBlank() }?.let { "保存未完成：$it\n草稿已保留，可直接重试。" }
                                    ?: "保存未完成，草稿已保留，可直接重试。",
                                onRetry = { saveVisionDraft() },
                            )
                        },
                    )
                }
                saveVisionDraft()
            },
            onDismiss = onDismissVisionCapture,
        )
    }

    if (showDrawerTagManager) {
        TagManagerDialog(
            allTags = allTags,
            selectedTags = emptyList(),
            manageOnly = true,
            onDismiss = onDismissDrawerTagManager,
            onApply = { onDismissDrawerTagManager() },
            onCreateTag = viewModel::createTag,
            onUpdateTag = viewModel::updateTag,
            onDeleteTag = viewModel::deleteTag,
        )
    }

    if (showTemplateSheet) {
        TemplatePickerBottomSheet(
            onDismiss = onDismissTemplateSheet,
            onSelectTemplate = { template ->
                fun createFromTemplate() {
                    viewModel.createNoteFromTemplate(
                        template = template,
                        onCreated = { noteId ->
                            onDismissTemplateSheet()
                            onOpenNote(noteId, false)
                        },
                        onError = { err ->
                            pendingSaveError = PendingDraftSaveError(
                                title = "从模板创建失败",
                                message = err.message?.takeIf { it.isNotBlank() }?.let { "保存未完成：$it\n请重试或更换模板。" }
                                    ?: "从模板创建备忘录未完成，请重试。",
                                onRetry = { createFromTemplate() },
                            )
                        },
                    )
                }
                createFromTemplate()
            },
        )
    }

    if (showBatchTagDialog && selectedNoteIds.isNotEmpty()) {
        val targetIds = selectedNoteIds.toList()
        BatchTagDialog(
            allTags = allTags,
            noteCount = targetIds.size,
            onDismiss = onDismissBatchTagDialog,
            onSelectTag = { tag ->
                onDismissBatchTagDialog()
                onClearSelection()
                viewModel.addTagToNotesBatch(targetIds, tag.id) { count ->
                    if (count > 0) {
                        onShowMessage("已为 $count 篇添加标签“${tag.name}”", null, null)
                    }
                }
            },
            onCreateAndApply = { name ->
                onDismissBatchTagDialog()
                onClearSelection()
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

    pendingSaveError?.let { errorState ->
        AlertDialog(
            onDismissRequest = { pendingSaveError = null },
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(errorState.title) },
            text = {
                Text(
                    text = errorState.message,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingSaveError = null
                        errorState.onRetry()
                    },
                ) {
                    Text("重试保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingSaveError = null }) {
                    Text("返回检查", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }
}

private data class PendingDraftSaveError(
    val title: String,
    val message: String,
    val onRetry: () -> Unit,
)
