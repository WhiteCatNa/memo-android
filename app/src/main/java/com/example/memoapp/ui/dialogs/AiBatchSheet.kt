package com.example.memoapp.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.theme.LocalAnimeStyle
import kotlinx.coroutines.Job

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiBatchSheet(
    aiSettings: AiSettings,
    selectedNotes: List<NoteWithTags>,
    onOpenSettings: () -> Unit,
    onSummarizeBatch: ((AiMemoDraft) -> Unit, (Throwable) -> Unit) -> Job,
    onSuggestTagsBatch: ((List<BatchTagSuggestion>) -> Unit, (Throwable) -> Unit) -> Job,
    onSaveSummaryDraft: (AiMemoDraft) -> Unit,
    onApplyBatchTags: (List<BatchTagSuggestion>) -> Unit,
    onDismiss: () -> Unit,
) {
    val animeStyle = LocalAnimeStyle.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isRunning by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var runningText by remember { mutableStateOf("") }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var lastFailedMode by rememberSaveable { mutableStateOf<String?>(null) }
    var summaryDraft by rememberSaveable(stateSaver = AiUiSavers.NullableAiMemoDraftSaver) {
        mutableStateOf(null)
    }
    var tagSuggestions by remember { mutableStateOf<List<BatchTagSuggestion>?>(null) }

    val selectedById = remember(selectedNotes) { selectedNotes.associateBy { it.note.id } }

    DisposableEffect(Unit) {
        onDispose {
            activeJob?.cancel()
        }
    }

    fun triggerSummarize() {
        errorMessage = null
        lastFailedMode = null
        tagSuggestions = null
        activeJob?.cancel()
        isRunning = true
        runningText = "正在汇总所选备忘录…"
        activeJob = onSummarizeBatch(
            { draft ->
                activeJob = null
                isRunning = false
                summaryDraft = draft
            },
            { err ->
                activeJob = null
                isRunning = false
                lastFailedMode = "summarize"
                errorMessage = err.message ?: "批量汇总失败"
            },
        )
    }

    fun triggerSuggestTags() {
        errorMessage = null
        lastFailedMode = null
        summaryDraft = null
        activeJob?.cancel()
        isRunning = true
        runningText = "正在批量分析推荐标签…"
        activeJob = onSuggestTagsBatch(
            { suggestions ->
                activeJob = null
                isRunning = false
                tagSuggestions = suggestions
            },
            { err ->
                activeJob = null
                isRunning = false
                lastFailedMode = "tags"
                errorMessage = err.message ?: "批量推荐标签失败"
            },
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { AiSheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "批量整理 · ${selectedNotes.size} 篇",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                AiBadge(if (aiSettings.isDeepSeekConfigured) "DeepSeek" else "待配置")
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Outlined.Settings, contentDescription = "AI 设置")
                }
            }

            if (!aiSettings.isDeepSeekConfigured) {
                DeepSeekMissingBanner(onOpenSettings = onOpenSettings)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { triggerSummarize() },
                    enabled = !isRunning && selectedNotes.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("AI 汇总成新笔记")
                }
                OutlinedButton(
                    onClick = { triggerSuggestTags() },
                    enabled = !isRunning && selectedNotes.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("AI 批量打标签")
                }
            }

            if (isRunning) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = runningText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            activeJob?.cancel()
                            activeJob = null
                            isRunning = false
                        },
                    ) {
                        Text("停止")
                    }
                }
            }

            errorMessage?.let { msg ->
                AiErrorRetryCard(
                    message = msg,
                    onRetry = if (!isRunning && selectedNotes.isNotEmpty() && lastFailedMode != null) {
                        {
                            when (lastFailedMode) {
                                "summarize" -> triggerSummarize()
                                "tags" -> triggerSuggestTags()
                            }
                        }
                    } else {
                        null
                    },
                    onDismiss = {
                        errorMessage = null
                        lastFailedMode = null
                    },
                )
            }

            summaryDraft?.let { draft ->
                DraftPreviewCard(
                    draft = draft,
                    onUpdateDraft = { summaryDraft = it },
                    confirmLabel = "保存汇总备忘录",
                    onConfirm = { onSaveSummaryDraft(draft) },
                )
            }

            tagSuggestions?.let { list ->
                if (list.isEmpty()) {
                    Text(
                        text = "未生成需要补充的标签建议。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    list.forEach { suggestion ->
                        val noteTitle = selectedById[suggestion.noteId]?.note?.title?.ifBlank { "无标题备忘录" }
                            ?: "备忘录 #${suggestion.noteId}"
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MemoCardShape,
                            color = if (animeStyle.enabled) {
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                1.dp,
                                if (animeStyle.enabled) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                },
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tag,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = noteTitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = suggestion.tagNames.joinToString("   ") { "#$it" },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                    Button(
                        onClick = { onApplyBatchTags(list) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("应用全部推荐标签（${list.size} 篇）")
                    }
                }
            }
        }
    }
}
