package com.shadow.whalechan.data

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
import kotlin.math.abs
import kotlin.random.Random

object StoryEngine {

    private val interesting = listOf(
        "bug","error","crash","broke","fail","fix","ai","model","llm","gpt","claude","gemini","code","coding","deploy",
        "server","memory","leak","data","sleep","tired","coffee","deadline","ship","hack",
        "rewrite","refactor","test","prod","outage","slow","race","cache","null","undefined",
        "python","rust","java","typescript","javascript","api","cloud","gpu","compute","token","prompt","agent"
    )

    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    /**
     * Fetch every enabled source in parallel (so a dead feed can't add 8s per feed),
     * then score and pick a story the user hasn't seen.
     * [onStage] reports progress 0..1 so the UI can show a real progress bar.
     */
    suspend fun findStory(
        settings: AppSettings,
        seenTitles: Set<String>,
        onStage: (Float, String) -> Unit = { _, _ -> },
    ): StorySeed = coroutineScope {
        onStage(0.06f, "Reading sources…")
        val feeds = mutableListOf<Pair<String, String>>()
        if (settings.sourceHn) feeds += "https://hnrss.org/frontpage" to "Hacker News"
        if (settings.sourceReddit) {
            feeds += "https://www.reddit.com/r/ProgrammersHumor/top.rss?t=day" to "Reddit"
            feeds += "https://www.reddit.com/r/ProgrammersHumor/hot.rss" to "Reddit"
        }
        if (settings.sourceAiRss) {
            feeds += "https://hnrss.org/newest?q=AI+OR+LLM+OR+GPT&points=20" to "AI"
            feeds += "https://hnrss.org/newest?q=bug+OR+outage+OR+deploy&points=10" to "Tech"
        }

        val results = feeds.map { (url, source) ->
            async(Dispatchers.IO) { fetchRss(url, source) }
        }.awaitAll()

        onStage(0.34f, "Scoring the stories…")
        val candidates = withContext(Dispatchers.Default) { results.flatten() }

        val fresh = candidates
            .filter { it.title.isNotBlank() }
            .filter { c -> seenTitles.none { seen -> sameStory(seen, c.title) } }
            .map { it.copy(score = score(it.title)) }
            .sortedByDescending { it.score }

        onStage(0.44f, "Picking a fresh story…")
        val top = fresh.take(8)
        if (top.isNotEmpty()) return@coroutineScope top[Random.nextInt(top.size)]

        // Everything was seen: allow a repeat, but avoid what is currently on screen.
        val any = candidates
            .filter { it.title.isNotBlank() }
            .filter { c -> seenTitles.none { sameStory(it, c.title) } }
            .map { it.copy(score = score(it.title)) }
            .sortedByDescending { it.score }
        any.firstOrNull() ?: fallback(seenTitles)
    }

    private fun sameStory(a: String, b: String): Boolean {
        val na = normalize(a)
        val nb = normalize(b)
        if (na == nb) return true
        val wa = na.split(" ").filter { it.length > 3 }.toSet()
        val wb = nb.split(" ").filter { it.length > 3 }.toSet()
        if (wa.isEmpty() || wb.isEmpty()) return false
        val overlap = wa.intersect(wb).size.toDouble() / minOf(wa.size, wb.size)
        return overlap >= 0.8
    }

    private fun normalize(s: String): String = s.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun score(title: String): Int {
        val t = title.lowercase()
        var s = 0
        interesting.forEach { if (t.contains(it)) s += 2 }
        if (t.length in 25..120) s += 2
        if (t.contains("?")) s += 1
        if (t.contains("how") || t.contains("why") || t.contains("when")) s += 1
        // penalize very generic or very long
        if (t.length < 15) s -= 2
        if (t.length > 160) s -= 2
        return s
    }

    private fun fetchRss(url: String, source: String): List<StorySeed> {
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "WhalechanDaily/0.0.3 (daily episode app)")
                setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val xml = stream?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299 || xml.isBlank()) emptyList() else parseRss(xml, source)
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
                    tag = parser.name?.lowercase().orEmpty()
                    if (tag == "item" || tag == "entry") { inItem = true; title = ""; link = "" }
                    if (inItem && tag == "link") {
                        val href = parser.getAttributeValue(null, "href")
                        if (!href.isNullOrBlank() && link.isBlank()) link = href
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inItem) {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotBlank()) {
                            when (tag) {
                                "title" -> if (title.isBlank()) title = text
                                "link" -> if (link.isBlank() && text.startsWith("http")) link = text
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val end = parser.name?.lowercase().orEmpty()
                    if (end == "item" || end == "entry") {
                        val cleaned = clean(title)
                        if (cleaned.isNotBlank()) out += StorySeed(title = cleaned, url = link.trim(), source = source, score = 0)
                        inItem = false
                    }
                    tag = ""
                }
            }
            event = try { parser.next() } catch (_: Throwable) { break }
        }
        return out.take(30)
    }

    private fun clean(s: String): String = s.replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&#x27;", "'").replace(Regex("\\s+"), " ").trim()

    fun fallback(seenTitles: Set<String>): StorySeed {
        val bank = listOf(
            StorySeed("When the bug fixes itself right before the demo", "", "Whalechan", 5),
            StorySeed("I will start writing the code right after one more bowl of rice", "", "Whalechan", 5),
            StorySeed("The model said it was confident and the server said 500", "", "Whalechan", 5),
            StorySeed("Refactor day one: deleted everything for clarity", "", "Whalechan", 5),
            StorySeed("Deploying on Friday is a trust exercise", "", "Whalechan", 5),
            StorySeed("The tests pass locally and nowhere else on earth", "", "Whalechan", 5),
            StorySeed("AI assistant helps by creating three new bugs", "", "Whalechan", 5),
            StorySeed("I optimized the code by not running it", "", "Whalechan", 5),
            StorySeed("Production is down but my confidence is up", "", "Whalechan", 5),
            StorySeed("The hotfix created a hotter fix", "", "Whalechan", 5),
            StorySeed("Meeting could have been a prompt", "", "Whalechan", 5),
            StorySeed("I asked the LLM for one line and got a framework", "", "Whalechan", 5),
            StorySeed("The deadline moved closer while I was thinking", "", "Whalechan", 5),
            StorySeed("Cache invalidation and naming things ruined my day", "", "Whalechan", 5),
        )
        val fresh = bank.filter { b -> seenTitles.none { sameStory(it, b.title) } }
        val pickFrom = if (fresh.isNotEmpty()) fresh else bank
        return pickFrom[abs((today() + System.currentTimeMillis()).hashCode()) % pickFrom.size]
    }

    fun makeEpisode(seed: StorySeed, settings: AppSettings, date: String = today(), forceFresh: Boolean = false): Episode {
        val lang = settings.language
        val salt = if (forceFresh) System.currentTimeMillis().toInt() else date.hashCode()
        val art = pickArt(seed.title, salt)
        return if (lang == "zh") makeZh(seed, date, art, salt) else makeEn(seed, date, art, salt)
    }

    private fun artPool(): List<String> = listOf(
        "whalechan-standard-character-portrait.webp",
        "whalechan-comic-brain-backup-recovery.webp",
        "whalechan-comic-fat-whale-wordplay.webp",
        "whalechan-comic-perfect-start-rate.webp",
        "whalechan-comic-refrigerator-loophole.webp",
        "whalechan-comic-script-deletion-meaning-theft.webp",
        "whalechan-comic-start-writing-loop.webp",
        "whalechan-post-low-power-mode.webp",
        "whalechan-post-rice-to-reason.webp",
        "whalechan-banner-rice-bowl-closeup.webp",
    )

    private fun pickArt(title: String, salt: Int): List<String> {
        val t = title.lowercase()
        val pool = artPool()
        val seed = abs(t.hashCode() + salt)

        val heroes = listOf(
            "whalechan-standard-character-portrait.webp",
            "whalechan-post-rice-to-reason.webp",
            "whalechan-post-low-power-mode.webp",
            "whalechan-banner-rice-bowl-closeup.webp",
        )
        val hero = heroes[seed % heroes.size]

        val comic = when {
            listOf("bug","error","crash","fail","broke","500","outage","incident").any { t.contains(it) } -> "whalechan-comic-script-deletion-meaning-theft.webp"
            listOf("start","soon","later","procrast","delay","deadline","meeting").any { t.contains(it) } -> "whalechan-comic-start-writing-loop.webp"
            listOf("loop","repeat","again","same","retry").any { t.contains(it) } -> "whalechan-comic-perfect-start-rate.webp"
            listOf("fridge","eat","food","rice","hungry","coffee").any { t.contains(it) } -> "whalechan-comic-refrigerator-loophole.webp"
            listOf("memory","brain","forget","context","token").any { t.contains(it) } -> "whalechan-comic-brain-backup-recovery.webp"
            else -> listOf(
                "whalechan-comic-fat-whale-wordplay.webp",
                "whalechan-comic-perfect-start-rate.webp",
                "whalechan-comic-script-deletion-meaning-theft.webp",
                "whalechan-comic-brain-backup-recovery.webp"
            )[seed % 4]
        }

        val rest = pool.filter { it != hero && it != comic }
            .shuffled(Random(seed))
        val picks = (listOf(hero, comic) + rest).distinct()
        val unique = mutableListOf<String>()
        for (i in 0 until 5) unique += picks[i % picks.size]
        return unique.distinct()
    }

    private enum class Mood { BUG, AI, DEPLOY, SLOW, META }

    private fun mood(title: String): Mood {
        val t = title.lowercase()
        return when {
            listOf("bug","error","crash","fail","broke","500","null","undefined","outage","incident","test").any { t.contains(it) } -> Mood.BUG
            listOf("ai","llm","model","gpt","claude","gemini","prompt","agent","token","gpu").any { t.contains(it) } -> Mood.AI
            listOf("deploy","ship","prod","friday","release","build","ci","merge").any { t.contains(it) } -> Mood.DEPLOY
            listOf("slow","memory","leak","cache","perf","latency","timeout").any { t.contains(it) } -> Mood.SLOW
            else -> Mood.META
        }
    }

    private fun makeEn(seed: StorySeed, date: String, art: List<String>, salt: Int): Episode {
        val title = seed.title
        val m = mood(title)
        val r = Random(abs(title.hashCode() + salt))

        val hooks = when (m) {
            Mood.BUG -> listOf("POV: the bug appears 2 minutes before demo.", "Breaking: the bug says 'not my fault'.", "The code worked. Then reality loaded.")
            Mood.AI -> listOf("The AI was very confident. Dangerous sign.", "AI update: it understood everything except the task.", "The model answered instantly. Wrong, but instantly.")
            Mood.DEPLOY -> listOf("Deploy day. Whale-chan requests hazard pay (rice).", "Ship it, they said. It will be fun, they said.", "Release checklist: hope, pray, refresh.")
            Mood.SLOW -> listOf("It's not slow. It's thinking deeply. Probably.", "Performance report: the app is taking a nap.", "The system is fast. Just not in this universe.")
            Mood.META -> listOf("Whale-chan heard the news and opened her rice bowl.", "New tech drama dropped. Whale-chan is on standby.", "Another day, another 'quick fix'.")
        }
        val beat1 = listOf(
            "The humans report: \"$title\".",
            "Incoming headline: \"$title\".",
            "Alert from the surface world: \"$title\"."
        ).random(r)
        val beat2 = when (m) {
            Mood.BUG -> listOf("Whale-chan squints. \"Classic. Did you try feeding it white rice?\"", "Whale-chan nods. \"A bug is just a surprise feature asking for love.\"")
            Mood.AI -> listOf("Whale-chan tilts her head. \"Big compute, tiny common sense. Relatable.\"", "Whale-chan: \"I too answer with confidence when I want snacks.\"")
            Mood.DEPLOY -> listOf("Whale-chan packs snacks. \"Deploying means never saying sorry in advance.\"", "Whale-chan salutes. \"To prod we go. Bring rice.\"")
            Mood.SLOW -> listOf("Whale-chan whispers: \"Let it cook. Like rice. But slower.\"", "Whale-chan checks pulse. \"It's alive. Just on energy-saving mode.\"")
            Mood.META -> listOf("Whale-chan nods calmly. \"I can solve this. After one bowl of white rice.\"", "Whale-chan opens the case file. Then opens a bigger bowl.")
        }.random(r)
        val beat3 = listOf(
            "She opens the task, stares at it, and enters Deep Reasoning Mode (standby).",
            "Three seconds of intense thought... and she powers down to save compute.",
            "She types one command. It was 'lunch'. Technically correct."
        ).random(r)
        val punchlines = when (m) {
            Mood.BUG -> listOf("Fix: redefine the bug as an unexpected feature. Ship it.", "Solution found: close laptop, open rice cooker.", "Status: fixed in my mind. Production can wait.")
            Mood.AI -> listOf("Result: 100% confidence, 0% correctness. Classic compute.", "Conclusion: the AI needs what we all need. More rice.", "Final answer: brilliant, detailed, and about the wrong thing.")
            Mood.DEPLOY -> listOf("Deploy status: successful* (*started, spiritually).", "It shipped. Nobody breathe. Especially the server.", "Rollback plan: pretend it was a demo.")
            Mood.SLOW -> listOf("Optimization complete: I stopped watching it.", "Bottleneck identified: it's Monday.", "Verdict: not a bug. It's a dramatic pause.")
            Mood.META -> listOf("Verdict: solved. By which I mean I understood the vibe. Rice time.", "Case closed. The real fix was the rice we ate along the way.", "Takeaway: every problem is smaller after carbs.")
        }
        val hook = hooks.random(r)
        val punchline = punchlines.random(r)
        val beats = listOf(beat1, beat2, beat3)
        val sourceLine = if (seed.source.isNotBlank()) "Source: ${seed.source}" else "Source: Whale-chan"
        val caption = buildString {
            append(hook)
            append("\n\n")
            append(title)
            append("\n\n")
            append(punchline)
            append("\n\n")
            append(sourceLine)
            append("\n#WhalechanDaily #DeepSeek #Whalechan #DevHumor #AITok")
        }
        return Episode(
            date = date,
            sourceTitle = title,
            sourceUrl = seed.url,
            hook = hook,
            beats = beats,
            punchline = punchline,
            caption = caption,
            hashtags = listOf("#WhalechanDaily", "#DeepSeek", "#Whalechan", "#DevHumor", "#AITok"),
            artKeys = art
        )
    }

    private fun makeZh(seed: StorySeed, date: String, art: List<String>, salt: Int): Episode {
        val title = seed.title
        val m = mood(title)
        val r = Random(abs(title.hashCode() + salt))
        val hooks = when (m) {
            Mood.BUG -> listOf("突发：Bug 在演示前两分钟准时上班。", "代码刚跑通，现实就掉线了。", "警报：这个 bug 自称不是它的锅。")
            Mood.AI -> listOf("AI 很自信。问题就在这里。", "模型秒回了，答案也秒错了。", "大算力上线，小常识离线。")
            Mood.DEPLOY -> listOf("上线日，鲸鱼娘先申请一碗风险补贴饭。", "他们说：发版吧，很好玩的。", "上线清单：祈祷、刷新、再祈祷。")
            Mood.SLOW -> listOf("它不是慢，它是在深度思考。大概。", "性能报告：系统正在午睡。", "不是卡了，是在省电模式里悟道。")
            Mood.META -> listOf("鲸鱼娘听完新闻，先把饭碗打开了。", "今日科技瓜已到，鲸鱼娘待机围观。", "又是一个“马上就好”的需求。")
        }
        val beat1 = listOf(
            "人类来报：\"$title\"。",
            "前线消息：\"$title\"。",
            "地表播报：\"$title\"。"
        ).random(r)
        val beat2 = when (m) {
            Mood.BUG -> listOf("鲸鱼娘眯眼：\"经典。你喂它白米饭了吗？\"", "鲸鱼娘点头：\"Bug 只是想被爱的惊喜功能。\"")
            Mood.AI -> listOf("鲸鱼娘歪头：\"算力很大，常识很小。懂了。\"", "鲸鱼娘：\"我也会在饿的时候自信胡说。\"")
            Mood.DEPLOY -> listOf("鲸鱼娘背好零食：\"上生产，带饭。\"", "鲸鱼娘敬礼：\"能发就发，命交白米饭。\"")
            Mood.SLOW -> listOf("鲸鱼娘小声说：\"让它煮一会，像饭一样。\"", "鲸鱼娘摸了摸：\"还活着，只是在省电。\"")
            Mood.META -> listOf("鲸鱼娘点头：\"小事一桩，先来一碗白米饭。\"", "鲸鱼娘打开案卷，又打开了更大的饭碗。")
        }.random(r)
        val beat3 = listOf(
            "她认真思考三秒，然后进入待机省电模式。",
            "她敲下一行命令：lunch。技术上没毛病。",
            "深度推理启动中……已切换到低功耗嗑饭模式。"
        ).random(r)
        val punchlines = when (m) {
            Mood.BUG -> listOf("修复方案：把 Bug 重新定义为惊喜特性。", "结论：先关电脑，再开电饭煲。", "状态：我心里已经修好了。")
            Mood.AI -> listOf("结果：100% 自信，0% 正确。很能算。", "结论：模型缺的不是参数，是碳水。", "最终回答：精彩、详细、答非所问。")
            Mood.DEPLOY -> listOf("上线状态：成功*（*精神上）。", "发上去了。谁都别动，尤其是服务器。", "回滚方案：就说这是演示环境。")
            Mood.SLOW -> listOf("优化完成：我不看了就不慢了。", "瓶颈定位：今天是星期一。", "结论：不是 Bug，是戏剧性停顿。")
            Mood.META -> listOf("结论：不是我不修，是白米饭还没到位。", "案子结了，真正修好我的是碳水。", " takeaway：吃饱后，问题会小一点。")
        }
        val hook = hooks.random(r)
        val punchline = punchlines.random(r)
        val beats = listOf(beat1, beat2, beat3)
        val sourceLine = if (seed.source.isNotBlank()) "来源：${seed.source}" else "来源：Whale-chan"
        val caption = buildString {
            append(hook)
            append("\n\n")
            append(title)
            append("\n\n")
            append(punchline)
            append("\n\n")
            append(sourceLine)
            append("\n#鲸鱼娘 #DeepSeek #WhalechanDaily #程序员日常 #AI")
        }
        return Episode(
            date = date,
            sourceTitle = title,
            sourceUrl = seed.url,
            hook = hook,
            beats = beats,
            punchline = punchline,
            caption = caption,
            hashtags = listOf("#鲸鱼娘", "#DeepSeek", "#WhalechanDaily", "#程序员日常", "#AI"),
            artKeys = art
        )
    }
}
