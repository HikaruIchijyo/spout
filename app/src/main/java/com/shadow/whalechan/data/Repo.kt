package com.shadow.whalechan.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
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
}

class Repo(private val context: Context) {
    private val file get() = File(context.filesDir, "episodes.json")

    fun settingsFlow(): Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            deliveryHour = p[Keys.hour] ?: 9,
            deliveryMinute = p[Keys.minute] ?: 0,
            language = p[Keys.language] ?: "en",
            scriptOnly = p[Keys.scriptOnly] ?: false,
            sourceHn = p[Keys.sourceHn] ?: true,
            sourceReddit = p[Keys.sourceReddit] ?: true,
            sourceAiRss = p[Keys.sourceAiRss] ?: true,
            accentName = p[Keys.accent] ?: "Blue",
        )
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val cur = AppSettings(
                deliveryHour = p[Keys.hour] ?: 9,
                deliveryMinute = p[Keys.minute] ?: 0,
                language = p[Keys.language] ?: "en",
                scriptOnly = p[Keys.scriptOnly] ?: false,
                sourceHn = p[Keys.sourceHn] ?: true,
                sourceReddit = p[Keys.sourceReddit] ?: true,
                sourceAiRss = p[Keys.sourceAiRss] ?: true,
                accentName = p[Keys.accent] ?: "Blue",
            )
            val s = transform(cur)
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

    suspend fun getLastSeedTitle(): String {
        var v = ""
        context.dataStore.edit { p -> v = p[Keys.lastSeed] ?: "" }
        return v
    }

    suspend fun setLastSeedTitle(title: String) {
        context.dataStore.edit { p -> p[Keys.lastSeed] = title }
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

    fun getByDate(date: String): Episode? = loadEpisodes().firstOrNull { it.date == date }
    fun getById(id: String): Episode? = loadEpisodes().firstOrNull { it.id == id }

    fun toggleFavorite(id: String) {
        val list = loadEpisodes()
        val idx = list.indexOfFirst { it.id == id }
        if (idx >= 0) { list[idx] = list[idx].copy(favorite = !list[idx].favorite); saveEpisodes(list) }
    }

    fun markPosted(id: String, posted: Boolean) {
        val list = loadEpisodes()
        val idx = list.indexOfFirst { it.id == id }
        if (idx >= 0) { list[idx] = list[idx].copy(posted = posted); saveEpisodes(list) }
    }
}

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
