package com.example.memoapp.ui

import com.example.memoapp.ai.AiConnectionTestResult
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiMemoService
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.ai.NoteAiAction
import com.example.memoapp.ai.NoteAiResult
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.TagEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 单篇笔记 AI 助手、语音转写、今日简报及批量总结/自动标签请求协调器。
 */
internal class MemoNoteAiCoordinator(
    private val scope: CoroutineScope,
    private val repository: MemoRepository,
    private val aiMemoService: AiMemoService,
    private val getAiSettings: () -> AiSettings,
    private val getTags: () -> List<TagEntity>,
) {
    private fun <T> launchAiRequest(
        block: suspend () -> T,
        onSuccess: (T) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = scope.launch {
        try {
            onSuccess(block())
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            onError(t)
        }
    }

    fun testDeepSeekConnection(
        settings: AiSettings,
        onSuccess: (AiConnectionTestResult) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = launchAiRequest(
        block = { aiMemoService.testDeepSeekConnection(settings) },
        onSuccess = onSuccess,
        onError = onError,
    )

    fun transcribeVoiceAudio(
        audioFile: File,
        onSuccess: (String) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = getAiSettings()
        return scope.launch {
            try {
                val text = aiMemoService.transcribeAudio(audioFile, currentSettings)
                onSuccess(text)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                onError(t)
            } finally {
                audioFile.delete()
            }
        }
    }

    fun generateAiMemoDraft(
        transcript: String,
        onSuccess: (AiMemoDraft) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = getAiSettings()
        val existingTagNames = getTags().map { it.name }
        return launchAiRequest(
            block = {
                aiMemoService.generateMemoDraft(
                    transcript = transcript,
                    existingTagNames = existingTagNames,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    fun runNoteAiAction(
        action: NoteAiAction,
        title: String,
        body: String,
        existingTodos: List<String>,
        existingNoteTags: List<String>,
        customPrompt: String = "",
        onStreamUpdate: ((String, Boolean) -> Unit)? = null,
        onSuccess: (NoteAiResult) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = getAiSettings()
        val allTagNames = getTags().map { it.name }
        return launchAiRequest(
            block = {
                val requestJob = currentCoroutineContext()[Job]
                aiMemoService.runNoteAction(
                    action = action,
                    title = title,
                    body = body,
                    existingTodos = existingTodos,
                    existingNoteTags = existingNoteTags,
                    allTagNames = allTagNames,
                    customPrompt = customPrompt,
                    settings = currentSettings,
                    onStreamUpdate = if (onStreamUpdate != null) {
                        { textSoFar, thinking ->
                            if (requestJob?.isCancelled == false) {
                                scope.launch(Dispatchers.Main.immediate) {
                                    if (!requestJob.isCancelled) {
                                        onStreamUpdate(textSoFar, thinking)
                                    }
                                }
                            }
                        }
                    } else {
                        null
                    },
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    fun generateDailyBriefAi(
        onSuccess: (AiMemoDraft) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = getAiSettings()
        return launchAiRequest(
            block = {
                val activeNotes = withContext(Dispatchers.IO) {
                    repository.getActiveNotesWithTodos()
                }
                aiMemoService.generateDailyBrief(
                    notes = activeNotes,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    fun summarizeNotesBatchAi(
        noteIds: List<Long>,
        onSuccess: (AiMemoDraft) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = getAiSettings()
        val allTagNames = getTags().map { it.name }
        return launchAiRequest(
            block = {
                val selectedNotes = withContext(Dispatchers.IO) {
                    repository.getNotesWithTodosByIds(noteIds)
                }
                aiMemoService.summarizeSelectedNotes(
                    notes = selectedNotes,
                    allTagNames = allTagNames,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    fun suggestBatchTagsAi(
        noteIds: List<Long>,
        onSuccess: (List<BatchTagSuggestion>) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = getAiSettings()
        val allTagNames = getTags().map { it.name }
        return launchAiRequest(
            block = {
                val selectedNotes = withContext(Dispatchers.IO) {
                    repository.getNotesWithTodosByIds(noteIds)
                }
                aiMemoService.suggestBatchTags(
                    notes = selectedNotes,
                    allTagNames = allTagNames,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }
}
