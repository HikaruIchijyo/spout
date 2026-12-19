package com.shadow.blockshorts.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Caches, saves and shares the MP4 produced by [VideoRenderer]. */
object VideoExporter {
    private const val ALBUM = "BlockShorts"
    private val locks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    fun fileFor(context: Context, episode: Episode): File =
        File(context.cacheDir, "video/${episode.id}.mp4")

    /** Returns an already-rendered MP4, or renders it once and caches it. */
    suspend fun ensure(
        context: Context,
        episode: Episode,
        accent: Int? = null,
        narration: Narrator.WavPcm? = null,
        onProgress: (Float) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        val lock = locks.getOrPut(episode.id) { Any() }
        synchronized(lock) {
            val cached = fileFor(context, episode)
            if (VideoRenderer.isPlayable(cached)) {
                onProgress(1f)
                cached
            } else {
                runCatching { cached.delete() }
                VideoRenderer.renderBlocking(context, episode, accent, narration, onProgress)
            }
        }
    }

    suspend fun thumbnail(file: File): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.getFrameAtTime(250_000L)
            } finally {
                retriever.release()
            }
        }.getOrNull()
    }

    /** Copies the MP4 into Photos › Movies/BlockShorts. */
    suspend fun saveToGallery(context: Context, file: File, name: String): Boolean = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() < 1024L) return@withContext false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$ALBUM")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri: Uri = resolver.insert(
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values
            ) ?: return@withContext false
            val wrote = runCatching {
                resolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { it.copyTo(out) }
                } != null
            }.getOrDefault(false)
            if (!wrote) {
                runCatching { resolver.delete(uri, null, null) }
                return@withContext false
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), ALBUM)
            if (!dir.exists() && !dir.mkdirs()) return@withContext false
            val target = File(dir, name)
            val copied = runCatching {
                FileOutputStream(target).use { out -> file.inputStream().use { it.copyTo(out) } }
            }.isSuccess
            if (!copied) return@withContext false
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("video/mp4"), null)
            true
        }
    }

    fun shareUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun fileName(episode: Episode): String = "blockshorts_${episode.date.replace('-', '_')}.mp4"
}
