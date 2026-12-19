package com.shadow.blockshorts.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

private val Context.dataStore by preferencesDataStore("settings")

object Keys {
    val hour = intPreferencesKey("delivery_hour")
    val minute = intPreferencesKey("delivery_minute")
    val language = stringPreferencesKey("language")
    val scriptOnly = booleanPreferencesKey("script_only")
    val sourceHn = booleanPreferencesKey("source_hn")
    val sourceReddit = booleanPreferencesKey("source_reddit")
    val sourceAiRss = booleanPreferencesKey("source_ai")
    val accent = stringPreferencesKey("accent")
    val lastSeed = stringPreferencesKey("last_seed_title")
    val seenSeeds = stringPreferencesKey("seen_seed_titles")
    val scriptHistory = stringPreferencesKey("script_history")
    val artHistory = stringPreferencesKey("art_history")
    val storyParts = intPreferencesKey("story_parts")
}

class Repo(private val context: Context) {
    private val file get() = File(context.filesDir, "episodes.json")

    fun settingsFlow(): Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun readSettings(): AppSettings = context.dataStore.data.first().toSettings()

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val s = transform(p.toSettings())
            p[Keys.hour] = s.deliveryHour
            p[Keys.minute] = s.deliveryMinute
            p[Keys.language] = s.language
            p[Keys.scriptOnly] = s.scriptOnly
            p[Keys.sourceHn] = s.sourceHn
            p[Keys.sourceReddit] = s.sourceReddit
            p[Keys.sourceAiRss] = s.sourceAiRss
            p[Keys.accent] = s.accentName
        }
    }

    // ------------------------------------------------------------- seen stories

    /**
     * Titles seen in the last [SEEN_DAYS] days. Older entries stop blocking a
     * story, so a small feed can still produce episodes months later.
     */
    suspend fun getSeenTitles(): Set<String> {
        val raw = context.dataStore.data.first()[Keys.seenSeeds].orEmpty()
        val cutoff = LocalDate.now().minusDays(SEEN_DAYS.toLong()).toString()
        return parseSeen(raw)
            .filter { it.first >= cutoff }
            .map { it.second }
            .toSet()
    }

    suspend fun rememberSeedTitle(title: String, date: String = StoryEngine.today()) {
        if (title.isBlank()) return
        context.dataStore.edit { p ->
            val cutoff = LocalDate.now().minusDays(SEEN_DAYS.toLong()).toString()
            val kept = parseSeen(p[Keys.seenSeeds].orEmpty())
                .filter { it.first >= cutoff && !it.second.equals(title, ignoreCase = true) }
            val updated = (listOf(date to title) + kept).take(MAX_SEEN)
            p[Keys.seenSeeds] = JSONArray().apply {
                updated.forEach { (d, t) -> put(JSONObject().put("d", d).put("t", t)) }
            }.toString()
            p[Keys.lastSeed] = title
        }
    }

    // ------------------------------------------------------------ script variety

    /** Ids of the lines used in recent episodes, newest first. */
    suspend fun getScriptHistory(): Set<String> =
        readStrings(Keys.scriptHistory, SCRIPT_WINDOW).toSet()

    suspend fun rememberScriptIds(ids: List<String>) =
        pushStrings(Keys.scriptHistory, ids.filter { it.isNotBlank() }, SCRIPT_WINDOW)

    // --------------------------------------------------------------- art variety

    /**
     * Art keys of the most recent episode, newest first.
     *
     * Deliberately only one episode's worth: the engine fills a panel set by
     * drawing five images the previous episode did not use, so knowing just the
     * last set keeps two days in a row from sharing a picture.
     */
    suspend fun getArtHistory(): Set<String> =
        readStrings(Keys.artHistory, ART_WINDOW).take(ART_PER_EPISODE).toSet()

    suspend fun rememberArtKeys(keys: List<String>) =
        pushStrings(Keys.artHistory, keys.filter { it.isNotBlank() }, ART_WINDOW)

    // ------------------------------------------------------------------ episodes

    fun loadEpisodes(): MutableList<Episode> {
        if (!file.exists()) return mutableListOf()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i -> arr.getJSONObject(i).toEpisode() }.toMutableList()
        }.getOrElse { mutableListOf() }
    }

    fun saveEpisodes(list: List<Episode>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        file.writeText(arr.toString())
    }

    fun upsert(episode: Episode) {
        val list = loadEpisodes()
        val idx = list.indexOfFirst { it.id == episode.id }
        if (idx >= 0) list[idx] = episode else list.add(0, episode)
        saveEpisodes(list.sortedByDescending { it.createdAt })
    }

    /** Replace episode for a given date (keeps one episode per date). */
    fun replaceForDate(date: String, episode: Episode): Episode {
        val list = loadEpisodes().filterNot { it.date == date }.toMutableList()
        val fixed = episode.copy(date = date)
        list.add(0, fixed)
        saveEpisodes(list.sortedByDescending { it.createdAt })
        return fixed
    }

    fun getByDate(date: String): Episode? = loadEpisodes().firstOrNull { it.date == date }

    fun deleteByDate(date: String) {
        val list = loadEpisodes().filterNot { it.date == date }
        saveEpisodes(list)
    }
    fun getById(id: String): Episode? = loadEpisodes().firstOrNull { it.id == id }

    fun toggleFavorite(id: String): Episode? {
        val list = loadEpisodes()
        val idx = list.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val updated = list[idx].copy(favorite = !list[idx].favorite)
            list[idx] = updated
            saveEpisodes(list)
            return updated
        }
        return null
    }

    fun markPosted(id: String, posted: Boolean): Episode? {
        val list = loadEpisodes()
        val idx = list.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val updated = list[idx].copy(posted = posted)
            list[idx] = updated
            saveEpisodes(list)
            return updated
        }
        return null
    }

    // -------------------------------------------------------------------- helpers

    private suspend fun readStrings(key: Preferences.Key<String>, window: Int): List<String> {
        val raw = context.dataStore.data.first()[key].orEmpty()
        return parseStrings(raw).take(window)
    }

    private suspend fun pushStrings(key: Preferences.Key<String>, values: List<String>, window: Int) {
        if (values.isEmpty()) return
        context.dataStore.edit { p ->
            val merged = (values + parseStrings(p[key].orEmpty())).distinct().take(window)
            p[key] = JSONArray(merged).toString()
        }
    }

    private fun parseStrings(raw: String): List<String> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
    }.getOrElse { emptyList() }

    /** Accepts the current `{d,t}` objects and the old plain-string array. */
    private fun parseSeen(raw: String): List<Pair<String, String>> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            when (val v = arr.opt(i)) {
                is JSONObject -> v.optString("d") to v.optString("t")
                is String -> "" to v // legacy, undated → already expired
                else -> null
            }
        }.filter { it.second.isNotBlank() }
    }.getOrElse { emptyList() }

    private companion object {
        const val SEEN_DAYS = 30
        const val MAX_SEEN = 120
        const val SCRIPT_WINDOW = 40
        const val ART_WINDOW = 15
        const val ART_PER_EPISODE = 5
    }
}

private fun androidx.datastore.preferences.core.Preferences.toSettings(): AppSettings = AppSettings(
    deliveryHour = this[Keys.hour] ?: 9,
    deliveryMinute = this[Keys.minute] ?: 0,
    language = this[Keys.language] ?: "en",
    scriptOnly = this[Keys.scriptOnly] ?: false,
    sourceHn = this[Keys.sourceHn] ?: true,
    sourceReddit = this[Keys.sourceReddit] ?: true,
    sourceAiRss = this[Keys.sourceAiRss] ?: true,
    accentName = this[Keys.accent] ?: "Pandan",
    storyParts = (this[Keys.storyParts] ?: 1).coerceIn(1, 4),
)

private fun Episode.toJson(): JSONObject = JSONObject().apply {
    put("id", id); put("date", date); put("sourceTitle", sourceTitle); put("sourceUrl", sourceUrl)
    put("hook", hook); put("beats", JSONArray(beats)); put("punchline", punchline)
    put("caption", caption); put("hashtags", JSONArray(hashtags)); put("artKeys", JSONArray(artKeys))
    put("scriptIds", JSONArray(scriptIds)); put("seedKind", seedKind)
    put("seriesId", seriesId); put("partIndex", partIndex); put("partCount", partCount)
    put("createdAt", createdAt); put("favorite", favorite); put("posted", posted)
}

private fun JSONObject.toEpisode(): Episode = Episode(
    id = optString("id"),
    date = optString("date"),
    sourceTitle = optString("sourceTitle"),
    sourceUrl = optString("sourceUrl"),
    hook = optString("hook"),
    beats = optJSONArray("beats")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } } ?: emptyList(),
    punchline = optString("punchline"),
    caption = optString("caption"),
    hashtags = optJSONArray("hashtags")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } } ?: emptyList(),
    artKeys = optJSONArray("artKeys")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } } ?: emptyList(),
    createdAt = optLong("createdAt"),
    favorite = optBoolean("favorite"),
    posted = optBoolean("posted"),
    scriptIds = optJSONArray("scriptIds")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } } ?: emptyList(),
    seedKind = optString("seedKind", "feed"),
    seriesId = optString("seriesId", ""),
    partIndex = optInt("partIndex", 0),
    partCount = optInt("partCount", 0),
)
