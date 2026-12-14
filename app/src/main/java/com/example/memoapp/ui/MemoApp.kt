package com.example.memoapp.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.memoapp.ui.components.AppBackgroundLayer
import com.example.memoapp.ui.screen.NoteEditorScreen
import com.example.memoapp.ui.screen.NoteListScreen
import com.example.memoapp.widget.MemoWidgetRefresher
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

@Composable
fun MemoApp(
    viewModel: MemoViewModel,
    initialNoteId: Long?,
    openNoteRequestSeq: Long = 0L,
    sharedNoteBannerSeq: Long = 0L,
    sharedImageBannerSeq: Long = 0L,
    sharedImageBannerMessage: String? = null,
    quickActionType: String? = null,
    quickActionSeq: Long = 0L,
    onRequestNotificationPermission: () -> Unit,
) {
    var selectedNoteId by rememberSaveable { mutableStateOf(initialNoteId) }
    var isSelectedNoteNew by rememberSaveable { mutableStateOf(false) }
    var handledOpenNoteSeq by rememberSaveable { mutableLongStateOf(0L) }
    var handledSharedBannerSeq by rememberSaveable { mutableLongStateOf(0L) }
    var handledSharedImageBannerSeq by rememberSaveable { mutableLongStateOf(0L) }
    var lastSharedImageBannerMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var handledQuickActionSeq by rememberSaveable { mutableLongStateOf(0L) }
    var listQuickAction by rememberSaveable { mutableStateOf<String?>(null) }
    var listQuickActionTriggerSeq by rememberSaveable { mutableLongStateOf(0L) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // 响应外部（如点击提醒通知或系统文本分享）发来的目标笔记跳转请求
    LaunchedEffect(openNoteRequestSeq, initialNoteId) {
        if (openNoteRequestSeq > handledOpenNoteSeq && initialNoteId != null) {
            handledOpenNoteSeq = openNoteRequestSeq
            listQuickAction = null
            selectedNoteId = initialNoteId
            isSelectedNoteNew = false
        }
    }

    LaunchedEffect(quickActionSeq, quickActionType) {
        if (quickActionSeq > handledQuickActionSeq && quickActionType != null) {
            handledQuickActionSeq = quickActionSeq
            if (quickActionType == MemoWidgetRefresher.ACTION_QUICK_NEW_NOTE) {
                listQuickAction = null
                viewModel.createNote { newId ->
                    selectedNoteId = newId
                    isSelectedNoteNew = true
                }
            } else {
                selectedNoteId = null
                isSelectedNoteNew = false
                listQuickAction = quickActionType
                listQuickActionTriggerSeq += 1L
            }
        }
    }

    LaunchedEffect(sharedNoteBannerSeq) {
        if (sharedNoteBannerSeq > handledSharedBannerSeq) {
            handledSharedBannerSeq = sharedNoteBannerSeq
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar("已从分享创建备忘录")
        }
    }

    LaunchedEffect(sharedImageBannerSeq, sharedImageBannerMessage) {
        if (sharedImageBannerSeq > handledSharedImageBannerSeq) {
            val message = sharedImageBannerMessage
                ?.takeIf { it.isNotBlank() }
                ?: lastSharedImageBannerMessage
                ?: "已从分享图片创建备忘录"
            lastSharedImageBannerMessage = message
            handledSharedImageBannerSeq = sharedImageBannerSeq
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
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

    val backgroundSettings by viewModel.backgroundSettings.collectAsState()

    // 支持极简素纸/玄墨纯色、四套轻二次元插画壁纸与相册自选背景
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        AppBackgroundLayer(
            backgroundSettings = backgroundSettings,
            modifier = Modifier.fillMaxSize(),
        )
        AnimatedContent(
            targetState = selectedNoteId,
            contentKey = { noteId -> noteId },
            transitionSpec = {
                val direction = if (targetState == null) -1 else 1
                val enter = fadeIn(tween(190)) + slideInHorizontally(tween(220)) { direction * it / 32 }
                val exit = fadeOut(tween(130)) + slideOutHorizontally(tween(150)) { -direction * it / 48 }
                enter togetherWith exit
            },
            label = "memo_screen_transition",
        ) { targetNoteId ->
            if (targetNoteId == null) {
                NoteListScreen(
                    viewModel = viewModel,
                    snackbarHostState = snackbarHostState,
                    onShowMessage = showMessage,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    quickActionType = listQuickAction,
                    quickActionSeq = listQuickActionTriggerSeq,
                    onOpenNote = { noteId, isNew ->
                        listQuickAction = null
                        selectedNoteId = noteId
                        isSelectedNoteNew = isNew
                    },
                )
                LaunchedEffect(listQuickActionTriggerSeq, listQuickAction) {
                    val actionToConsume = listQuickAction ?: return@LaunchedEffect
                    val seqToConsume = listQuickActionTriggerSeq
                    if (selectedNoteId == null) {
                        yield()
                        if (selectedNoteId == null &&
                            listQuickAction == actionToConsume &&
                            listQuickActionTriggerSeq == seqToConsume
                        ) {
                            listQuickAction = null
                        }
                    }
                }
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
