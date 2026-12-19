package com.shadow.blockshorts.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StoryEngineTest {
    private fun day(offset: Int): String = LocalDate.of(2026, 1, 1).plusDays(offset.toLong()).toString()

    @Test
    fun generatesEpisodeFromIdea() {
        val ep = StoryEngine.generateFromIdea("a noob gets admin powers", emptySet(), "2026-01-01")
        assertEquals("2026-01-01", ep.date)
        assertTrue(ep.hook.isNotBlank())
        assertEquals(3, ep.beats.size)
        assertTrue(ep.punchline.isNotBlank())
        assertTrue(ep.caption.contains("#blockshorts"))
        assertEquals("idea", ep.seedKind)
    }

    @Test
    fun dailySeedIsStablePerDay() {
        val a = StoryEngine.dailySeed(emptySet(), "2026-02-01")
        val b = StoryEngine.dailySeed(emptySet(), "2026-02-01")
        assertEquals(a.title, b.title)
        assertEquals("auto", a.kind)
    }

    @Test
    fun makeEpisodeUsesSeed() {
        val seed = StorySeed("a portal opens in school", "","Daily prompt",0,"auto")
        val ep = StoryEngine.makeEpisode(seed, AppSettings(), "2026-03-01")
        assertTrue(ep.sourceTitle.contains("portal"))
        assertEquals(5, ep.artKeys.size)
        assertTrue(ep.scriptIds.isNotEmpty())
    }

    @Test
    fun generatesStoryParts() {
        val parts = StoryEngine.generateSeries("a noob gets admin powers", emptySet(), "2026-01-01", 3)
        assertEquals(3, parts.size)
        assertEquals(parts.first().seriesId, parts.last().seriesId)
        assertTrue(parts.all { it.isPart })
        assertTrue(parts.all { it.partCount == 3 })
        assertEquals(1, parts.first().partIndex)
        assertEquals(3, parts.last().partIndex)
        assertTrue(parts.first().caption.contains("Part 1/3"))
        assertTrue(parts.last().caption.contains("#part3"))
        assertEquals("PART 1/3", parts.first().partLabel)
        // single episode keeps zero part metadata
        val single = StoryEngine.generateSeries("a noob gets admin powers", emptySet(), "2026-01-01", 1).first()
        assertFalse(single.isPart)
        assertEquals("", single.partLabel)
    }

    @Test
    fun avoidsRecentScriptsWhenPossible() {
        val seen = mutableSetOf<String>()
        val hooks = mutableSetOf<String>()
        repeat(10) {
            val ep = StoryEngine.generateFromIdea("a block city chaos day $it", seen, day(it))
            hooks += ep.hook
            seen += ep.scriptIds
        }
        assertTrue(hooks.size >= 3)
    }
}
