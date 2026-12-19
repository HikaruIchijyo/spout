package com.shadow.blockshorts.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.VideoView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.shadow.blockshorts.data.Episode
import com.shadow.blockshorts.data.Panels
import com.shadow.blockshorts.data.VideoExporter
import com.shadow.blockshorts.ui.components.FilterPill
import com.shadow.blockshorts.ui.components.PillButton
import com.shadow.blockshorts.ui.components.RoundIconButton
import com.shadow.blockshorts.ui.theme.VideoInk
import com.shadow.blockshorts.ui.theme.VideoInkDim
import com.shadow.blockshorts.ui.theme.VideoInkGhost
import com.shadow.blockshorts.ui.rememberVideoActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** Full-screen player for the animated short, with save/share/caption actions. */
@Composable
fun VideoScreen(
    episode: Episode,
    onClose: () -> Unit,
    onMessage: (String) -> Unit,
    onMarkPosted: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    val panels = remember(episode.id) { Panels.build(episode) }
    val actions = rememberVideoActions(episode, onMessage)

    var chrome by remember { mutableStateOf(true) }
    var file by remember(episode.id) { mutableStateOf<File?>(null) }
    var error by remember(episode.id) { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableStateOf(0L) }
    val player = remember { mutableStateOf<VideoView?>(null) }
    val loadedPath = remember { mutableStateOf<String?>(null) }

    LaunchedEffect(episode.id) {
        val result = withContext(Dispatchers.IO) {
            runCatching { VideoExporter.ensure(context, episode, accent.toArgb()) { } }
        }
        result.onSuccess { file = it }
        result.onFailure { error = it.message ?: "unknown error" }
    }
    LaunchedEffect(file) {
        while (file != null) {
            position = (player.value?.currentPosition ?: 0).toLong()
            delay(250)
        }
    }

    val beat = (position / 3000L).toInt().coerceIn(0, panels.lastIndex.coerceAtLeast(0))
    ImmersiveBars()

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { chrome = !chrome } }
    ) {
        val mp4 = file
        if (mp4 != null && error == null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setOnPreparedListener { media ->
                            media.isLooping = true
                            playing = true
                            media.start()
                        }
                        setOnErrorListener { _, _, _ ->
                            error = "This video couldn't be played"
                            true
                        }
                        player.value = this
                    }
                },
                update = { view ->
                    val path = mp4.absolutePath
                    if (loadedPath.value != path) {
                        loadedPath.value = path
                        view.setVideoPath(path)
                    }
                }
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (error == null) {
                    CircularProgressIndicator(color = accent, strokeWidth = 3.dp)
                } else {
                    Text(
                        if (file != null) "The video couldn't be played. $error"
                        else "Couldn't make the video: $error",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VideoInk,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            AnimatedVisibility(visible = chrome) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RoundIconButton(onClick = onClose) {
                        Text("✕", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(
                            "Animated short · ${beat + 1}/${panels.size}",
                            style = MaterialTheme.typography.titleMedium,
                            color = VideoInk
                        )
                        Text(
                            panels.getOrNull(beat)?.text.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = VideoInkDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    RoundIconButton(onClick = {
                        val view = player.value ?: return@RoundIconButton
                        if (playing) view.pause() else view.start()
                        playing = !playing
                    }) {
                        Text(
                            if (playing) "❚❚" else "▶",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            if (chrome) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    panels.indices.forEach { i ->
                        Box(
                            Modifier
                                .padding(horizontal = 3.dp)
                                .background(if (i == beat) accent else VideoInkGhost)
                                .padding(horizontal = if (i == beat) 13.dp else 3.5.dp)
                                .padding(vertical = 3.5.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = chrome) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(
                            text = if (actions.busy.value) "Saving…" else "Save video",
                            onClick = actions.save,
                            enabled = !actions.busy.value,
                            modifier = Modifier.weight(1f)
                        )
                        PillButton(
                            text = if (actions.busy.value) "Working…" else "Share video",
                            onClick = actions.share,
                            enabled = !actions.busy.value,
                            tonal = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterPill("Copy caption", selected = false, onClick = actions.copyCaption)
                        FilterPill(
                            label = if (episode.posted) "Posted ✓" else "Mark posted",
                            selected = episode.posted,
                            onClick = { onMarkPosted(!episode.posted) }
                        )
                    }
                    Text(
                        "Save puts the MP4 in Photos (Movies/BlockShorts). Share sends the video to TikTok, Reels or Shorts; paste the caption there.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VideoInkDim
                    )
                }
            }
        }
    }
}

@Composable
private fun ImmersiveBars() {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val activity = view.context.findActivity()
        if (activity == null) {
            onDispose { }
        } else {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
