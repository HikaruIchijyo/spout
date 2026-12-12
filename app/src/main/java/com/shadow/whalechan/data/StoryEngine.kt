package com.shadow.whalechan.data

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object StoryEngine {

    private val interesting = listOf(
        "bug","error","crash","broke","fail","ai","model","llm","gpt","code","deploy",
        "server","memory","leak","data","sleep","tired","coffee","deadline","ship","hack",
        "rewrite","refactor","test","prod","outage","slow","race","cache","null","undefined"
    )

    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun findStory(settings: AppSettings, lastSeedTitle: String): StorySeed {
        val candidates = mutableListOf<StorySeed>()
        if (settings.sourceHn) candidates += fetchRss("https://hnrss.org/frontpage", "HN")
        if (settings.sourceReddit) candidates += fetchRss("https://www.reddit.com/r/ProgrammersHumor/top.rss?t=day", "Reddit")
        if (settings.sourceAiRss) candidates += fetchRss("https://hnrss.org/newest?q=AI+OR+LLM&points=30", "AI")
        val fresh = candidates.filter { it.title.isNotBlank() && !it.title.equals(lastSeedTitle, true) }
        val scored = fresh.map { it.copy(score = score(it.title)) }.sortedByDescending { it.score }
        return scored.firstOrNull() ?: fallback(lastSeedTitle)
    }

    private fun score(title: String): Int {
        val t = title.lowercase()
        var s = 0
        interesting.forEach { if (t.contains(it)) s += 2 }
        if (t.length in 30..110) s += 2
        if (t.contains("?")) s += 1
        if (t.contains("how") || t.contains("why") || t.contains("when")) s += 1
        return s
    }

    private fun fetchRss(url: String, source: String): List<StorySeed> {
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "WhalechanDaily/0.0.1")
            }
            val xml = conn.inputStream.bufferedReader().readText()
            parseRss(xml, source)
        }.getOrElse { emptyList() }
    }

    private fun parseRss(xml: String, source: String): List<StorySeed> {
        val out = mutableListOf<StorySeed>()
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))
        var event = parser.eventType
        var inItem = false
        var title = ""
        var link = ""
        var tag = ""
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    tag = parser.name.lowercase()
                    if (tag == "item" || tag == "entry") { inItem = true; title = ""; link = "" }
                    if (inItem && tag == "link") {
                        val href = parser.getAttributeValue(null, "href")
                        if (!href.isNullOrBlank()) link = href
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inItem) {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotBlank()) {
                            when (tag) {
                                "title" -> if (title.isBlank()) title = text
                                "link" -> if (link.isBlank()) link = text
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val end = parser.name.lowercase()
                    if (end == "item" || end == "entry") {
                        if (title.isNotBlank()) out += StorySeed(title = clean(title), url = link, source = source, score = 0)
                        inItem = false
                    }
                    tag = ""
                }
            }
            event = parser.next()
        }
        return out.take(25)
    }

    private fun clean(s: String): String = s.replace(Regex("<[^>]+>"), "").replace("&amp;", "&")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").trim()

    private fun fallback(last: String): StorySeed {
        val bank = listOf(
            StorySeed("When the bug fixes itself right before the demo", "", "Whalechan", 5),
            StorySeed("I will start writing the code right after one more bowl of rice", "", "Whalechan", 5),
            StorySeed("The model said it was confident and the server said 500", "", "Whalechan", 5),
            StorySeed("Refactor day one: deleted everything for clarity", "", "Whalechan", 5),
            StorySeed("Deploying on Friday is a trust exercise", "", "Whalechan", 5),
            StorySeed("The tests pass locally and nowhere else on earth", "", "Whalechan", 5),
            StorySeed("AI assistant helps by creating three new bugs", "", "Whalechan", 5),
            StorySeed("I optimized the code by not running it", "", "Whalechan", 5),
        )
        return bank.firstOrNull { !it.title.equals(last, true) } ?: bank[abs(today().hashCode()) % bank.size]
    }

    fun makeEpisode(seed: StorySeed, settings: AppSettings, date: String = today()): Episode {
        val lang = settings.language
        val art = pickArt(seed.title)
        val title = seed.title
        return if (lang == "zh") makeZh(title, seed, date, art) else makeEn(title, seed, date, art)
    }

    private fun pickArt(title: String): List<String> {
        val t = title.lowercase()
        val a = mutableListOf<String>()
        a += "whalechan-standard-character-portrait.webp"
        a += when {
            listOf("bug","error","crash","fail","broke","500").any { t.contains(it) } -> "whalechan-comic-script-deletion-meaning-theft.webp"
            listOf("start","soon","later","procrast","delay").any { t.contains(it) } -> "whalechan-comic-start-writing-loop.webp"
            listOf("loop","repeat","again","same").any { t.contains(it) } -> "whalechan-comic-perfect-start-rate.webp"
            listOf("fridge","eat","food","rice","hungry").any { t.contains(it) } -> "whalechan-comic-refrigerator-loophole.webp"
            listOf("memory","brain","forget").any { t.contains(it) } -> "whalechan-comic-brain-backup-recovery.webp"
            else -> "whalechan-comic-fat-whale-wordplay.webp"
        }
        a += "whalechan-post-rice-to-reason.webp"
        a += "whalechan-post-low-power-mode.webp"
        return a.distinct().take(4)
    }

    private fun makeEn(title: String, seed: StorySeed, date: String, art: List<String>): Episode {
        val hook = hookEn(title)
        val beats = listOf(
            "The humans report: \"$title\".",
            "Whale-chan nods calmly. \"I can solve this. After one bowl of white rice.\"",
            "She opens the task, stares at it, and enters Deep Reasoning Mode (standby).",
        )
        val punchline = punchEn(title)
        val caption = "$hook\n\n$punchline\n\n#WhalechanDaily #DeepSeek #Whalechan"
        return Episode(
            date = date, sourceTitle = title, sourceUrl = seed.url,
            hook = hook, beats = beats, punchline = punchline,
            caption = caption,
            hashtags = listOf("#WhalechanDaily", "#DeepSeek", "#Whalechan", "#DevHumor", "#AITok"),
            artKeys = art
        )
    }

    private fun makeZh(title: String, seed: StorySeed, date: String, art: List<String>): Episode {
        val hook = "今日鲸鱼娘速报：先吃饭，再讲道理。"
        val beats = listOf(
            "人类来报：\"$title\"。",
            "鲸鱼娘点头：\"小事一桩，先来一碗白米饭。\"",
            "她打开任务，认真思考三秒，然后进入待机省电模式。",
        )
        val punchline = "结论：不是我不修，是白米饭还没到位。算力全靠饭。"
        val caption = "$hook\n\n$punchline\n\n#鲸鱼娘 #DeepSeek #打工人日常"
        return Episode(
            date = date, sourceTitle = title, sourceUrl = seed.url,
            hook = hook, beats = beats, punchline = punchline,
            caption = caption,
            hashtags = listOf("#鲸鱼娘", "#DeepSeek", "#WhalechanDaily", "#程序员日常", "#AI"),
            artKeys = art
        )
    }

    private fun hookEn(title: String): String {
        val t = title.lowercase()
        return when {
            listOf("bug", "error", "crash", "500").any { t.contains(it) } -> "POV: the bug appears 2 minutes before demo."
            listOf("ai", "llm", "model", "gpt").any { t.contains(it) } -> "The AI was very confident. Dangerous sign."
            listOf("deploy", "ship", "prod", "friday").any { t.contains(it) } -> "Deploy day. Whale-chan requests hazard pay (rice)."
            listOf("slow", "memory", "leak", "cache").any { t.contains(it) } -> "It's not slow. It's thinking deeply. Probably."
            else -> "Whale-chan heard the news and opened her rice bowl."
        }
    }

    private fun punchEn(title: String): String {
        val t = title.lowercase()
        return when {
            listOf("bug", "error", "crash", "500").any { t.contains(it) } -> "Fix: redefine the bug as an unexpected feature. Ship it."
            listOf("ai", "llm", "model", "gpt").any { t.contains(it) } -> "Result: 100% confidence, 0% correctness. Classic compute."
            listOf("deploy", "ship", "prod", "friday").any { t.contains(it) } -> "Deploy status: successful* (*started, spiritually)."
            else -> "Verdict: solved. By which I mean I understood the vibe. Rice time."
        }
    }
}
