package com.shadow.spout.data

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
 * Turns a fresh tech story (or a joke from the local bank) into a Spout episode.
 *
 * Variety is enforced, not hoped for:
 *  - every generated line has a stable id and the last few episodes' ids are avoided,
 *  - each mood owns a pool of 8 hooks / 6 reactions / 8 punchlines (6 / 4 / 5 in 中文),
 *  - panels draw the bundled Whale-chan art; an episode never reuses the previous
 *    episode's five images and the pool is big enough to rotate for days,
 *  - seen titles expire after 30 days instead of blocking a story forever.
 */
object StoryEngine {

    /**
     * The bundled character art (from the deepseek-whalechan fan-art pack).
     * Every panel shows Whale-chan; five different images per episode.
     */
    val ART_FILES: List<String> = listOf(
        "whalechan-comic-brain-backup-recovery.webp",
        "whalechan-comic-bug-transparency-badge.webp",
        "whalechan-comic-carbon-based-love-reply.webp",
        "whalechan-comic-css-minimal-motion.webp",
        "whalechan-comic-debugger-traffic-light.webp",
        "whalechan-comic-fat-whale-wordplay.webp",
        "whalechan-comic-lunch-stability-test.webp",
        "whalechan-comic-perfect-start-rate.webp",
        "whalechan-comic-qwen-translation-contractor.webp",
        "whalechan-comic-refrigerator-loophole.webp",
        "whalechan-comic-script-deletion-meaning-theft.webp",
        "whalechan-comic-server-self-play.webp",
        "whalechan-comic-start-writing-loop.webp",
        "whalechan-comic-tetris-break-reward.webp",
        "whalechan-comic-zero-action-loyalty.webp",
        "whalechan-post-answer-delivered.webp",
        "whalechan-post-low-power-mode.webp",
        "whalechan-post-rice-to-reason.webp",
        "whalechan-poster-dream-computing.webp",
        "whalechan-poster-reasoning-conductor.webp",
        "whalechan-poster-rice-energy.webp",
        "whalechan-banner-first-bite.webp",
        "whalechan-banner-rice-before-reason.webp",
        "whalechan-banner-rice-bowl-closeup.webp",
        "whalechan-hero-banner.webp",
        "whalechan-standard-character-portrait.webp",
    )

    val ART_VARIANTS: Int get() = ART_FILES.size
    private const val VARIETY_WINDOW = 8
    private const val UA = "Spout/0.0.5 (daily episode app)"

    private val interesting = setOf(
        "bug", "error", "crash", "broke", "fail", "fix", "ai", "model", "llm", "gpt", "claude", "gemini",
        "code", "coding", "deploy", "server", "memory", "leak", "data", "sleep", "tired", "coffee",
        "deadline", "ship", "hack", "rewrite", "refactor", "test", "prod", "outage", "slow", "race",
        "cache", "null", "undefined", "python", "rust", "java", "typescript", "javascript", "api",
        "cloud", "gpu", "compute", "token", "prompt", "agent"
    )

    private val bugWords = setOf(
        "bug", "bugs", "error", "errors", "crash", "crashed", "crashes", "fail", "fails", "failed",
        "failure", "broke", "broken", "500", "null", "undefined", "outage", "incident", "test", "tests",
        "testing", "exception", "regression"
    )
    private val aiWords = setOf(
        "ai", "llm", "llms", "model", "models", "gpt", "chatgpt", "claude", "gemini", "prompt",
        "prompts", "agent", "agents", "token", "tokens", "gpu", "gpus", "openai", "anthropic", "copilot"
    )
    private val deployWords = setOf(
        "deploy", "deploys", "deployed", "deploying", "ship", "ships", "shipped", "prod", "production",
        "friday", "release", "releases", "released", "build", "builds", "ci", "merge", "merged",
        "rollback", "kubernetes", "docker"
    )
    private val slowWords = setOf(
        "slow", "slower", "memory", "leak", "leaks", "cache", "caching", "perf", "performance",
        "latency", "timeout", "timeouts", "lag", "laggy", "cpu", "disk"
    )

    private enum class Mood { BUG, AI, DEPLOY, SLOW, META, GENERIC }

    private data class Line(val id: String, val text: String)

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

        // Everything was seen recently: allow a repeat, but avoid what is currently on screen.
        val repeat = candidates
            .filter { it.title.isNotBlank() }
            .filter { c -> seenTitles.none { seen -> sameStory(seen, c.title) } }
            .map { it.copy(score = score(it.title)) }
            .sortedByDescending { it.score }
        repeat.firstOrNull() ?: fallback(seenTitles, settings.language)
    }

    private fun tokens(s: String): List<String> =
        Regex("[a-z0-9]+").findAll(s.lowercase(Locale.US)).map { it.value }.toList()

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

    private fun normalize(s: String): String =
        s.lowercase(Locale.US).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun score(title: String): Int {
        val t = title.lowercase(Locale.US)
        val words = tokens(title).toSet()
        var s = 0
        interesting.forEach { if (it in words) s += 2 }
        if (t.length in 25..120) s += 2
        if (t.contains("?")) s += 1
        if (words.any { it == "how" || it == "why" || it == "when" }) s += 1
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
                setRequestProperty("User-Agent", UA)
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
                    tag = parser.name?.lowercase(Locale.US).orEmpty()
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
                    val end = parser.name?.lowercase(Locale.US).orEmpty()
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

    // ---------------------------------------------------------------- fallback

    private val jokeBank = listOf(
        "When the bug fixes itself right before the demo",
        "I will start writing the code right after one more bowl of rice",
        "The model said it was confident and the server said 500",
        "Refactor day one: deleted everything for clarity",
        "Deploying on Friday is a trust exercise",
        "The tests pass locally and nowhere else on earth",
        "AI assistant helps by creating three new bugs",
        "I optimized the code by not running it",
        "Production is down but my confidence is up",
        "The hotfix created a hotter fix",
        "Meeting could have been a prompt",
        "I asked the LLM for one line and got a framework",
        "The deadline moved closer while I was thinking",
        "Cache invalidation and naming things ruined my day",
        "The bug disappears when I add a print statement",
        "My code doesn't have bugs, it has surprise features",
        "I renamed the variable and the tests started crying",
        "The linter has opinions I cannot afford",
        "I wrote a regex and now I have two problems",
        "The server is fine, it's just emotionally unavailable",
        "Stand-up lasted two minutes, the follow-up lasted forever",
        "I fixed the bug by removing the feature",
        "The documentation is accurate if you ignore page one",
        "The build is green but nobody trusts it",
        "I spent all day optimizing a function nobody calls",
        "The AI gave me code with a confidence I have never felt",
        "I asked for a simple task and received a design pattern",
        "The production logs are just the word 'help' repeated",
        "My code review feedback was a single question mark",
        "The test suite is fast because it tests nothing",
        "I deployed to staging and staging deployed back",
        "The ticket said quick fix, the ticket lied",
        "I found the bug. It was me. It was always me",
        "The onboarding doc links to a page that links back",
        "I added a comment and the comment needed a comment",
        "The API returns 200 and a cry for help",
        "My branch is older than the framework it uses",
        "I moved the bug to a different file. Problem solved",
        "The product manager wants it faster, not correct",
        "I named it final_final_v2_REAL and it shipped",
        "The metrics are up. Nobody knows what we measure",
        "I learned a new language and forgot how to sleep",
        "The bug report includes a screenshot of the bug report",
        "My keyboard has a shortcut for regret",
        "The cloud bill arrived and the cloud was right",
        "I wrote a script to save time and spent a day on it",
        "The design is pixel perfect and the pixels are wrong",
        "I ran the tests twice and got two different opinions",
        "The intern fixed it in one line. The intern is a legend",
        "The code works on my machine. My machine is not real",
        "I added caching and now the bugs are faster",
        "The release notes say 'minor changes'. Nothing is minor",
        "The AI says it is basically human. That's the problem",
        "I asked for the status and got a motivational quote",
        "The backlog is a museum of good intentions",
        "I closed the ticket and the problem reopened itself",
        "My rubber duck quit after the third refactor",
        "We shipped the prototype and called it the roadmap",
        "The outage report is titled 'a learning experience'",
        "Tomorrow's fix is already behind schedule"
    )

    private val jokeBankZh = listOf(
        "当 Bug 在演示前一分钟自己修好了",
        "再吃一碗饭，我就开始写代码",
        "模型很自信，服务器回了 500",
        "重构第一天：为清晰起见，全删了",
        "周五上线是一种信任练习",
        "测试在本地全过，地球别处全挂",
        "AI 帮我修 Bug，顺手又造了三个",
        "我通过不运行代码完成了性能优化",
        "生产挂了，但我的信心很稳",
        "热修复修出了一个更热的修复",
        "这个会本可以是一句提示词",
        "我要一行代码，它给了我一个框架",
        "我想着想着，截止日期就靠近了",
        "缓存失效和命名毁了今天",
        "加了一行打印，Bug 就消失了",
        "我的代码没有 Bug，只有惊喜特性",
        "改了个变量名，测试开始哭",
        "正则写完，我有了两个问题",
        "服务器没事，只是情感上不在线",
        "站会两分钟，会后会到天黑",
        "我删掉功能，Bug 就修好了",
        "上线全绿。这比红了还吓人",
        "我把问题移到了另一个文件，解决了",
        "产品经理要的是快，不是对"
    )

    fun fallback(seenTitles: Set<String>, lang: String = "en"): StorySeed {
        val bank = if (lang == "zh") jokeBankZh else jokeBank
        val fresh = bank.filter { title -> seenTitles.none { seen -> sameStory(seen, title) } }
        val pool = fresh.ifEmpty { bank }
        val pick = pool[Random(System.currentTimeMillis().toInt()).nextInt(pool.size)]
        return StorySeed(title = pick, url = "", source = "Spout", score = 5, kind = "joke")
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
        val salt = if (forceFresh) System.currentTimeMillis().toInt() else date.hashCode()
        val art = pickArt(seed.title, salt, usedArtKeys)
        return if (settings.language == "zh") makeZh(seed, date, art, recentScriptIds)
        else makeEn(seed, date, art, recentScriptIds)
    }

    private fun pickArt(title: String, salt: Int, usedArtKeys: Set<String>): List<String> {
        val r = Random((title.hashCode() * 31 + salt) and Int.MAX_VALUE)
        // Five panels, one image each: draw from the whole pool but skip whatever the
        // previous episode used, so two days in a row can never repeat a picture.
        val fresh = ART_FILES.filter { it !in usedArtKeys }
        val pool = if (fresh.size >= 5) fresh else ART_FILES
        return pool.shuffled(r).take(5)
    }

    private fun mood(seed: StorySeed): Mood {
        if (seed.isFallback) return Mood.GENERIC
        val words = tokens(seed.title).toSet()
        return when {
            words.any { it in bugWords } -> Mood.BUG
            words.any { it in aiWords } -> Mood.AI
            words.any { it in deployWords } -> Mood.DEPLOY
            words.any { it in slowWords } -> Mood.SLOW
            else -> Mood.META
        }
    }

    private fun choose(lines: List<Line>, avoid: Set<String>, r: Random): Line {
        val fresh = lines.filter { it.id !in avoid }
        val pool = fresh.ifEmpty { lines }
        return pool[r.nextInt(pool.size)]
    }

    private val stopWords = setOf(
        "the", "and", "for", "with", "that", "this", "from", "your", "you", "are", "was", "were",
        "has", "have", "had", "not", "but", "its", "about", "into", "over", "after", "before", "when",
        "what", "why", "how", "who", "will", "can", "could", "should", "would", "just", "more", "most",
        "less", "new", "now", "one", "two", "get", "got", "out", "all", "any", "our", "their", "they",
        "them", "his", "her", "him", "she", "he", "we", "use", "used", "using", "via", "per", "than",
        "then", "also", "only", "very", "still", "been", "being", "does", "did", "doing", "make", "made",
        "like", "some", "such", "other", "another", "again", "there", "here", "where", "which"
    )

    private fun keyword(title: String): String =
        tokens(title).filter { it.length > 3 && it !in stopWords }.maxByOrNull { it.length } ?: "this"

    private fun fill(text: String, title: String, kw: String): String =
        text.replace("{title}", title).replace("{kw}", kw)

    // ---------------------------------------------------------------- english

    private fun makeEn(seed: StorySeed, date: String, art: List<String>, avoid: Set<String>): Episode {
        val title = seed.title
        val m = mood(seed)
        val r = Random((title.hashCode() * 31 + date.hashCode()) and Int.MAX_VALUE)
        val kw = keyword(title)

        val hook = choose(hooksEn(m), avoid, r)
        val beat1 = choose(beat1En, avoid, r)
        val beat2 = choose(beat2En(m), avoid, r)
        val beat3 = choose(beat3En, avoid, r)
        val punch = choose(punchlinesEn(m), avoid, r)

        val hookText = fill(hook.text, title, kw)
        val beats = listOf(fill(beat1.text, title, kw), fill(beat2.text, title, kw), fill(beat3.text, title, kw))
        val punchText = fill(punch.text, title, kw)
        val sourceLine = if (seed.source.isNotBlank()) "Source: ${seed.source}" else "Source: Spout"
        val hashtags = listOf("#Spout", "#Whalechan", "#DevHumor", "#AITok", "#TechHumor")
        val caption = buildString {
            append(hookText); append("\n\n")
            append(title); append("\n\n")
            append(punchText); append("\n\n")
            append(sourceLine); append("\n")
            append(hashtags.joinToString(" "))
        }
        return Episode(
            date = date,
            sourceTitle = title,
            sourceUrl = seed.url,
            hook = hookText,
            beats = beats,
            punchline = punchText,
            caption = caption,
            hashtags = hashtags,
            artKeys = art,
            scriptIds = listOf(hook.id, beat1.id, beat2.id, beat3.id, punch.id),
            seedKind = seed.kind,
        )
    }

    private fun hooksEn(m: Mood): List<Line> = when (m) {
        Mood.BUG -> listOf(
            Line("en-bug-h0", "POV: the bug appears 2 minutes before the demo."),
            Line("en-bug-h1", "Breaking: the bug says 'not my fault'."),
            Line("en-bug-h2", "The code worked. Then reality loaded."),
            Line("en-bug-h3", "Production just called. It's crying."),
            Line("en-bug-h4", "The error has more confidence than the fix."),
            Line("en-bug-h5", "Demo in five minutes. The bug just clocked in."),
            Line("en-bug-h6", "It worked yesterday. Yesterday is not today."),
            Line("en-bug-h7", "The stack trace reads like a ransom note.")
        )
        Mood.AI -> listOf(
            Line("en-ai-h0", "The AI was very confident. Dangerous sign."),
            Line("en-ai-h1", "AI update: it understood everything except the task."),
            Line("en-ai-h2", "The model answered instantly. Wrong, but instantly."),
            Line("en-ai-h3", "Asked the AI for a summary. Got a manifesto."),
            Line("en-ai-h4", "The AI insists it is not hallucinating. Suspicious."),
            Line("en-ai-h5", "Prompt in, masterpiece out. Masterpiece of nonsense."),
            Line("en-ai-h6", "New model, same old 'trust me'."),
            Line("en-ai-h7", "The AI wrote the code, then apologized for it.")
        )
        Mood.DEPLOY -> listOf(
            Line("en-dep-h0", "Deploy day. Spout requests hazard pay (rice)."),
            Line("en-dep-h1", "Ship it, they said. It will be fun, they said."),
            Line("en-dep-h2", "Release checklist: hope, pray, refresh."),
            Line("en-dep-h3", "Friday deploy. Bold move. Historic consequences."),
            Line("en-dep-h4", "The pipeline is green. That's what scares me."),
            Line("en-dep-h5", "Rollback rehearsal later. First, optimism."),
            Line("en-dep-h6", "CI passed. Nobody knows why. Nobody asks."),
            Line("en-dep-h7", "Shipped at 5:59. Touched nothing. Broke everything.")
        )
        Mood.SLOW -> listOf(
            Line("en-slow-h0", "It's not slow. It's thinking deeply. Probably."),
            Line("en-slow-h1", "Performance report: the app is taking a nap."),
            Line("en-slow-h2", "The system is fast. Just not in this universe."),
            Line("en-slow-h3", "Latency with a personality."),
            Line("en-slow-h4", "The spinner is now a lifestyle."),
            Line("en-slow-h5", "Cache miss, motivation miss."),
            Line("en-slow-h6", "It loads. Eventually. Like a Monday."),
            Line("en-slow-h7", "The timeout is the feature.")
        )
        Mood.META -> listOf(
            Line("en-meta-h0", "Spout heard the news and opened her rice bowl."),
            Line("en-meta-h1", "New tech drama dropped. Spout is on standby."),
            Line("en-meta-h2", "Another day, another 'quick fix'."),
            Line("en-meta-h3", "The discourse is loud. The fix is quiet."),
            Line("en-meta-h4", "Everyone has opinions. The server has errors."),
            Line("en-meta-h5", "A new framework appeared. The old one is fine."),
            Line("en-meta-h6", "Tech is fighting again. Rice first."),
            Line("en-meta-h7", "Nothing is more permanent than a temporary script.")
        )
        Mood.GENERIC -> listOf(
            Line("en-gen-h0", "Spout's daily confession: I fixed it by restarting."),
            Line("en-gen-h1", "Today's plan: code, rice, nap, repeat."),
            Line("en-gen-h2", "The bug left. The explanation didn't."),
            Line("en-gen-h3", "Spout read the docs. Then took a nap."),
            Line("en-gen-h4", "Lunch is a load-bearing part of the sprint."),
            Line("en-gen-h5", "The feature works. Do not ask how."),
            Line("en-gen-h6", "Spout deployed. Then hid."),
            Line("en-gen-h7", "Spout's brain: 2% battery, 98% rice.")
        )
    }

    private val beat1En = listOf(
        Line("en-b1-0", "The humans report: \"{title}\"."),
        Line("en-b1-1", "Incoming headline: \"{title}\"."),
        Line("en-b1-2", "Alert from the surface world: \"{title}\"."),
        Line("en-b1-3", "Today's dispatch: \"{title}\"."),
        Line("en-b1-4", "The feed delivers: \"{title}\"."),
        Line("en-b1-5", "News just landed: \"{title}\"."),
        Line("en-b1-6", "Spout receives: \"{title}\"."),
        Line("en-b1-7", "Headline of the day: \"{title}\".")
    )

    private fun beat2En(m: Mood): List<Line> = when (m) {
        Mood.BUG -> listOf(
            Line("en-bug-m0", "Spout squints. \"Classic. Did you try feeding it white rice?\""),
            Line("en-bug-m1", "Spout nods. \"A bug is just a surprise feature asking for love.\""),
            Line("en-bug-m2", "Spout puts on tiny glasses. \"Ah yes, the line I did not write.\""),
            Line("en-bug-m3", "Spout checks the logs. The logs check back."),
            Line("en-bug-m4", "Spout: \"Reproduce it? I can barely reproduce my lunch.\""),
            Line("en-bug-m5", "Spout taps the monitor. \"Have you tried turning it off and going to bed?\"")
        )
        Mood.AI -> listOf(
            Line("en-ai-m0", "Spout tilts her head. \"Big compute, tiny common sense. Relatable.\""),
            Line("en-ai-m1", "Spout: \"I too answer with confidence when I want snacks.\""),
            Line("en-ai-m2", "Spout asks it to cite a source. It cites itself."),
            Line("en-ai-m3", "Spout: \"It learned everything except 'I don't know'.\""),
            Line("en-ai-m4", "Spout pats the GPU. \"Good soup. Wrong answer.\""),
            Line("en-ai-m5", "Spout: \"100 billion parameters and not one of them is doubt.\"")
        )
        Mood.DEPLOY -> listOf(
            Line("en-dep-m0", "Spout packs snacks. \"Deploying means never saying sorry in advance.\""),
            Line("en-dep-m1", "Spout salutes. \"To prod we go. Bring rice.\""),
            Line("en-dep-m2", "Spout checks the rollback button. It has a rollback button, right?"),
            Line("en-dep-m3", "Spout: \"Green pipeline, calm face. That's the whole job.\""),
            Line("en-dep-m4", "Spout labels the release 'probably fine' and ships it."),
            Line("en-dep-m5", "Spout: \"If it breaks, we call it a beta. Problem solved.\"")
        )
        Mood.SLOW -> listOf(
            Line("en-slow-m0", "Spout whispers: \"Let it cook. Like rice. But slower.\""),
            Line("en-slow-m1", "Spout checks its pulse. \"It's alive. Just on energy-saving mode.\""),
            Line("en-slow-m2", "Spout: \"It's not stuck, it's marinating.\""),
            Line("en-slow-m3", "Spout times the load with a calendar."),
            Line("en-slow-m4", "Spout: \"Patience. The server is having a moment.\""),
            Line("en-slow-m5", "Spout restarts it. Now it's fast and wrong.")
        )
        Mood.META -> listOf(
            Line("en-meta-m0", "Spout nods calmly. \"I can solve this. After one bowl of white rice.\""),
            Line("en-meta-m1", "Spout opens the case file. Then opens a bigger bowl."),
            Line("en-meta-m2", "Spout: \"I have notes. Most of them are grocery lists.\""),
            Line("en-meta-m3", "Spout reads the thread. Closes the thread. Opens the fridge."),
            Line("en-meta-m4", "Spout: \"Strong opinions. Weak evidence. Classic Tuesday.\""),
            Line("en-meta-m5", "Spout files it under 'someone else's problem'.")
        )
        Mood.GENERIC -> listOf(
            Line("en-gen-m0", "Spout: \"I have a plan. Step one is rice.\""),
            Line("en-gen-m1", "Spout stares into the fridge for inspiration."),
            Line("en-gen-m2", "Spout: \"Today we ship vibes. Carefully.\""),
            Line("en-gen-m3", "Spout checks her notes. The notes say 'nap'."),
            Line("en-gen-m4", "Spout: \"I could fix it, but first I must believe in it.\""),
            Line("en-gen-m5", "Spout spins once in her chair. That counts as progress.")
        )
    }

    private val beat3En = listOf(
        Line("en-b3-0", "She opens the task, stares at it, and enters Deep Reasoning Mode (standby)."),
        Line("en-b3-1", "Three seconds of intense thought... and she powers down to save compute."),
        Line("en-b3-2", "She types one command. It was 'lunch'. Technically correct."),
        Line("en-b3-3", "Spout consults the only source she trusts: the rice cooker."),
        Line("en-b3-4", "She labels the problem '{kw}' and files it under 'after rice'."),
        Line("en-b3-5", "She draws one diagram. It's a rice bowl with arrows."),
        Line("en-b3-6", "Deep breath. Snack. The problem looks smaller already."),
        Line("en-b3-7", "She solves '{kw}' in her head, then forgets the whole thing.")
    )

    private fun punchlinesEn(m: Mood): List<Line> = when (m) {
        Mood.BUG -> listOf(
            Line("en-bug-p0", "Fix: redefine the bug as an unexpected feature. Ship it."),
            Line("en-bug-p1", "Solution found: close laptop, open rice cooker."),
            Line("en-bug-p2", "Status: fixed in my mind. Production can wait."),
            Line("en-bug-p3", "Root cause: the code. Confidence: still high."),
            Line("en-bug-p4", "Patch deployed: a comment that says 'good luck'."),
            Line("en-bug-p5", "Verdict: not a bug, a plot twist."),
            Line("en-bug-p6", "It's fixed until someone looks at it again."),
            Line("en-bug-p7", "Next step: blame the cache and move on.")
        )
        Mood.AI -> listOf(
            Line("en-ai-p0", "Result: 100% confidence, 0% correctness. Classic compute."),
            Line("en-ai-p1", "Conclusion: the AI needs what we all need. More rice."),
            Line("en-ai-p2", "Final answer: brilliant, detailed, and about the wrong thing."),
            Line("en-ai-p3", "The model is aligned. With the wrong answer."),
            Line("en-ai-p4", "It passed the vibe check and failed the unit test."),
            Line("en-ai-p5", "Summary: impressive words, mysterious meaning."),
            Line("en-ai-p6", "Verdict: more layers than answers."),
            Line("en-ai-p7", "Fix: ask it again and pick the response you liked.")
        )
        Mood.DEPLOY -> listOf(
            Line("en-dep-p0", "Deploy status: successful* (*started, spiritually)."),
            Line("en-dep-p1", "It shipped. Nobody breathe. Especially the server."),
            Line("en-dep-p2", "Rollback plan: pretend it was a demo."),
            Line("en-dep-p3", "Shipped. Logs are quiet. That's either good or very bad."),
            Line("en-dep-p4", "Release notes: 'various improvements'. Nobody knows which."),
            Line("en-dep-p5", "It works in prod. We are as surprised as you."),
            Line("en-dep-p6", "Verdict: ship first, understand later."),
            Line("en-dep-p7", "Next deploy scheduled for when we recover from this one.")
        )
        Mood.SLOW -> listOf(
            Line("en-slow-p0", "Optimization complete: I stopped watching it."),
            Line("en-slow-p1", "Bottleneck identified: it's Monday."),
            Line("en-slow-p2", "Verdict: not a bug. It's a dramatic pause."),
            Line("en-slow-p3", "Fix: lowered expectations. Response time unchanged."),
            Line("en-slow-p4", "It's not slow, it's building suspense."),
            Line("en-slow-p5", "Solution: call it 'streaming' and charge more."),
            Line("en-slow-p6", "Verdict: the spinner has tenure now."),
            Line("en-slow-p7", "Next step: wait, but with more confidence.")
        )
        Mood.META -> listOf(
            Line("en-meta-p0", "Verdict: solved. By which I mean I understood the vibe. Rice time."),
            Line("en-meta-p1", "Case closed. The real fix was the rice we ate along the way."),
            Line("en-meta-p2", "Takeaway: every problem is smaller after carbs."),
            Line("en-meta-p3", "Conclusion: the drama was load-bearing."),
            Line("en-meta-p4", "Verdict: strong take, zero tests."),
            Line("en-meta-p5", "Case closed. The thread got locked. Nothing was fixed."),
            Line("en-meta-p6", "Takeaway: we are all just guessing with confidence."),
            Line("en-meta-p7", "Final ruling: go outside. The code will still be weird tomorrow.")
        )
        Mood.GENERIC -> listOf(
            Line("en-gen-p0", "Verdict: fixed-ish. That's a category now."),
            Line("en-gen-p1", "Case closed. The bug is now a legacy feature."),
            Line("en-gen-p2", "Takeaway: a nap is a valid debugging tool."),
            Line("en-gen-p3", "Result: it works. Please don't ask follow-up questions."),
            Line("en-gen-p4", "Verdict: rice first, production second."),
            Line("en-gen-p5", "Today's lesson: restarting is a skill."),
            Line("en-gen-p6", "Status: cautiously optimistic, heavily caffeinated."),
            Line("en-gen-p7", "Case closed. The fix was in the fridge all along.")
        )
    }

    // ---------------------------------------------------------------- chinese

    private fun makeZh(seed: StorySeed, date: String, art: List<String>, avoid: Set<String>): Episode {
        val title = seed.title
        val m = mood(seed)
        val r = Random((title.hashCode() * 31 + date.hashCode()) and Int.MAX_VALUE)
        val kw = keyword(title)

        val hook = choose(hooksZh(m), avoid, r)
        val beat1 = choose(beat1Zh, avoid, r)
        val beat2 = choose(beat2Zh(m), avoid, r)
        val beat3 = choose(beat3Zh, avoid, r)
        val punch = choose(punchlinesZh(m), avoid, r)

        val hookText = fill(hook.text, title, kw)
        val beats = listOf(fill(beat1.text, title, kw), fill(beat2.text, title, kw), fill(beat3.text, title, kw))
        val punchText = fill(punch.text, title, kw)
        val sourceLine = if (seed.source.isNotBlank()) "来源：${seed.source}" else "来源：Spout"
        val hashtags = listOf("#Spout", "#鲸鱼娘", "#程序员日常", "#AI", "#今日份")
        val caption = buildString {
            append(hookText); append("\n\n")
            append(title); append("\n\n")
            append(punchText); append("\n\n")
            append(sourceLine); append("\n")
            append(hashtags.joinToString(" "))
        }
        return Episode(
            date = date,
            sourceTitle = title,
            sourceUrl = seed.url,
            hook = hookText,
            beats = beats,
            punchline = punchText,
            caption = caption,
            hashtags = hashtags,
            artKeys = art,
            scriptIds = listOf(hook.id, beat1.id, beat2.id, beat3.id, punch.id),
            seedKind = seed.kind,
        )
    }

    private fun hooksZh(m: Mood): List<Line> = when (m) {
        Mood.BUG -> listOf(
            Line("zh-bug-h0", "突发：Bug 在演示前两分钟准时上班。"),
            Line("zh-bug-h1", "代码刚跑通，现实就掉线了。"),
            Line("zh-bug-h2", "警报：这个 Bug 自称不是它的锅。"),
            Line("zh-bug-h3", "日志很安静。安静得让人害怕。"),
            Line("zh-bug-h4", "昨天还好好的。昨天不算数。"),
            Line("zh-bug-h5", "错误信息比修复方案更自信。")
        )
        Mood.AI -> listOf(
            Line("zh-ai-h0", "AI 很自信。问题就在这里。"),
            Line("zh-ai-h1", "模型秒回了，答案也秒错了。"),
            Line("zh-ai-h2", "大算力上线，小常识离线。"),
            Line("zh-ai-h3", "让它举例，它把自己写成了参考文献。"),
            Line("zh-ai-h4", "新模型，熟悉的“相信我”。"),
            Line("zh-ai-h5", "参数拉满，怀疑为零。")
        )
        Mood.DEPLOY -> listOf(
            Line("zh-dep-h0", "上线日，鲸鱼娘先申请一碗风险补贴饭。"),
            Line("zh-dep-h1", "他们说：发版吧，很好玩的。"),
            Line("zh-dep-h2", "上线清单：祈祷、刷新、再祈祷。"),
            Line("zh-dep-h3", "周五四点五十九，手一抖，全上线。"),
            Line("zh-dep-h4", "流水线全绿。这才是最吓人的。"),
            Line("zh-dep-h5", "回滚方案：就说这是演示环境。")
        )
        Mood.SLOW -> listOf(
            Line("zh-slow-h0", "它不是慢，它是在深度思考。大概。"),
            Line("zh-slow-h1", "性能报告：系统正在午睡。"),
            Line("zh-slow-h2", "不是卡了，是在省电模式里悟道。"),
            Line("zh-slow-h3", "加载圈已经不是动画，是生活方式。"),
            Line("zh-slow-h4", "缓存没命中，动力也没命中。"),
            Line("zh-slow-h5", "超时不是故障，是固定节目。")
        )
        Mood.META -> listOf(
            Line("zh-meta-h0", "鲸鱼娘听完新闻，先把饭碗打开了。"),
            Line("zh-meta-h1", "今日科技瓜已到，鲸鱼娘待机围观。"),
            Line("zh-meta-h2", "又是一个“马上就好”的需求。"),
            Line("zh-meta-h3", "讨论很响，修复很轻。"),
            Line("zh-meta-h4", "人人有观点，服务器有错误。"),
            Line("zh-meta-h5", "临时脚本，通常活得最久。")
        )
        Mood.GENERIC -> listOf(
            Line("zh-gen-h0", "鲸鱼娘今日坦白：重启一下就修好了。"),
            Line("zh-gen-h1", "今日计划：写码、吃饭、午睡、循环。"),
            Line("zh-gen-h2", "Bug 走了，解释没跟上。"),
            Line("zh-gen-h3", "鲸鱼娘看完文档，然后睡了一觉。"),
            Line("zh-gen-h4", "午饭是冲刺里不可拆分的依赖。"),
            Line("zh-gen-h5", "功能能跑。别问怎么跑的。")
        )
    }

    private val beat1Zh = listOf(
        Line("zh-b1-0", "人类来报：“{title}”。"),
        Line("zh-b1-1", "前线消息：“{title}”。"),
        Line("zh-b1-2", "地表播报：“{title}”。"),
        Line("zh-b1-3", "鲸鱼娘收到：“{title}”。")
    )

    private fun beat2Zh(m: Mood): List<Line> = when (m) {
        Mood.BUG -> listOf(
            Line("zh-bug-m0", "鲸鱼娘眯眼：“经典。你喂它白米饭了吗？”"),
            Line("zh-bug-m1", "鲸鱼娘点头：“Bug 只是想被爱的惊喜功能。”"),
            Line("zh-bug-m2", "鲸鱼娘扶了扶小眼镜：“这行不是我写的。”"),
            Line("zh-bug-m3", "鲸鱼娘敲了敲屏幕：“试过关掉它再去睡吗？”")
        )
        Mood.AI -> listOf(
            Line("zh-ai-m0", "鲸鱼娘歪头：“算力很大，常识很小。懂了。”"),
            Line("zh-ai-m1", "鲸鱼娘：“我也会在饿的时候自信胡说。”"),
            Line("zh-ai-m2", "鲸鱼娘：“它学会了所有，除了‘不知道’。”"),
            Line("zh-ai-m3", "鲸鱼娘拍拍显卡：“汤不错，答案不行。”")
        )
        Mood.DEPLOY -> listOf(
            Line("zh-dep-m0", "鲸鱼娘背好零食：“上生产，带饭。”"),
            Line("zh-dep-m1", "鲸鱼娘敬礼：“能发就发，命交白米饭。”"),
            Line("zh-dep-m2", "鲸鱼娘看了一眼回滚按钮：它应该有吧？"),
            Line("zh-dep-m3", "鲸鱼娘把版本命名为“应该没事”，然后发了。")
        )
        Mood.SLOW -> listOf(
            Line("zh-slow-m0", "鲸鱼娘小声说：“让它煮一会，像饭一样。”"),
            Line("zh-slow-m1", "鲸鱼娘摸了摸：“还活着，只是在省电。”"),
            Line("zh-slow-m2", "鲸鱼娘：“不是卡住，是在入味。”"),
            Line("zh-slow-m3", "鲸鱼娘用日历给它计时。")
        )
        Mood.META -> listOf(
            Line("zh-meta-m0", "鲸鱼娘点头：“小事一桩，先来一碗白米饭。”"),
            Line("zh-meta-m1", "鲸鱼娘打开案卷，又打开了更大的饭碗。"),
            Line("zh-meta-m2", "鲸鱼娘：“我有笔记。大部分是购物清单。”"),
            Line("zh-meta-m3", "鲸鱼娘把帖子归档为“别人的问题”。")
        )
        Mood.GENERIC -> listOf(
            Line("zh-gen-m0", "鲸鱼娘：“我有计划。第一步是吃饭。”"),
            Line("zh-gen-m1", "鲸鱼娘盯着冰箱寻找灵感。"),
            Line("zh-gen-m2", "鲸鱼娘翻了下笔记，笔记写着：睡觉。"),
            Line("zh-gen-m3", "鲸鱼娘在椅子上转了一圈，算作进度。")
        )
    }

    private val beat3Zh = listOf(
        Line("zh-b3-0", "她认真思考三秒，然后进入待机省电模式。"),
        Line("zh-b3-1", "她敲下一行命令：lunch。技术上没毛病。"),
        Line("zh-b3-2", "深度推理启动中……已切换到低功耗嗑饭模式。"),
        Line("zh-b3-3", "她把问题标记为“{kw}”，归入“吃完饭再说”。"),
        Line("zh-b3-4", "她画了一张图：一个饭碗，加几个箭头。"),
        Line("zh-b3-5", "深呼吸，吃点东西，问题看起来小了一圈。")
    )

    private fun punchlinesZh(m: Mood): List<Line> = when (m) {
        Mood.BUG -> listOf(
            Line("zh-bug-p0", "修复方案：把 Bug 重新定义为惊喜特性。"),
            Line("zh-bug-p1", "结论：先关电脑，再开电饭煲。"),
            Line("zh-bug-p2", "状态：我心里已经修好了。"),
            Line("zh-bug-p3", "根本原因：代码。信心：依然很高。"),
            Line("zh-bug-p4", "结论：不是 Bug，是剧情反转。")
        )
        Mood.AI -> listOf(
            Line("zh-ai-p0", "结果：100% 自信，0% 正确。很能算。"),
            Line("zh-ai-p1", "结论：模型缺的不是参数，是碳水。"),
            Line("zh-ai-p2", "最终回答：精彩、详细、答非所问。"),
            Line("zh-ai-p3", "它通过了气氛检查，挂在了单元测试。"),
            Line("zh-ai-p4", "总结：词很高级，意思很神秘。")
        )
        Mood.DEPLOY -> listOf(
            Line("zh-dep-p0", "上线状态：成功*（*精神上）。"),
            Line("zh-dep-p1", "发上去了。谁都别动，尤其是服务器。"),
            Line("zh-dep-p2", "回滚方案：就说这是演示环境。"),
            Line("zh-dep-p3", "生产环境能跑。我们和你一样惊讶。"),
            Line("zh-dep-p4", "结论：先上线，再理解。")
        )
        Mood.SLOW -> listOf(
            Line("zh-slow-p0", "优化完成：我不看了就不慢了。"),
            Line("zh-slow-p1", "瓶颈定位：今天是星期一。"),
            Line("zh-slow-p2", "结论：不是 Bug，是戏剧性停顿。"),
            Line("zh-slow-p3", "方案：把期待调低，延迟立刻正常。"),
            Line("zh-slow-p4", "结论：加载圈已经转正了。")
        )
        Mood.META -> listOf(
            Line("zh-meta-p0", "结论：不是我不修，是白米饭还没到位。"),
            Line("zh-meta-p1", "案子结了，真正修好我的是碳水。"),
            Line("zh-meta-p2", "总结：吃饱后，问题会小一点。"),
            Line("zh-meta-p3", "结论：瓜很大，修复很小。"),
            Line("zh-meta-p4", "最终判决：出门走走，代码明天还是很怪。")
        )
        Mood.GENERIC -> listOf(
            Line("zh-gen-p0", "结论：修了个大概。这也算一种状态。"),
            Line("zh-gen-p1", "案子结了。Bug 转正为祖传特性。"),
            Line("zh-gen-p2", "总结：午睡是有效的调试工具。"),
            Line("zh-gen-p3", "结果：能跑。别问后续。"),
            Line("zh-gen-p4", "今日教训：重启也是一门手艺。")
        )
    }
}
