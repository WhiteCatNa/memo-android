package com.example.memoapp.data

object SearchQuery {
    fun escape(raw: String): String =
        raw.trim()
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
}
