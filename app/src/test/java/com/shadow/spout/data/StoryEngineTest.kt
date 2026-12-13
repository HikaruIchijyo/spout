package com.shadow.spout.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Guards the thing the 0.0.3 build got wrong: 90 days of episodes used to converge
 * on a handful of sentences and reuse the same poster. These are JVM tests, so they
 * only touch the pure script/art logic and never the network.
 */
class StoryEngineTest {

    private val headlines = listOf(
        "Null pointer shuts down checkout for an hour",
        "Team ships Friday deploy, rolls it back at midnight",
        "New LLM claims to write code without tests",
        "Memory leak hides in the caching layer for a week",
        "AI agent deletes the staging database by mistake",
        "Test suite goes green because it stopped running",
        "Server slows to a crawl after one logging change",
        "Prompt engineer discovers the model just wants snacks",
        "Build breaks on CI but passes on every laptop",
        "Refactor turns 40 lines into 400 and a framework",
        "Production outage blamed on a single semicolon",
        "Model answers confidently with a citation to itself",
        "Kubernetes upgrade eats the config on Monday",
        "GPU cluster melts while training a tiny classifier",
        "Bug report says 'it worked yesterday' and closes itself",
        "API returns null, the client returns tears",
        "Race condition wins every time it is tested",
        "Shipping early means never saying sorry in advance",
        "The logs are empty and the metrics are lying",
        "Copilot suggests a fix that deletes the repo",
    )

    private fun day(offset: Int): String =
        LocalDate.of(2026, 1, 1).plusDays(offset.toLong()).toString()

    private fun assertFilled(text: String, where: String) {
        assertTrue("$where was blank", text.isNotBlank())
        assertFalse("$where kept a placeholder: $text", text.contains("{title}") || text.contains("{kw}"))
    }

    @Test
    fun ninetyEnglishEpisodesStayDistinct() {
        val settings = AppSettings(language = "en")
        var previousArt = emptySet<String>()
        val recentScripts = ArrayDeque<String>()
        val hooks = mutableSetOf<String>()
        val punchlines = mutableSetOf<String>()
        val beatTwo = mutableSetOf<String>()

        repeat(90) { i ->
            val fromJokes = i % 5 == 4
            val seed = if (fromJokes) {
                StoryEngine.fallback(emptySet(), "en")
            } else {
                StorySeed(
                    title = headlines[i % headlines.size],
                    url = "https://example.com/story/$i",
                    source = "Hacker News",
                    score = 8,
                )
            }
            val episode = StoryEngine.makeEpisode(
                seed = seed,
                settings = settings,
                date = day(i),
                recentScriptIds = recentScripts.toSet(),
                usedArtKeys = previousArt,
            )

            assertFilled(episode.hook, "hook day $i")
            episode.beats.forEachIndexed { b, beat -> assertFilled(beat, "beat ${b + 1} day $i") }
            assertFilled(episode.punchline, "punchline day $i")
            assertEquals("episode on day $i needs 3 beats", 3, episode.beats.size)

            assertEquals("episode on day $i must carry 5 panels", 5, episode.artKeys.size)
            assertEquals("art repeats inside day $i: ${episode.artKeys}", 5, episode.artKeys.distinct().size)
            assertTrue(
                "day $i reused art from the previous day: ${episode.artKeys}",
                episode.artKeys.none { it in previousArt },
            )
            assertTrue(
                "day $i used an unknown art file: ${episode.artKeys}",
                episode.artKeys.all { it in StoryEngine.ART_FILES },
            )
            previousArt = episode.artKeys.toSet()

            assertEquals("script slots missing on day $i", 5, episode.scriptIds.size)
            assertTrue("script id blank on day $i", episode.scriptIds.all { it.isNotBlank() })
            recentScripts.addAll(episode.scriptIds)
            while (recentScripts.size > 40) recentScripts.removeFirst()

            assertEquals(fromJokes, episode.isFallback)
            hooks += episode.hook
            punchlines += episode.punchline
            beatTwo += episode.beats[1]
        }

        assertTrue("only ${hooks.size} distinct hooks in 90 days", hooks.size >= 8)
        assertTrue("only ${punchlines.size} distinct punchlines in 90 days", punchlines.size >= 8)
        assertTrue("only ${beatTwo.size} distinct second beats in 90 days", beatTwo.size >= 6)
    }

    @Test
    fun chineseEpisodesAreFilledAndKeepArtApart() {
        val settings = AppSettings(language = "zh")
        var previousArt = emptySet<String>()
        val recentScripts = ArrayDeque<String>()

        repeat(30) { i ->
            val seed = StorySeed(
                title = if (i % 3 == 2) "AI 助手把生产数据库删了" else "线上服务在演示前十分钟挂了",
                url = "",
                source = "Hacker News",
                score = 6,
            )
            val episode = StoryEngine.makeEpisode(
                seed = seed,
                settings = settings,
                date = day(100 + i),
                recentScriptIds = recentScripts.toSet(),
                usedArtKeys = previousArt,
            )

            assertFilled(episode.hook, "zh hook day $i")
            episode.beats.forEachIndexed { b, beat -> assertFilled(beat, "zh beat ${b + 1} day $i") }
            assertFilled(episode.punchline, "zh punchline day $i")
            assertEquals(5, episode.artKeys.distinct().size)
            assertTrue(
                "zh day $i reused art: ${episode.artKeys}",
                episode.artKeys.none { it in previousArt },
            )
            previousArt = episode.artKeys.toSet()
            recentScripts.addAll(episode.scriptIds)
            while (recentScripts.size > 40) recentScripts.removeFirst()
        }
    }

    @Test
    fun jokeSeedMarksTheEpisodeAsJokeBank() {
        val seed = StoryEngine.fallback(emptySet(), "en")
        assertTrue("fallback seed must be a joke", seed.isFallback)
        assertEquals("joke", seed.kind)

        val episode = StoryEngine.makeEpisode(seed, AppSettings(), day(0))
        assertTrue("episode from a joke must be flagged", episode.isFallback)
        assertEquals("joke", episode.seedKind)
        assertTrue("caption should credit the source", episode.caption.contains("Source:"))
    }

    @Test
    fun feedSeedIsNotFlaggedAsJokeBank() {
        val seed = StorySeed("Release day bug", "https://example.com/x", "Hacker News", 9)
        assertFalse(seed.isFallback)
        val episode = StoryEngine.makeEpisode(seed, AppSettings(), day(1))
        assertFalse(episode.isFallback)
        assertEquals("feed", episode.seedKind)
    }

    @Test
    fun artPoolIsBigEnoughToRotate() {
        assertTrue(
            "art pool lost its variety: ${StoryEngine.ART_FILES.size} images",
            StoryEngine.ART_FILES.size >= 20,
        )
        assertTrue(
            "every art key must point at a bundled webp",
            StoryEngine.ART_FILES.all { it.endsWith(".webp") },
        )

        var previous = emptySet<String>()
        val used = mutableSetOf<String>()
        repeat(10) { i ->
            val episode = StoryEngine.makeEpisode(
                seed = StorySeed("Story number $i breaks production", "", "Hacker News", 5),
                settings = AppSettings(),
                date = day(200 + i),
                usedArtKeys = previous,
            )
            previous = episode.artKeys.toSet()
            used += episode.artKeys
        }
        assertTrue("ten days only showed ${used.size} different images", used.size >= 15)
    }
}
