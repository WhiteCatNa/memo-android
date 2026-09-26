package com.example.memoapp.data

object NoteCopy {
    fun copiedTitle(title: String): String {
        val trimmed = title.trim()
        return if (trimmed.isBlank()) "" else "$trimmed 副本"
    }
}
