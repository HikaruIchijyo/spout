package com.shadow.spout

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shadow.spout.data.AppSettings
import com.shadow.spout.data.Episode
import com.shadow.spout.data.Repo
import com.shadow.spout.data.StoryEngine
import com.shadow.spout.worker.ensureDailySchedule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GenState(
    val busy: Boolean = false,
    val stage: String = "",
    val progress: Float = 0f,
    val startedAt: Long = 0L,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repo(app)
    val settings: StateFlow<AppSettings> = repo.settingsFlow()
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _episodes = MutableStateFlow<List<Episode>>(emptyList())
    val episodes: StateFlow<List<Episode>> = _episodes

    private val _gen = MutableStateFlow(GenState())
    val gen: StateFlow<GenState> = _gen

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        refresh()
        viewModelScope.launch {
            runCatching {
                val s = repo.readSettings()
                ensureDailySchedule(getApplication(), s.deliveryHour, s.deliveryMinute)
            }
        }
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
        }
    }

    fun ensureToday() {
        if (_gen.value.busy) return
        viewModelScope.launch {
            val today = StoryEngine.today()
            val existing = withContext(Dispatchers.IO) { repo.getByDate(today) }
            if (existing == null) {
                generateFor(today, replace = false, announce = false)
            } else {
                _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
            }
        }
    }

    fun generateNow() {
        if (_gen.value.busy) return
        viewModelScope.launch {
            generateFor(StoryEngine.today(), replace = true, announce = true)
        }
    }

    private fun setStage(progress: Float, stage: String) {
        _gen.value = _gen.value.copy(busy = true, progress = progress, stage = stage)
    }

    private suspend fun generateFor(date: String, replace: Boolean, announce: Boolean) {
        if (_gen.value.busy) return
        _gen.value = GenState(busy = true, stage = "Reading sources…", progress = 0.04f, startedAt = System.currentTimeMillis())
        try {
            val s = repo.readSettings()
            val seen = repo.getSeenTitles().toMutableSet()
            if (replace) {
                withContext(Dispatchers.IO) { repo.getByDate(date) }?.let { seen += it.sourceTitle }
            }

            val seed = StoryEngine.findStory(s, seen) { progress, stage -> setStage(progress, stage) }
            val usedFallback = seed.isFallback

            setStage(0.56f, "Writing the Spout bit…")
            val recentScripts = withContext(Dispatchers.IO) { repo.getScriptHistory() }
            val usedArt = withContext(Dispatchers.IO) { repo.getArtHistory() }
            val episode = withContext(Dispatchers.Default) {
                StoryEngine.makeEpisode(
                    seed = seed,
                    settings = s,
                    date = date,
                    forceFresh = replace,
                    recentScriptIds = recentScripts,
                    usedArtKeys = usedArt,
                )
            }

            setStage(0.78f, "Assembling the panels…")
            val saved = withContext(Dispatchers.IO) {
                if (replace) {
                    repo.replaceForDate(date, episode)
                } else {
                    repo.getByDate(date) ?: repo.replaceForDate(date, episode)
                }
            }
            withContext(Dispatchers.IO) {
                repo.rememberSeedTitle(seed.title)
                repo.rememberScriptIds(episode.scriptIds)
                repo.rememberArtKeys(episode.artKeys)
            }

            setStage(0.92f, "Saving the episode…")
            _episodes.value = withContext(Dispatchers.IO) {
                repo.loadEpisodes().sortedByDescending { it.createdAt }
            }
            _gen.value = _gen.value.copy(busy = false, progress = 1f, stage = "Ready")

            if (announce) {
                val time = android.text.format.DateFormat.format("HH:mm", saved.createdAt).toString()
                val source = when {
                    usedFallback -> "Spout's joke bank (sources unavailable)"
                    seed.source.isNotBlank() -> seed.source
                    else -> "Spout"
                }
                _messages.emit("New episode at $time · $source")
            }
        } catch (t: Throwable) {
            _gen.value = GenState()
            if (announce) _messages.emit("Couldn't generate an episode. Check your connection and try again.")
        } finally {
            _gen.value = GenState()
        }
    }

    fun toggleFavorite(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = repo.toggleFavorite(id)
            _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
            if (updated != null) _messages.emit(if (updated.favorite) "Saved to favorites" else "Removed from favorites")
        }
    }

    fun markPosted(id: String, posted: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = repo.markPosted(id, posted)
            _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
            if (updated != null) _messages.emit(if (updated.posted) "Marked as posted on TikTok" else "Marked as not posted")
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.updateSettings(transform)
            val s = repo.readSettings()
            ensureDailySchedule(getApplication(), s.deliveryHour, s.deliveryMinute)
        }
    }

    fun notify(message: String) {
        viewModelScope.launch { _messages.emit(message) }
    }

    fun notifyCopied() = notify("Caption copied")
    fun notifyShared() = notify("Share sheet opened")
}
