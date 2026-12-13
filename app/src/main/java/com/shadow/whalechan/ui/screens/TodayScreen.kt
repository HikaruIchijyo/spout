package com.shadow.whalechan.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shadow.whalechan.data.Episode
import com.shadow.whalechan.data.StoryEngine
import com.shadow.whalechan.ui.components.EmptyState
import com.shadow.whalechan.ui.components.FilterPill
import com.shadow.whalechan.ui.components.HairlineCard
import com.shadow.whalechan.ui.components.PillButton
import com.shadow.whalechan.ui.components.SectionHeader
import com.shadow.whalechan.ui.components.TopLevelScreen
import com.shadow.whalechan.ui.theme.stagger

@Composable
fun TodayScreen(
    episodes: List<Episode>,
    busy: Boolean,
    scriptOnly: Boolean,
    onGenerate: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onMarkPosted: (String, Boolean) -> Unit,
    onCopied: () -> Unit,
    onShared: () -> Unit,
) {
    val today = StoryEngine.today()
    val episode = episodes.firstOrNull { it.date == today } ?: episodes.firstOrNull()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    TopLevelScreen(
        title = "Today's episode",
        subtitle = if (episode != null) "Ready for TikTok · ${episode.date}" else "Your daily Whale-chan story",
        eyebrow = "Whalechan Daily"
    ) {
        if (episode == null) {
            item {
                HairlineCard(Modifier.fillMaxWidth()) {
                    EmptyState(
                        title = if (busy) "Making today's episode…" else "No episode yet",
                        body = if (busy) "Finding a story and writing the bit. This takes a few seconds." else "Step 1: tap Generate. Step 2: copy the caption or share. Step 3: post to TikTok and mark it posted.",
                        actionLabel = if (busy) null else "Generate today's episode",
                        onAction = if (busy) null else onGenerate
                    )
                }
            }
        } else {
            item { EpisodeHero(episode = episode, busy = busy, onGenerate = onGenerate) }

            if (!scriptOnly) {
                item { SectionHeader("Panels") }
                item { PanelPager(episode = episode) }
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
                        Text("Source story", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(2.dp))
                        Text(episode.sourceTitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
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
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (episode.posted) "Status: marked as posted on TikTok" else "Status: not posted yet",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (episode.posted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterPill(label = "Copy caption", selected = false, onClick = {
                                clipboard.setText(AnnotatedString(episode.caption))
                                onCopied()
                            })
                            FilterPill(label = "Share", selected = false, onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, episode.caption)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share episode"))
                                onShared()
                            })
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterPill(
                                label = if (episode.posted) "Posted on TikTok" else "Mark posted on TikTok",
                                selected = episode.posted,
                                onClick = { onMarkPosted(episode.id, !episode.posted) }
                            )
                            FilterPill(
                                label = if (episode.favorite) "Saved" else "Save",
                                selected = episode.favorite,
                                onClick = { onToggleFavorite(episode.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeHero(episode: Episode, busy: Boolean, onGenerate: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(Modifier.fillMaxWidth()) {
        Column {
            Text("HOOK", style = MaterialTheme.typography.labelSmall, color = cs.primary)
            Spacer(Modifier.height(6.dp))
            Text(episode.hook, style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                PillButton(text = if (busy) "Generating…" else "Generate new episode", onClick = onGenerate, enabled = !busy)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (busy) "Finding a fresh story and writing a new bit…" else "Makes a fresh episode from current sources. You can post it to TikTok yourself.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PanelPager(episode: Episode) {
    val cs = MaterialTheme.colorScheme
    val panels = buildList {
        add(PanelData(episode.artKeys.getOrNull(0) ?: "whalechan-standard-character-portrait.webp", "HOOK", episode.hook))
        episode.beats.forEachIndexed { i, beat ->
            val art = episode.artKeys.getOrNull((i + 1) % episode.artKeys.coerceAtLeastOne().size)
                ?: episode.artKeys.firstOrNull()
                ?: "whalechan-standard-character-portrait.webp"
            add(PanelData(art, "BEAT ${i + 1}", beat))
        }
        add(PanelData(episode.artKeys.lastOrNull() ?: "whalechan-post-low-power-mode.webp", "PUNCHLINE", episode.punchline))
    }
    val pagerState = rememberPagerState(pageCount = { panels.size })
    Column {
        HorizontalPager(state = pagerState, pageSpacing = 12.dp) { page ->
            PanelCard(panel = panels[page], index = page, total = panels.size)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            repeat(panels.size) { i ->
                val active = pagerState.currentPage == i
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .height(9.dp)
                        .width(if (active) 30.dp else 9.dp)
                        .clip(CircleShape)
                        .background(if (active) cs.primary else cs.onSurface.copy(alpha = 0.25f))
                )
            }
        }
    }
}

private fun List<String>.coerceAtLeastOne(): List<String> = if (isEmpty()) listOf("whalechan-standard-character-portrait.webp") else this

private data class PanelData(val artKey: String, val label: String, val text: String)

@Composable
private fun PanelCard(panel: PanelData, index: Int, total: Int) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val bitmap = remember(panel.artKey) {
        runCatching {
            context.assets.open("art/${panel.artKey}").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
    HairlineCard(Modifier.fillMaxWidth(), padding = 0.dp) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(0.78f)) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = panel.label,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(Modifier.fillMaxSize().background(cs.surfaceContainerHighest))
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color(0xCC0B0C0F)), startY = 0f))
                )
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(panel.label, style = MaterialTheme.typography.labelSmall, color = cs.primary)
                    Spacer(Modifier.height(4.dp))
                    Text(panel.text, style = MaterialTheme.typography.titleMedium, color = Color(0xFFF5F1E8), maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.align(Alignment.TopEnd).padding(12.dp).clip(CircleShape).background(Color(0x990B0C0F)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text("${index + 1}/$total", style = MaterialTheme.typography.labelSmall, color = Color(0xFFF5F1E8))
                }
            }
        }
    }
}
