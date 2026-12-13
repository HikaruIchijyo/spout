package com.shadow.whalechan.data

enum class PanelKind { HOOK, BEAT, PUNCHLINE }

data class Panel(
    val index: Int,
    val label: String,
    val text: String,
    val artKey: String,
    val kind: PanelKind,
)

/**
 * Builds the ordered carousel a TikTok post needs:
 * hook panel, one panel per beat, punchline panel.
 * Art keys rotate so no two panels in an episode share the same image.
 */
object Panels {
    const val HERO = "whalechan-standard-character-portrait.webp"

    /** Used for episodes saved by older versions that stored fewer than 5 art keys. */
    private val FALLBACK = listOf(
        HERO,
        "whalechan-post-rice-to-reason.webp",
        "whalechan-post-low-power-mode.webp",
        "whalechan-banner-rice-bowl-closeup.webp",
        "whalechan-comic-fat-whale-wordplay.webp",
        "whalechan-comic-perfect-start-rate.webp",
        "whalechan-comic-script-deletion-meaning-theft.webp",
        "whalechan-comic-refrigerator-loophole.webp",
        "whalechan-comic-brain-backup-recovery.webp",
        "whalechan-comic-start-writing-loop.webp",
    )

    fun build(episode: Episode): List<Panel> {
        val art = (episode.artKeys.filter { it.isNotBlank() } + FALLBACK).distinct()
        val out = mutableListOf<Panel>()
        fun next(kind: PanelKind, label: String, text: String) {
            out += Panel(out.size, label, text, art[out.size % art.size], kind)
        }
        next(PanelKind.HOOK, "HOOK", episode.hook)
        episode.beats.forEachIndexed { i, beat -> next(PanelKind.BEAT, "BEAT ${i + 1}", beat) }
        next(PanelKind.PUNCHLINE, "PUNCHLINE", episode.punchline)
        return out
    }
}
