package com.example.memoapp.data

import androidx.room.Embedded
import androidx.room.Junction
import androidx.room.Relation

data class NoteWithTags(
    @Embedded val note: NoteEntity,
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
    @Relation(
        parentColumn = "id",
        entityColumn = "noteId",
    )
    val todos: List<TodoItemEntity> = emptyList(),
    @Relation(
        parentColumn = "id",
        entityColumn = "noteId",
    )
    val images: List<NoteImageEntity> = emptyList(),
)
