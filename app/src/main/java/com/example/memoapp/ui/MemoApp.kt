package com.example.memoapp.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.memoapp.R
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
    val isDarkTheme = isSystemInDarkTheme()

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

    val currentNoteId = selectedNoteId

    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.memo_background),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .blur(18.dp),
        )
        // 使用当前主题背景色而非硬编码纯白色，确保深色模式下文字对比度清晰可读
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    MaterialTheme.colorScheme.background.copy(
                        alpha = if (isDarkTheme) 0.82f else 0.74f,
                    ),
                ),
        )
        if (currentNoteId == null) {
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
                noteId = currentNoteId,
                isNewNote = isSelectedNoteNew,
                snackbarHostState = snackbarHostState,
                onShowMessage = showMessage,
                onOpenNote = { targetId ->
                    selectedNoteId = targetId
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
