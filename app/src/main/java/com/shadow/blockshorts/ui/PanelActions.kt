package com.shadow.blockshorts.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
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
import androidx.core.content.FileProvider
import com.shadow.blockshorts.data.Episode
import com.shadow.blockshorts.data.PanelExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Stable
class PanelActions(
    val busy: State<Boolean>,
    val save: () -> Unit,
    val share: () -> Unit,
    val copyCaption: () -> Unit,
)

/**
 * Save panels to Photos / share panels as images / copy caption,
 * with the storage permission handled automatically on old Android versions.
 */
@Composable
fun rememberPanelActions(episode: Episode, onMessage: (String) -> Unit): PanelActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val busyState = remember { mutableStateOf(false) }
    val pending = remember { mutableStateOf<(() -> Unit)?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val next = pending.value
        pending.value = null
        if (granted && next != null) next() else if (!granted) onMessage("Allow photo access to save panels")
    }

    fun startSave() {
        if (busyState.value) return
        busyState.value = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { PanelExporter.saveAll(context, episode, accent) }
            }
            busyState.value = false
            result
                .onSuccess { count ->
                    if (count == 0) onMessage("Couldn't save panels to Photos")
                    else onMessage("$count panels saved to Photos › Pictures/BlockShorts")
                }
                .onFailure { onMessage("Save failed: ${it.message ?: "unknown error"}") }
        }
    }

    val save: () -> Unit = {
        val legacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
        val missing = legacy && ContextCompat.checkSelfPermission(
            context, Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) != PackageManager.PERMISSION_GRANTED
        if (missing) {
            pending.value = { startSave() }
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            startSave()
        }
    }

    val share: () -> Unit = {
        if (!busyState.value) {
            busyState.value = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { PanelExporter.writeShareFiles(context, episode, accent) }
                }
                val files = result.getOrNull().orEmpty()
                if (files.isEmpty()) {
                    busyState.value = false
                    onMessage("Couldn't prepare panels: ${result.exceptionOrNull()?.message ?: "unknown error"}")
                } else {
                    val uris = ArrayList<Uri>(files.size)
                    files.forEach { file ->
                        runCatching {
                            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        }.getOrNull()?.let { uris.add(it) }
                    }
                    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = "image/jpeg"
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                        putExtra(Intent.EXTRA_TEXT, episode.caption)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val ok = runCatching {
                        context.startActivity(
                            Intent.createChooser(intent, "Share ${uris.size} panels")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }.isSuccess
                    busyState.value = false
                    onMessage(
                        if (ok) "${uris.size} panels shared — pick TikTok (photos), or use Photos if it only takes text"
                        else "Couldn't open the share sheet"
                    )
                }
            }
        }
    }

    val copyCaption: () -> Unit = {
        clipboard.setText(AnnotatedString(episode.caption))
        onMessage("Caption copied — paste it into TikTok")
    }

    return PanelActions(
        busy = busyState,
        save = save,
        share = share,
        copyCaption = copyCaption,
    )
}

