package com.shadow.whalechan

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shadow.whalechan.data.AppSettings
import com.shadow.whalechan.data.Episode
import com.shadow.whalechan.data.Repo
import com.shadow.whalechan.data.StoryEngine
import com.shadow.whalechan.worker.ensureDailySchedule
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

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repo(app)
    val settings: StateFlow<AppSettings> = repo.settingsFlow()
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _episodes = MutableStateFlow<List<Episode>>(emptyList())
    val episodes: StateFlow<List<Episode>> = _episodes

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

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
        viewModelScope.launch(Dispatchers.IO) {
            val today = StoryEngine.today()
            if (repo.getByDate(today) == null) {
                generateFor(today, replace = false, announce = false)
            } else {
                _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
            }
        }
    }

    fun generateNow() {
        viewModelScope.launch(Dispatchers.IO) {
            generateFor(StoryEngine.today(), replace = true, announce = true)
        }
    }

    private suspend fun generateFor(date: String, replace: Boolean, announce: Boolean) {
        if (_busy.value) return
        _busy.value = true
        try {
            val s = repo.readSettings()
            val seen = repo.getSeenTitles().toMutableSet()
            // when regenerating same day, also avoid current episode's title
            if (replace) repo.getByDate(date)?.let { seen += it.sourceTitle }
            val seed = withContext(Dispatchers.IO) { StoryEngine.findStory(s, seen) }
            val episode = StoryEngine.makeEpisode(seed, s, date, forceFresh = replace)
            val saved = if (replace) repo.replaceForDate(date, episode) else {
                val existing = repo.getByDate(date)
                if (existing == null) repo.replaceForDate(date, episode) else existing
            }
            repo.rememberSeedTitle(seed.title)
            _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
            if (announce) {
                val source = if (seed.source.isNotBlank()) " (${seed.source})" else ""
                _messages.emit("New episode ready$source")
            } else if (replace) {
                _messages.emit("Episode ready")
            }
        } catch (t: Throwable) {
            if (announce) _messages.emit("Couldn't generate episode. Check connection and try again.")
        } finally {
            _busy.value = false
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

    fun notifyCopied() { viewModelScope.launch { _messages.emit("Caption copied") } }
    fun notifyShared() { viewModelScope.launch { _messages.emit("Share sheet opened") } }
}
