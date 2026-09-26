package com.example.memoapp.data

import java.io.File
import java.net.URI

object NoteImageFiles {
    fun delete(uriString: String) {
        val uri = runCatching { URI(uriString) }.getOrNull() ?: return
        if (uri.scheme != "file") return
        uri.path?.let { File(it).delete() }
    }
}
