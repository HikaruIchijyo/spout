package com.shadow.blockshorts.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shadow.blockshorts.data.AppSettings
import com.shadow.blockshorts.ui.components.FilterPill
import com.shadow.blockshorts.ui.components.HairlineCard
import com.shadow.blockshorts.ui.components.PillButton
import com.shadow.blockshorts.ui.components.SectionHeader
import com.shadow.blockshorts.ui.components.TopLevelScreen
import com.shadow.blockshorts.ui.theme.AccentPalette

@Composable
fun SettingsScreen(
    settings: AppSettings,
    busy: Boolean,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onGenerateNow: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    TopLevelScreen(
        title = "Settings",
        subtitle = "Make daily story shorts yours",
        eyebrow = "BlockShorts"
    ) {
        item { SectionHeader("Daily delivery") }
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column {
                    Text("Delivery time", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text("Drops a fresh story around this time.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(7 to 0, 9 to 0, 12 to 0, 18 to 0).forEach { (h, m) ->
                            val label = "%02d:%02d".format(h, m)
                            FilterPill(label = label, selected = settings.deliveryHour == h && settings.deliveryMinute == m, onClick = {
                                onUpdate { it.copy(deliveryHour = h, deliveryMinute = m) }
                            })
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    PillButton(text = if (busy) "Generating…" else "Generate now", onClick = onGenerateNow, enabled = !busy)
                    Spacer(Modifier.height(8.dp))
                    Text("Generates a fresh episode for today and saves it. You'll see a confirmation message.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }

        item { SectionHeader("Language") }
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column {
                    Text("Episode language", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterPill("English", selected = settings.language == "en", onClick = { onUpdate { it.copy(language = "en") } })
                        FilterPill("中文", selected = settings.language == "zh", onClick = { onUpdate { it.copy(language = "zh") } })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Language applies to newly generated episodes.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }

        item { SectionHeader("Story parts") }
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column {
                    Text("Parts per story", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text("Generate a full story split into parts. Each part is a separate ~15s video with PART n/N on the thumbnail.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1,2,3,4).forEach { n ->
                            FilterPill(
                                label = if (n == 1) "1 (single)" else "$n parts",
                                selected = settings.storyParts == n,
                                onClick = { onUpdate { it.copy(storyParts = n) } }
                            )
                        }
                    }
                }
            }
        }

        item { SectionHeader("How it works") }
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Text("Leave the idea blank for a daily auto prompt, or type your own idea on the Today tab. The app writes a short 5-beat story and renders original blocky 9:16 frames you can save or share. With parts enabled, it generates one MP4 per part so you can post them in order.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
        }

        item { SectionHeader("Format") }
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                SwitchRow("Script only (hide panel images)", settings.scriptOnly) { v -> onUpdate { it.copy(scriptOnly = v) } }
                Spacer(Modifier.height(4.dp))
                Text("Frames are original blocky scenes. Script-only mode hides images and shows the text beats.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }

        item { SectionHeader("Accent") }
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column {
                    Text("Theme accent", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccentPalette.take(5).forEach { a ->
                            FilterPill(a.name, selected = settings.accentName == a.name, onClick = { onUpdate { it.copy(accentName = a.name) } })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccentPalette.drop(5).forEach { a ->
                            FilterPill(a.name, selected = settings.accentName == a.name, onClick = { onUpdate { it.copy(accentName = a.name) } })
                        }
                    }
                }
            }
        }

        item { SectionHeader("How it works") }
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("1. Generate an episode (or wait for the daily schedule).", style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                    Text("2. Copy the caption or share it.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                    Text("3. Post to TikTok yourself, then tap “Mark posted on TikTok”.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text("“Posted” is only a local tracker in this app — it does not auto-post to TikTok.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }

        item { SectionHeader("About") }
        item {
            HairlineCard(Modifier.fillMaxWidth()) {
                Column {
                    Text("BlockShorts", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text("A daily dev-humor story for TikTok. Finds a story, writes a bit, assembles panels.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text("BlockShorts turns a story idea (or a daily auto prompt) into a 5-beat short with original blocky 9:16 frames. No AI key. Nothing posts automatically.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text("Version 0.0.1-dev · com.shadow.blockshorts", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = SwitchDefaults.colors(
                checkedTrackColor = cs.primary,
                checkedThumbColor = cs.onPrimary,
                uncheckedTrackColor = cs.surfaceContainerHighest,
                uncheckedThumbColor = cs.onSurfaceVariant
            )
        )
    }
}
