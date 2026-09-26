package com.example.memoapp.data

data class RestorableNote(
    val note: NoteEntity,
    val todos: List<TodoItemEntity>,
    val images: List<NoteImageEntity>,
    val tagIds: List<Long>,
)
