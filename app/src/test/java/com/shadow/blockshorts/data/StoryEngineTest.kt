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
