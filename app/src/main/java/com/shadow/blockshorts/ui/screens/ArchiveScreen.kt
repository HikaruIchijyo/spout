package com.shadow.blockshorts.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shadow.blockshorts.data.Episode
import com.shadow.blockshorts.ui.components.EmptyState
import com.shadow.blockshorts.ui.components.FilterPill
import com.shadow.blockshorts.ui.components.HairlineCard
import com.shadow.blockshorts.ui.components.SectionHeader
import com.shadow.blockshorts.ui.components.TopLevelScreen
import com.shadow.blockshorts.ui.theme.stagger

@Composable
fun ArchiveScreen(
    episodes: List<Episode>,
    onToggleFavorite: (String) -> Unit,
    onMarkPosted: (String, Boolean) -> Unit,
    onCopied: () -> Unit,
    onShared: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    TopLevelScreen(
        title = "Archive",
        subtitle = "${episodes.size} episode${if (episodes.size == 1) "" else "s"} saved",
        eyebrow = "BlockShorts"
    ) {
        if (episodes.isEmpty()) {
            item {
                HairlineCard(Modifier.fillMaxWidth()) {
                    EmptyState(
                        title = "No episodes yet",
                        body = "Generate today's episode on the Today tab. Saved episodes will show up here."
                    )
                }
            }
        } else {
            item { SectionHeader("All episodes") }
            itemsIndexed(episodes, key = { _, e -> e.id }) { index, ep ->
                HairlineCard(Modifier.fillMaxWidth().stagger(index)) {
                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(ep.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(if (ep.posted) "POSTED ON TIKTOK" else "NOT POSTED", style = MaterialTheme.typography.labelSmall, color = if (ep.posted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(ep.hook, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text(ep.sourceTitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text(ep.punchline, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterPill("Copy", selected = false, onClick = { clipboard.setText(AnnotatedString(ep.caption)); onCopied() })
                            FilterPill("Share", selected = false, onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"; putExtra(Intent.EXTRA_TEXT, ep.caption)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share episode"))
                                onShared()
                            })
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterPill(if (ep.posted) "Posted on TikTok" else "Mark posted", selected = ep.posted, onClick = { onMarkPosted(ep.id, !ep.posted) })
                            FilterPill(if (ep.favorite) "Saved" else "Save", selected = ep.favorite, onClick = { onToggleFavorite(ep.id) })
                        }
                    }
                }
            }
        }
    }
}
