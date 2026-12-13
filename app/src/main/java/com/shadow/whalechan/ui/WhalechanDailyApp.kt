package com.shadow.whalechan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shadow.whalechan.MainViewModel
import com.shadow.whalechan.ui.components.Dest
import com.shadow.whalechan.ui.components.Dock
import com.shadow.whalechan.ui.screens.ArchiveScreen
import com.shadow.whalechan.ui.screens.SettingsScreen
import com.shadow.whalechan.ui.screens.TodayScreen
import com.shadow.whalechan.ui.theme.AccentPalette
import com.shadow.whalechan.ui.theme.AppTheme
import com.shadow.whalechan.ui.theme.DefaultAccent
import com.shadow.whalechan.ui.theme.LocalDockInset
import com.shadow.whalechan.ui.theme.glowBackdrop
import kotlinx.coroutines.flow.collectLatest

@Composable
fun WhalechanDailyApp(vm: MainViewModel) {
    val settings by vm.settings.collectAsState()
    val episodes by vm.episodes.collectAsState()
    val gen by vm.gen.collectAsState()
    val accent = AccentPalette.firstOrNull { it.name == settings.accentName } ?: DefaultAccent
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.messages.collectLatest { msg -> snackbar.showSnackbar(msg) }
    }

    AppTheme(accent = accent, glass = true, reducedMotion = false) {
        val cs = MaterialTheme.colorScheme
        var selected by remember { mutableStateOf(Dest.Today) }
        var fullscreen by remember { mutableStateOf(false) }
        val dockInset = 64.dp + 12.dp + 24.dp

        CompositionLocalProvider(LocalDockInset provides dockInset) {
            Scaffold(
                containerColor = cs.background,
                snackbarHost = { SnackbarHost(snackbar, modifier = Modifier.padding(bottom = dockInset)) }
            ) { _ ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(cs.background)
                        .glowBackdrop(cs.primary, 1f)
                ) {
                    Box(Modifier.fillMaxSize()) {
                        when (selected) {
                            Dest.Today -> TodayScreen(
                                episodes = episodes,
                                gen = gen,
                                scriptOnly = settings.scriptOnly,
                                onGenerate = { vm.generateNow() },
                                onToggleFavorite = { vm.toggleFavorite(it) },
                                onMarkPosted = { id, posted -> vm.markPosted(id, posted) },
                                onMessage = { vm.notify(it) },
                                onFullscreenChange = { fullscreen = it }
                            )
                            Dest.Archive -> ArchiveScreen(
                                episodes = episodes,
                                onToggleFavorite = { vm.toggleFavorite(it) },
                                onMarkPosted = { id, posted -> vm.markPosted(id, posted) },
                                onCopied = { vm.notifyCopied() },
                                onShared = { vm.notifyShared() }
                            )
                            Dest.Settings -> SettingsScreen(
                                settings = settings,
                                busy = gen.busy,
                                onUpdate = { vm.updateSettings(it) },
                                onGenerateNow = { vm.generateNow() }
                            )
                        }
                    }
                    Box(Modifier.align(Alignment.BottomCenter)) {
                        if (!fullscreen) {
                            Dock(selected = selected, onSelect = { selected = it })
                        }
                    }
                }
            }
        }
    }
}
