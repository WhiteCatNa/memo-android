package com.example.memoapp.data

import androidx.room.Embedded
import androidx.room.Junction
import androidx.room.Relation

data class NoteWithTodos(
    @Embedded val note: NoteEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "noteId",
    )
    val todos: List<TodoItemEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "noteId",
    )
    val images: List<NoteImageEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = NoteTagCrossRef::class,
            parentColumn = "noteId",
            entityColumn = "tagId",
        ),
    )
    val tags: List<TagEntity>,
)
