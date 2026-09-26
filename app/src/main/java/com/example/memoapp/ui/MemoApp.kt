package com.example.memoapp.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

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
        if (currentNoteId == null) {
            NoteListScreen(
                viewModel = viewModel,
                onOpenNote = { selectedNoteId = it },
            )
        } else {
            NoteEditorScreen(
                viewModel = viewModel,
                noteId = currentNoteId,
                onBack = { selectedNoteId = null },
                onDuplicated = { selectedNoteId = it },
                onRequestNotificationPermission = onRequestNotificationPermission,
            )
        }
    }
}
