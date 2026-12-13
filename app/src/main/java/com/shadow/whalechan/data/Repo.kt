package com.shadow.whalechan.data

import android.content.Context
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

    suspend fun getSeenTitles(): Set<String> {
        val raw = context.dataStore.data.first()[Keys.seenSeeds].orEmpty()
        if (raw.isBlank()) {
            val last = context.dataStore.data.first()[Keys.lastSeed].orEmpty()
            return if (last.isBlank()) emptySet() else setOf(last)
        }
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        }.getOrElse { emptySet() }
    }

    suspend fun rememberSeedTitle(title: String) {
        if (title.isBlank()) return
        context.dataStore.edit { p ->
            val current = runCatching {
                val arr = JSONArray(p[Keys.seenSeeds] ?: "[]")
                (0 until arr.length()).map { arr.getString(it) }.toMutableList()
            }.getOrElse { mutableListOf() }
            current.removeAll { it.equals(title, ignoreCase = true) }
            current.add(0, title)
            val trimmed = current.take(80)
            p[Keys.seenSeeds] = JSONArray(trimmed).toString()
            p[Keys.lastSeed] = title
        }
    }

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
}

private fun androidx.datastore.preferences.core.Preferences.toSettings(): AppSettings = AppSettings(
    deliveryHour = this[Keys.hour] ?: 9,
    deliveryMinute = this[Keys.minute] ?: 0,
    language = this[Keys.language] ?: "en",
    scriptOnly = this[Keys.scriptOnly] ?: false,
    sourceHn = this[Keys.sourceHn] ?: true,
    sourceReddit = this[Keys.sourceReddit] ?: true,
    sourceAiRss = this[Keys.sourceAiRss] ?: true,
    accentName = this[Keys.accent] ?: "Blue",
)

private fun Episode.toJson(): JSONObject = JSONObject().apply {
    put("id", id); put("date", date); put("sourceTitle", sourceTitle); put("sourceUrl", sourceUrl)
    put("hook", hook); put("beats", JSONArray(beats)); put("punchline", punchline)
    put("caption", caption); put("hashtags", JSONArray(hashtags)); put("artKeys", JSONArray(artKeys))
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
)
