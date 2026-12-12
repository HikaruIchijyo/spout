package com.shadow.whalechan

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shadow.whalechan.data.AppSettings
import com.shadow.whalechan.data.Episode
import com.shadow.whalechan.data.Repo
import com.shadow.whalechan.data.StoryEngine
import com.shadow.whalechan.worker.ensureDailySchedule
import com.shadow.whalechan.worker.runNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
        }
    }

    fun ensureToday() {
        viewModelScope.launch(Dispatchers.IO) {
            val s = settings.value
            val today = StoryEngine.today()
            if (repo.getByDate(today) == null) {
                generateFor(today, s)
            } else {
                _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
            }
        }
    }

    fun generateNow() {
        viewModelScope.launch(Dispatchers.IO) {
            val s = settings.value
            generateFor(StoryEngine.today(), s)
        }
    }

    private suspend fun generateFor(date: String, s: AppSettings) {
        _busy.value = true
        try {
            val last = runCatching { repo.getLastSeedTitle() }.getOrDefault("")
            val seed = withContext(Dispatchers.IO) { StoryEngine.findStory(s, last) }
            val episode = StoryEngine.makeEpisode(seed, s, date)
            repo.upsert(episode)
            runCatching { repo.setLastSeedTitle(seed.title) }
            _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
        } finally {
            _busy.value = false
        }
    }

    fun toggleFavorite(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.toggleFavorite(id)
            _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
        }
    }

    fun markPosted(id: String, posted: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.markPosted(id, posted)
            _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            repo.updateSettings(transform)
            val s = settings.value.let(transform)
            ensureDailySchedule(getApplication(), s.deliveryHour, s.deliveryMinute)
        }
    }

    fun scheduleNow() {
        runNow(getApplication())
    }
}
