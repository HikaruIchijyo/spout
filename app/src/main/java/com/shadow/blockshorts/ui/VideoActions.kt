package com.shadow.blockshorts.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.core.content.ContextCompat
import com.shadow.blockshorts.data.Episode
import com.shadow.blockshorts.data.VideoExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Stable
class VideoActions(
    val busy: State<Boolean>,
    val save: () -> Unit,
    val share: () -> Unit,
    val copyCaption: () -> Unit,
)

private enum class VideoOp { SAVE, SHARE }

/**
 * Saves the rendered MP4 to Photos, shares it, or copies the caption.
 * Storage permission is only needed on old Android versions.
 */
@Composable
fun rememberVideoActions(episode: Episode, onMessage: (String) -> Unit): VideoActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val busyState = remember { mutableStateOf(false) }
    val pending = remember { mutableStateOf<VideoOp?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val next = pending.value
        pending.value = null
        if (granted && next != null) start(next)
        else if (!granted) onMessage("Allow storage access to save the video")
    }

    fun start(op: VideoOp) {
        if (busyState.value) return
        busyState.value = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = VideoExporter.ensure(context, episode, accent) { }
                    when (op) {
                        VideoOp.SAVE -> {
                            val name = VideoExporter.fileName(episode)
                            val ok = VideoExporter.saveToGallery(context, file, name)
                            if (!ok) throw IllegalStateException("Gallery write failed")
                            "Video saved to Photos › Movies/BlockShorts"
                        }
                        VideoOp.SHARE -> {
                            val uri = VideoExporter.shareUri(context, file)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "video/mp4"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_TEXT, episode.caption)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            val ok = runCatching {
                                context.startActivity(
                                    Intent.createChooser(intent, "Share BlockShorts video")
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.isSuccess
                            if (!ok) throw IllegalStateException("Share sheet unavailable")
                            "Video ready — pick TikTok, Reels or Shorts"
                        }
                    }
                }
            }
            busyState.value = false
            result
                .onSuccess(onMessage)
                .onFailure { onMessage("${if (op == VideoOp.SAVE) "Save" else "Share"} failed: ${it.message ?: "unknown error"}") }
        }
    }

    fun request(op: VideoOp) {
        val legacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
        val missing = legacy && ContextCompat.checkSelfPermission(
            context, Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) != PackageManager.PERMISSION_GRANTED
        if (missing) {
            pending.value = op
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            start(op)
        }
    }

    val save: () -> Unit = { request(VideoOp.SAVE) }
    val share: () -> Unit = { request(VideoOp.SHARE) }
    val copyCaption: () -> Unit = {
        clipboard.setText(AnnotatedString(episode.caption))
        onMessage("Caption copied — paste it with the video")
    }

    return VideoActions(
        busy = busyState,
        save = save,
        share = share,
        copyCaption = copyCaption,
    )
}
