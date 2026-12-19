package com.shadow.blockshorts.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shadow.blockshorts.GenState
import com.shadow.blockshorts.data.Episode
import com.shadow.blockshorts.data.StoryEngine
import com.shadow.blockshorts.data.VideoExporter
import com.shadow.blockshorts.ui.VideoActions
import com.shadow.blockshorts.ui.components.EmptyState
import com.shadow.blockshorts.ui.components.FilterPill
import com.shadow.blockshorts.ui.components.HairlineCard
import com.shadow.blockshorts.ui.components.PillButton
import com.shadow.blockshorts.ui.components.SectionHeader
import com.shadow.blockshorts.ui.components.TopLevelScreen
import com.shadow.blockshorts.ui.rememberVideoActions
import com.shadow.blockshorts.ui.theme.stagger
import com.shadow.blockshorts.ui.theme.tap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.max

@Composable
fun TodayScreen(
    episodes: List<Episode>,
    gen: GenState,
    scriptOnly: Boolean,
    onGenerate: (String?) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onMarkPosted: (String, Boolean) -> Unit,
    onMessage: (String) -> Unit,
    onFullscreenChange: (Boolean) -> Unit = {},
) {
    var idea by remember { mutableStateOf("") }
    val today = StoryEngine.today()
    val episode = episodes.firstOrNull { it.date == today } ?: episodes.firstOrNull()
    val context = LocalContext.current
    var videoOpen by remember { mutableStateOf(false) }
    // Hoisted out of the list so a save/share keeps running if the card scrolls away.
    val actions = episode?.let { rememberVideoActions(it, onMessage) }

    LaunchedEffect(videoOpen) { onFullscreenChange(videoOpen) }

    Box(Modifier.fillMaxSize()) {
        TopLevelScreen(
            title = "Today's episode",
            subtitle = if (episode != null) "Ready to post · ${episode.date}" else "Your daily blocky story",
            eyebrow = "BlockShorts"
        ) {
            item {
                HairlineCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Make a short", style = MaterialTheme.typography.titleMedium)
                        Text("Type your own story idea, or leave it empty for today's auto prompt.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(
                            value = idea,
                            onValueChange = { idea = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Your idea (optional)") },
                            minLines = 2
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton(text = if (idea.isBlank()) "Generate today's story" else "Make from my idea", onClick = { onGenerate(idea.ifBlank { null }) }, enabled = !gen.busy)
                        }
                    }
                }
            }
            if (episode == null) {
                item {
                    if (gen.busy) GenerationStatus(gen) else HairlineCard(Modifier.fillMaxWidth()) { EmptyState(title = "No episode yet", body = "Generate an animated blocky MP4 short + caption, ready to save.", actionLabel = "Generate", onAction = { onGenerate(null) }) }
                }
            } else {
                item { EpisodeHero(episode = episode, gen = gen, onGenerate = { onGenerate(null) }) }

                if (gen.busy) item { GenerationStatus(gen) }

                if (!scriptOnly) {
                    item {
                        SectionHeader("Animated video", action = {
                            FilterPill("Full screen", selected = false, onClick = { videoOpen = true })
                        })
                    }
                    item {
                        VideoPreviewCard(episode = episode) { videoOpen = true }
                    }
                    item {
                        Text("A real 9:16 MP4, 5 animated beats. Tap to play, then save or share it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                    }
                }

                item { SectionHeader("Post") }
                item {
                    if (actions != null) PostCard(episode, actions, onToggleFavorite, onMarkPosted)
                }

                item { SectionHeader("Story beats") }
                item {
                    HairlineCard(Modifier.fillMaxWidth().stagger(1)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            episode.beats.forEachIndexed { i, beat ->
                                Column {
                                    Text("BEAT ${i + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.height(2.dp))
                                    Text(beat, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }

                item { SectionHeader("Punchline") }
                item {
                    HairlineCard(Modifier.fillMaxWidth().stagger(2)) {
                        Column {
                            Text(episode.punchline, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                if (episode.isIdea) "Source: Your idea" else "Source: Daily prompt",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(buildString { if (episode.isPart) append("${episode.partLabel} · "); append(episode.sourceTitle) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (episode.sourceUrl.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                FilterPill(label = "Open source link", selected = false, onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(episode.sourceUrl)))
                                    }
                                })
                            }
                        }
                    }
                }

                item { SectionHeader("Caption & hashtags") }
                item {
                    HairlineCard(Modifier.fillMaxWidth().stagger(3)) {
                        Column {
                            Text(episode.caption, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Copy the caption and post it with the saved video.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (videoOpen && episode != null) {
            VideoScreen(
                episode = episode,
                onClose = { videoOpen = false },
                onMessage = onMessage,
                onMarkPosted = { posted -> onMarkPosted(episode.id, posted) }
            )
        }
    }
}

@Composable
private fun SourceBadge(idea: Boolean) {
    val cs = MaterialTheme.colorScheme
    Text(
        if (idea) "Your idea" else "Auto prompt",
        style = MaterialTheme.typography.labelSmall,
        color = cs.primary,
        modifier = Modifier
            .clip(CircleShape)
            .background(cs.primary.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun EpisodeHero(episode: Episode, gen: GenState, onGenerate: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("HOOK", style = MaterialTheme.typography.labelSmall, color = cs.primary)
                    SourceBadge(idea = episode.isIdea)
                }
                Text(
                    "made ${timeOf(episode.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(episode.hook, style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                PillButton(
                    text = if (gen.busy) "Generating…" else "Generate new episode",
                    onClick = onGenerate,
                    enabled = !gen.busy
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (gen.busy) "Working… progress and time are shown below." else "Makes a fresh video from today's sources and replaces today's episode.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GenerationStatus(gen: GenState) {
    val cs = MaterialTheme.colorScheme
    val elapsed by produceState(0L, gen.busy, gen.startedAt) {
        if (!gen.busy) {
            value = 0L
            return@produceState
        }
        while (gen.busy) {
            value = (android.os.SystemClock.elapsedRealtime() - gen.startedAt).coerceAtLeast(0L)
            delay(100)
        }
    }
    val shown by animateFloatAsState(
        targetValue = gen.progress.coerceIn(0f, 1f),
        animationSpec = tween(450),
        label = "gen-progress"
    )
    val seconds = (elapsed / 1000).toInt()
    val elapsedLabel = "%d:%02d elapsed".format(Locale.US, seconds / 60, seconds % 60)
    val eta = when {
        !gen.busy -> 0
        shown >= 0.99f -> 0
        shown < 0.08f -> -1
        else -> max(1, (seconds * (1f - shown) / shown).toInt())
    }

    HairlineCard(Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(gen.stage.ifBlank { "Generating…" }, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text("${(shown * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = cs.primary)
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { shown },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = cs.primary,
                trackColor = cs.surfaceContainerHighest
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    elapsedLabel,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant
                )
                Text(
                    when {
                        eta < 0 -> "estimating…"
                        eta == 0 -> "almost done"
                        else -> "≈ ${eta}s left"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PostCard(
    episode: Episode,
    actions: VideoActions,
    onToggleFavorite: (String) -> Unit,
    onMarkPosted: (String, Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(Modifier.fillMaxWidth()) {
        Column {
            Text("SAVE → POST → TRACK", style = MaterialTheme.typography.labelSmall, color = cs.primary)
            Spacer(Modifier.height(6.dp))
            Text(
                "Save video puts the MP4 in Photos › Movies/BlockShorts. Share sends the video straight to TikTok, Reels or Shorts; paste the caption there.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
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
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterPill(label = "Copy caption", selected = false, onClick = actions.copyCaption)
                FilterPill(
                    label = if (episode.posted) "Posted ✓" else "Mark posted",
                    selected = episode.posted,
                    onClick = { onMarkPosted(episode.id, !episode.posted) }
                )
                FilterPill(
                    label = if (episode.favorite) "Saved" else "Save",
                    selected = episode.favorite,
                    onClick = { onToggleFavorite(episode.id) }
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (episode.posted) "Marked as posted (a local tracker, not an upload)." else "“Mark posted” only tracks that you posted it — the app never uploads for you.",
                style = MaterialTheme.typography.bodySmall,
                color = if (episode.posted) cs.primary else cs.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun VideoPreviewCard(episode: Episode, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(null, episode.id) {
        value = withContext(Dispatchers.IO) {
            val file = VideoExporter.ensure(context, episode, cs.primary.toArgb()) { }
            VideoExporter.thumbnail(file)
        }
    }

    HairlineCard(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(9f / 16f)
                .clip(MaterialTheme.shapes.large)
                .tap(Role.Button) { onOpen() },
            contentAlignment = Alignment.Center
        ) {
            val bitmap = thumb
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Animated short preview",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(Modifier.fillMaxSize().background(cs.surfaceContainerHighest))
            }
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)),
                Alignment.Center
            ) {
                Text("▶", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            }
            Text(
                "00:15 · 5 beats",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)
            )
        }
    }
}

private fun timeOf(timestamp: Long): String =
    runCatching {
        val fmt = java.text.SimpleDateFormat("HH:mm", Locale.US)
        fmt.format(java.util.Date(timestamp))
    }.getOrDefault("just now")
