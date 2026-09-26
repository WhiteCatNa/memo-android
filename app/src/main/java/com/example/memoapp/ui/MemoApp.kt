package com.example.memoapp.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MemoApp(
    viewModel: MemoViewModel,
    openNoteRequest: OpenNoteRequest?,
    onRequestNotificationPermission: () -> Unit,
) {
    var selectedNoteId by rememberSaveable { mutableStateOf(openNoteRequest?.noteId) }
    LaunchedEffect(openNoteRequest?.token) {
        val request = openNoteRequest ?: return@LaunchedEffect
        selectedNoteId = request.noteId
    }
    val currentNoteId = selectedNoteId

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = currentNoteId,
                label = "note",
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(180))
                },
            ) { noteId ->
                if (noteId == null) {
                    NoteListScreen(
                        viewModel = viewModel,
                        onOpenNote = { selectedNoteId = it },
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@AnimatedContent,
                    )
                } else {
                    NoteEditorScreen(
                        viewModel = viewModel,
                        noteId = noteId,
                        onBack = { selectedNoteId = null },
                        onDuplicated = { selectedNoteId = it },
                        onRequestNotificationPermission = onRequestNotificationPermission,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@AnimatedContent,
                    )
                }
            }
        }
    }
}
