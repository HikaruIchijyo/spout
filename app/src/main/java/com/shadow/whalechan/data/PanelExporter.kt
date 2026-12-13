package com.shadow.whalechan.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Turns the episode into real image files:
 *  - saveAll(): writes every panel into the phone Gallery (Pictures/WhalechanDaily)
 *  - writeShareFiles(): writes JPEGs into cache for ACTION_SEND_MULTIPLE
 *
 * Panels are rendered one at a time and recycled immediately, so exporting
 * never holds five 1080x1920 bitmaps in memory at once.
 */
object PanelExporter {
    private const val ALBUM = "WhalechanDaily"
    private const val QUALITY = 94

    suspend fun saveAll(context: Context, episode: Episode, accent: Int): Int = withContext(Dispatchers.IO) {
        val panels = Panels.build(episode)
        var saved = 0
        panels.indices.forEach { i ->
            val ok = runCatching {
                val bmp = PanelRenderer.render(context, episode, panels, i, accent)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) saveModern(context, episode, i, bmp)
                    else saveLegacy(context, episode, i, bmp)
                } finally {
                    bmp.recycle()
                }
            }.getOrDefault(false)
            if (ok) saved++
        }
        saved
    }

    suspend fun writeShareFiles(context: Context, episode: Episode, accent: Int): List<File> =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "panels/${episode.id}").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val panels = Panels.build(episode)
            panels.indices.mapNotNull { i ->
                runCatching {
                    val bmp = PanelRenderer.render(context, episode, panels, i, accent)
                    try {
                        val file = File(dir, "whalechan_${episode.date}_${i + 1}.jpg")
                        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
                        file
                    } finally {
                        bmp.recycle()
                    }
                }.getOrNull()
            }
        }

    private fun saveModern(context: Context, episode: Episode, index: Int, bmp: Bitmap): Boolean {
        val resolver = context.contentResolver
        val name = "whalechan_${episode.date}_${index + 1}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$ALBUM")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri: Uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: return false
        val wrote = runCatching {
            resolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) } ?: false
        }.getOrDefault(false)
        if (!wrote) {
            runCatching { resolver.delete(uri, null, null) }
            return false
        }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return true
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(context: Context, episode: Episode, index: Int, bmp: Bitmap): Boolean {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            ALBUM
        )
        if (!dir.exists() && !dir.mkdirs()) return false
        val file = File(dir, "whalechan_${episode.date}_${index + 1}.jpg")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/jpeg"), null)
        return true
    }
}
