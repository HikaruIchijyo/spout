package com.shadow.blockshorts.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.shadow.blockshorts.data.Episode
import com.shadow.blockshorts.data.PanelRenderer
import com.shadow.blockshorts.data.Panels
import com.shadow.blockshorts.ui.components.FilterPill
import com.shadow.blockshorts.ui.components.PillButton
import com.shadow.blockshorts.ui.components.RoundIconButton
import com.shadow.blockshorts.ui.rememberPanelActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full screen TikTok-style carousel: one 9:16 panel at a time, swipe through,
 * tap to show/hide controls. Bitmaps are the same ones exported/shared.
 */
@Composable
fun CarouselScreen(
    episode: Episode,
    startPage: Int = 0,
    onClose: () -> Unit,
    onMessage: (String) -> Unit,
    onMarkPosted: (Boolean) -> Unit,
) {
    val panels = remember(episode.id, episode.createdAt, episode.hook) { Panels.build(episode) }
    val pagerState = rememberPagerState(
        initialPage = startPage.coerceIn(0, panels.lastIndex.coerceAtLeast(0)),
        pageCount = { panels.size }
    )
    val bitmaps: SnapshotStateMap<Int, Bitmap> = remember(episode.id) { mutableStateMapOf() }
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    val accentArgb = accent.toArgb()
    val actions = rememberPanelActions(episode, onMessage)
    var chrome by remember { mutableStateOf(true) }

    LaunchedEffect(pagerState.currentPage, panels.size) {
        val page = pagerState.currentPage
        listOf(page, page + 1).filter { it in panels.indices && bitmaps[it] == null }.forEach { i ->
            val bitmap = withContext(Dispatchers.Default) {
                PanelRenderer.render(context, episode, panels, i, accentArgb)
            }
            bitmaps[i] = bitmap
        }
    }

    ImmersiveBars()

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { chrome = !chrome } }
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val bitmap = bitmaps[page]
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = panels.getOrNull(page)?.label ?: "Panel",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    CircularProgressIndicator(color = accent, strokeWidth = 3.dp)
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
                            "Carousel · ${pagerState.currentPage + 1}/${panels.size}",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFFF5F1E8)
                        )
                        Text(
                            "Swipe · these 9:16 images are what gets saved/shared",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xB3F5F1E8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                        val active = pagerState.currentPage == i
                        Box(
                            Modifier
                                .padding(horizontal = 3.dp)
                                .height(7.dp)
                                .width(if (active) 26.dp else 7.dp)
                                .clip(CircleShape)
                                .background(if (active) accent else Color(0x66F5F1E8))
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
                            text = if (actions.busy.value) "Saving…" else "Save panels",
                            onClick = actions.save,
                            enabled = !actions.busy.value,
                            modifier = Modifier.weight(1f)
                        )
                        PillButton(
                            text = if (actions.busy.value) "Working…" else "Share panels",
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
                        "Save panels puts these images in Photos (Pictures/BlockShorts); Share panels sends them to the share sheet in order. In TikTok: Create › Photos, paste the caption.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xB3F5F1E8)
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
