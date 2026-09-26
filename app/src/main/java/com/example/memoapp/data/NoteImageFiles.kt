package com.example.memoapp.data

import java.io.File
import java.net.URI

object NoteImageFiles {
    fun delete(uriString: String) {
        val uri = runCatching { URI(uriString) }.getOrNull() ?: return
        if (uri.scheme != "file") return
        uri.path?.let { File(it).delete() }
    }

    fun duplicate(uriString: String): String? {
        val uri = runCatching { URI(uriString) }.getOrNull() ?: return null
        if (uri.scheme != "file") return null
        val source = uri.path?.let(::File) ?: return null
        if (!source.isFile) return null
        val parent = source.parentFile ?: return null
        val target = File(parent, "copy_${System.nanoTime()}_${source.name}")
        source.copyTo(target, overwrite = false)
        return target.toURI().toString()
    }
}
