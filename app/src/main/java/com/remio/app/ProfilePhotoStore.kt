package com.remio.app

import android.content.Context
import android.net.Uri
import java.io.File

object ProfilePhotoStore {

    fun file(context: Context, userId: Long): File =
        File(context.filesDir, "profile_$userId.jpg")

    fun absolutePath(context: Context, userId: Long): String =
        file(context, userId).absolutePath

    fun hasPhoto(context: Context, userId: Long): Boolean {
        val f = file(context, userId)
        return f.exists() && f.length() > 0L
    }

    fun saveFromUri(context: Context, userId: Long, uri: Uri): Boolean {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                file(context, userId).outputStream().use { output -> input.copyTo(output) }
            }
            hasPhoto(context, userId)
        } catch (_: Throwable) {
            false
        }
    }

    fun clear(context: Context, userId: Long) {
        runCatching { file(context, userId).delete() }
    }
}
