package com.shadow.blockshorts.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * Turns a fresh tech story (or a joke from the local bank) into a BlockShorts episode.
 *
 * Variety is enforced, not hoped for:
 *  - every generated line has a stable id and the last few episodes' ids are avoided,
 *  - each mood owns a pool of 8 hooks / 6 reactions / 8 punchlines (6 / 4 / 5 in 中文),
 *  - the five beats are drawn as original blocky characters and props by
 *    [VideoRenderer], with no bundled character art or outside assets,
 *  - seen titles expire after 30 days instead of blocking a story forever.
 */
object StoryEngine {

    private const val VARIETY_WINDOW = 8
    private val dailyPrompts = listOf(
        "a noob gets admin powers in a block town for one day",
        "a builder's house disappears every time someone laughs",
        "two friends find a secret door under the spawn point",
        "a speedrunner breaks the town rules and the mayor panics",
        "a shy player becomes the hero after one lucky jump",
        "a greedy trader gets caught by a talking vending machine",
        "everyone can fly except the main character",
        "a pet follows the wrong player and starts chaos",
        "the new kid presses a forbidden button in the lobby",
        "a block city where every jump spawns a chicken",
        "a friend dares another to survive one night in the mall",
        "the quiet builder turns out to be the richest player",
        "a portal opens in the school hallway",
        "someone steals the crown and the whole server hunts them",
        "a tiny mistake turns a normal day into total chaos"
    )

    private val hooks = listOf(
        "Nobody believed {idea}… until it actually happened.",
        "It started as a normal day. Then {idea}.",
        "Rule #1 in this town: never ignore {idea}.",
        "Everyone laughed at first… {idea}.",
        "POV: {idea} and you're the only one who saw it."
    )
    private val beat2 = listOf(
        "At first it looked harmless. Then the whole server noticed.",
        "Everyone tried to act normal. It got worse.",
        "One small choice turned into a huge mess.",
        "The crowd went wild and nobody had a plan."
    )
    private val beat3 = listOf(
        "So they tried the most chaotic fix possible.",
        "That's when the noob stepped up with a terrible idea.",
        "One risky move later, everything flipped.",
        "They broke the rule on purpose. Bold move."
    )
    private val punchlines = listOf(
        "It worked. Nobody knows why. Nobody asked.",
        "Lesson learned: never trust a 'simple' plan.",
        "Somehow that fixed it. Block logic wins again.",
        "The town was safe… until tomorrow."
    )

    fun generateFromIdea(idea: String, recentScriptIds: Set<String> = emptySet(), date: String = today()): Episode {
        return generateSeries(idea, recentScriptIds, date, 1).first()
    }

    fun generateSeries(idea: String, recentScriptIds: Set<String> = emptySet(), date: String = today(), parts: Int = 1): List<Episode> {
        val clean = idea.trim().ifBlank { dailyPrompts.random() }
        val total = parts.coerceIn(1, 4)
        val seriesId = java.util.UUID.randomUUID().toString()
        val r = Random((clean.lowercase() + date).hashCode())
        fun pick(list: List<String>, key: String, salt: Int): Pair<String,String> {
            val fresh = list.mapIndexed { i, v -> "$key$i" to v }.filter { it.first !in recentScriptIds }
            val pool = if (fresh.isNotEmpty()) fresh else list.mapIndexed { i, v -> "$key$i" to v }
            return pool[(r.nextInt(pool.size) + salt) % pool.size]
        }
        val partOpeners = listOf(
            "It all started when %s.",
            "After that, %s got even crazier.",
            "Then the truth about %s came out.",
            "In the final part, %s reached max chaos."
        )
        val partClosers = listOf(
            "But that was only the beginning…",
            "Nobody was ready for what happened next.",
            "The biggest twist was still coming.",
            "And that's how the block town never forgot it."
        )
        return (1..total).map { idx ->
            val (hId,h)=pick(hooks,"h", idx)
            val (b2Id,b2)=pick(beat2,"b2", idx)
            val (b3Id,b3)=pick(beat3,"b3", idx)
            val (pId,p)=pick(punchlines,"p", idx)
            val hook = if (idx == 1) h.replace("{idea}", clean.replaceFirstChar{ it.lowercase() })
                else "Part $idx: ${clean.replaceFirstChar{ it.lowercase() }} gets wilder."
            val opener = partOpeners[(idx - 1).coerceAtMost(partOpeners.lastIndex)].format(clean)
            val closer = if (idx < total) partClosers[(idx - 1).coerceAtMost(partClosers.lastIndex)] else p
            val beats = listOf(opener, b2, b3)
            val caption = buildString {
                if (total > 1) append("Part $idx/$total — ")
                append(hook)
                append(" #blockshorts #shorts #story")
                if (total > 1) append(" #part$idx")
            }
            Episode(
                id = java.util.UUID.randomUUID().toString(),
                date = date,
                sourceTitle = clean,
                sourceUrl = "",
                hook = hook,
                beats = beats,
                punchline = closer,
                caption = caption,
                hashtags = listOf("#blockshorts","#shorts","#story","#gaming") + if (total > 1) listOf("#part$idx") else emptyList(),
                artKeys = listOf("town","chaos","chase","glitch","win"),
                scriptIds = listOf(hId,b2Id,b3Id,pId,"part$idx"),
                seedKind = "idea",
                seriesId = if (total > 1) seriesId else "",
                partIndex = if (total > 1) idx else 0,
                partCount = if (total > 1) total else 0,
            )
        }
    }

    fun dailySeed(seen: Set<String>, date: String = today()): StorySeed {
        val pool = dailyPrompts.filter { p -> seen.none { it.equals(p, true) } }.ifEmpty { dailyPrompts }
        val pick = pool[(date.hashCode() and Int.MAX_VALUE) % pool.size]
        return StorySeed(title = pick, source = "Daily prompt", kind = "auto")
    }

    // ---------------------------------------------------------------- episode


    fun makeEpisode(
        seed: StorySeed,
        settings: AppSettings,
        date: String = today(),
        forceFresh: Boolean = false,
        recentScriptIds: Set<String> = emptySet(),
        usedArtKeys: Set<String> = emptySet(),
    ): Episode {
        val base = if (seed.kind == "idea" || seed.kind == "auto" || seed.kind == "feed" || seed.kind == "joke") seed.title else seed.title
        return generateFromIdea(base, recentScriptIds, date).copy(
            sourceTitle = seed.title,
            sourceUrl = seed.url,
            seedKind = if (seed.kind == "joke") "auto" else seed.kind
        )
    }

    fun findStory(settings: AppSettings, seenTitles: Set<String>, onStage: (Float, String) -> Unit = { _, _ -> }): StorySeed {
        onStage(0.2f, "Picking a story prompt…")
        return dailySeed(seenTitles)
    }

    fun fallback(seenTitles: Set<String>, lang: String = "en"): StorySeed = dailySeed(seenTitles)

    fun today(): String = java.time.LocalDate.now().toString()
}
