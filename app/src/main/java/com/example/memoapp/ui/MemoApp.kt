package com.example.memoapp.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.memoapp.ui.screen.NoteEditorScreen
import com.example.memoapp.ui.screen.NoteListScreen
import kotlinx.coroutines.launch

@Composable
fun MemoApp(
    viewModel: MemoViewModel,
    initialNoteId: Long?,
    openNoteRequestSeq: Long = 0L,
    onRequestNotificationPermission: () -> Unit,
) {
    var selectedNoteId by rememberSaveable { mutableStateOf(initialNoteId) }
    var isSelectedNoteNew by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // 响应外部（如点击提醒通知）发来的目标笔记跳转请求
    LaunchedEffect(openNoteRequestSeq, initialNoteId) {
        if (openNoteRequestSeq > 0L && initialNoteId != null) {
            selectedNoteId = initialNoteId
            isSelectedNoteNew = false
        }
    }

    val showMessage: (String, String?, (() -> Unit)?) -> Unit = { message, actionLabel, onAction ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = actionLabel,
                duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                onAction?.invoke()
            }
        }
    }

    // 纯净素纸/玄墨单色画布，去除干扰文字阅读的背景杂讯，回归“大道至简”
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        AnimatedContent(
            targetState = selectedNoteId,
            transitionSpec = {
                fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(160))
            },
            label = "memo_screen_transition",
        ) { targetNoteId ->
            if (targetNoteId == null) {
                NoteListScreen(
                    viewModel = viewModel,
                    snackbarHostState = snackbarHostState,
                    onShowMessage = showMessage,
                    onOpenNote = { noteId, isNew ->
                        selectedNoteId = noteId
                        isSelectedNoteNew = isNew
                    },
                )
            } else {
                NoteEditorScreen(
                    viewModel = viewModel,
                    noteId = targetNoteId,
                    isNewNote = isSelectedNoteNew,
                    snackbarHostState = snackbarHostState,
                    onShowMessage = showMessage,
                    onOpenNote = { nextId ->
                        selectedNoteId = nextId
                        isSelectedNoteNew = false
                    },
                    onBack = {
                        selectedNoteId = null
                        isSelectedNoteNew = false
                    },
                    onRequestNotificationPermission = onRequestNotificationPermission,
                )
            }
        }
    }
}
