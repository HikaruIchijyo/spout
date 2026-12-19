package com.shadow.blockshorts.data

enum class PanelKind { HOOK, BEAT, PUNCHLINE }

data class Panel(
    val index: Int,
    val label: String,
    val text: String,
    val artKey: String,
    val kind: PanelKind,
)

/**
 * Builds the ordered beats of a short:
 * hook panel, one panel per beat, punchline panel.
 * These keys only give each beat a distinct scene accent; the frames themselves
 * are drawn from scratch by [VideoRenderer].
 */
object Panels {
    private val DEFAULT_KEYS = listOf("town", "chaos", "chase", "glitch", "win")

    fun build(episode: Episode): List<Panel> {
        val art = (episode.artKeys.filter { it.isNotBlank() } + DEFAULT_KEYS).distinct()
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
