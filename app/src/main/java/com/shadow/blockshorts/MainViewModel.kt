package com.shadow.blockshorts

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shadow.blockshorts.data.AppSettings
import com.shadow.blockshorts.data.Episode
import com.shadow.blockshorts.data.Narrator
import com.shadow.blockshorts.data.OnlineNarrator
import com.shadow.blockshorts.data.Repo
import com.shadow.blockshorts.data.StoryEngine
import com.shadow.blockshorts.data.VideoExporter
import com.shadow.blockshorts.data.VideoRenderer
import com.shadow.blockshorts.worker.ensureDailySchedule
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

    fun generateNow() { generateNow(null) }

    fun generateNow(idea: String?) {
        if (_gen.value.busy) return
        viewModelScope.launch {
            generateFor(StoryEngine.today(), replace = true, announce = true, idea = idea?.trim()?.takeIf { it.isNotEmpty() })
        }
    }

    private fun setStage(progress: Float, stage: String) {
        _gen.value = _gen.value.copy(busy = true, progress = progress, stage = stage)
    }

    private suspend fun generateFor(date: String, replace: Boolean, announce: Boolean, idea: String? = null) {
        if (_gen.value.busy) return
        _gen.value = GenState(busy = true, stage = "Picking a story…", progress = 0.08f, startedAt = android.os.SystemClock.elapsedRealtime())
        try {
            val s = repo.readSettings()
            val seen = repo.getSeenTitles().toMutableSet()
            if (replace) {
                withContext(Dispatchers.IO) { repo.getByDate(date) }?.let { seen += it.sourceTitle }
            }
            val seed = if (idea != null) com.shadow.blockshorts.data.StorySeed(title = idea, source = "Your idea", kind = "idea")
            else StoryEngine.findStory(s, seen) { progress, stage -> setStage(progress, stage) }

            setStage(0.46f, "Writing the script…")
            val recentScripts = withContext(Dispatchers.IO) { repo.getScriptHistory() }
            val usedArt = withContext(Dispatchers.IO) { repo.getArtHistory() }
            val partsWanted = s.storyParts.coerceIn(1, 4)
            val episodes = withContext(Dispatchers.Default) {
                if (partsWanted > 1 || seed.kind == "idea") {
                    StoryEngine.generateSeries(seed.title, recentScripts, date, if (seed.kind == "idea" || partsWanted > 1) partsWanted else 1).map {
                        it.copy(sourceTitle = seed.title, sourceUrl = seed.url, seedKind = if (seed.kind == "joke") "auto" else seed.kind)
                    }
                } else {
                    listOf(StoryEngine.makeEpisode(seed = seed, settings = s, date = date, forceFresh = replace, recentScriptIds = recentScripts, usedArtKeys = usedArt))
                }
            }

            val total = episodes.size.coerceAtLeast(1)
            episodes.forEachIndexed { idx, ep ->
                val base = 0.35f + (idx.toFloat() / total) * 0.60f
                val label = if (ep.isPart) "Part ${ep.partIndex}/${ep.partCount}" else "episode"
                setStage(base, "Recording narration ($label)…")
                val app = getApplication<android.app.Application>()
                val narration = runCatching { OnlineNarrator.synthesize(app, ep, s) }.getOrNull()
                    ?: runCatching { Narrator.synthesize(app, ep, s) }.getOrNull()

                setStage(base + 0.08f / total, "Rendering video ($label)…")
                withContext(Dispatchers.IO) {
                    VideoExporter.ensure(app, ep, VideoRenderer.resolveAccent(app), narration) { p ->
                        setStage(base + (0.60f / total) * (0.2f + 0.8f * p), "Rendering video ($label)…")
                    }
                }
                withContext(Dispatchers.IO) {
                    if (!ep.isPart) {
                        // single video: keep one episode per date
                        if (replace) repo.deleteByDate(date)
                        repo.replaceForDate(date, ep)
                    } else {
                        // parts: remove older parts for same series/date on first part, then upsert
                        if (idx == 0 && replace) {
                            // clear anything previously generated for today (single or old parts)
                            val keep = repo.loadEpisodes().filterNot { it.date == date }
                            repo.saveEpisodes(keep)
                        }
                        repo.upsert(ep)
                    }
                    repo.rememberSeedTitle(seed.title)
                    repo.rememberScriptIds(ep.scriptIds)
                    repo.rememberArtKeys(ep.artKeys)
                }
            }

            setStage(0.97f, "Almost ready…")
            _episodes.value = withContext(Dispatchers.IO) { repo.loadEpisodes().sortedByDescending { it.createdAt } }
            if (announce) {
                val msg = when {
                    episodes.size > 1 -> "${episodes.size} parts ready"
                    idea != null -> "Episode made from your idea"
                    else -> "Today's episode is ready"
                }
                _messages.tryEmit(msg)
                setStage(1f, "Done · ready to post")
            } else {
                _gen.value = GenState()
            }
        } catch (t: Throwable) {
            _messages.tryEmit("Couldn't generate: ${t.message ?: "unknown error"}")
        } finally {
            if (announce) kotlinx.coroutines.delay(900)
            _gen.value = GenState()
        }
    }

    fun toggleFavorite(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ep = _episodes.value.find { it.id == id } ?: return@launch
            repo.upsert(ep.copy(favorite = !ep.favorite))
            _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
        }
    }

    fun markPosted(id: String, posted: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val ep = _episodes.value.find { it.id == id } ?: return@launch
            repo.upsert(ep.copy(posted = posted))
            _episodes.value = repo.loadEpisodes().sortedByDescending { it.createdAt }
            _messages.tryEmit(if (posted) "Marked as posted" else "Marked as not posted")
        }
    }

    fun updateSettings(mut: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            val next = mut(settings.value)
            repo.updateSettings { next }
            ensureDailySchedule(getApplication(), next.deliveryHour, next.deliveryMinute)
        }
    }

    fun notifyCopied() { _messages.tryEmit("Caption copied") }
    fun notifyShared() { _messages.tryEmit("Shared") }
    fun notify(msg: String) { _messages.tryEmit(msg) }
}
