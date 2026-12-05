package com.jarvis.remote.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Stores generated and edited bitmaps locally in app-private storage so gallery items survive restarts. */
class LocalImageStore(private val context: Context) {
    private val dir: File
        get() = File(context.filesDir, "generated_images").apply { if (!exists()) mkdirs() }

    suspend fun saveBitmap(fileName: String, bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val outFile = File(dir, safeName)
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        safeName
    }

    suspend fun loadBitmap(fileName: String): Bitmap? = withContext(Dispatchers.IO) {
        if (fileName.isBlank()) return@withContext null
        val file = File(dir, fileName)
        if (!file.exists()) return@withContext null
        BitmapFactory.decodeFile(file.absolutePath)
    }

    suspend fun deleteBitmap(fileName: String) = withContext(Dispatchers.IO) {
        if (fileName.isBlank()) return@withContext
        File(dir, fileName).delete()
    }
}
