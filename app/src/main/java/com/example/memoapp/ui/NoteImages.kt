package com.example.memoapp.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileInputStream
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun copyImageToNoteFolder(context: Context, noteId: Long, source: Uri): String =
    withContext(Dispatchers.IO) {
        val imageDir = File(context.filesDir, "note_images").apply { mkdirs() }
        val target = File(imageDir, "note_${noteId}_${System.currentTimeMillis()}.image")
        context.contentResolver.openInputStream(source).use { input ->
            requireNotNull(input) { "无法打开所选图片" }
            target.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        Uri.fromFile(target).toString()
    }

internal fun deleteLocalImageFile(uriString: String) {
    val uri = Uri.parse(uriString)
    if (uri.scheme == "file") {
        uri.path?.let { File(it).delete() }
    }
}

internal fun decodeImageBitmap(
    context: Context,
    uriString: String,
    maxDimension: Int = 1600,
): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openImageStream(context, uriString)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return openImageStream(context, uriString)?.use {
        BitmapFactory.decodeStream(it, null, options)
    }?.asImageBitmap()
}

private fun openImageStream(context: Context, uriString: String) =
    Uri.parse(uriString).let { uri ->
        if (uri.scheme == "file") {
            uri.path?.let { FileInputStream(File(it)) }
        } else {
            context.contentResolver.openInputStream(uri)
        }
    }

private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
    var sampleSize = 1
    while (width / sampleSize > maxDimension || height / sampleSize > maxDimension) {
        sampleSize *= 2
    }
    return sampleSize
}

internal fun formatShortTime(timeMillis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timeMillis))

internal fun formatFullTime(timeMillis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timeMillis))
