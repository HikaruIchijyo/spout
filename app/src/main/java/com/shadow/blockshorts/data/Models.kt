package com.shadow.blockshorts.data

import java.util.UUID

data class Episode(
    val id: String = UUID.randomUUID().toString(),
    val date: String, // yyyy-MM-dd
    val sourceTitle: String,
    val sourceUrl: String = "",
    val hook: String,
    val beats: List<String>,
    val punchline: String,
    val caption: String,
    val hashtags: List<String>,
    val artKeys: List<String> = emptyList(), // scene keys for blocky frames
    val createdAt: Long = System.currentTimeMillis(),
    val favorite: Boolean = false,
    val posted: Boolean = false,
    val scriptIds: List<String> = emptyList(),
    val seedKind: String = "auto", // "auto" = daily prompt, "idea" = user idea, "feed" legacy
) {
    val isFallback: Boolean get() = seedKind == "joke"
    val isIdea: Boolean get() = seedKind == "idea"
}

data class StorySeed(
    val title: String,
    val url: String = "",
    val source: String = "BlockShorts",
    val score: Int = 0,
    val kind: String = "auto",
) {
    val isFallback: Boolean get() = kind == "joke"
}

data class AppSettings(
    val deliveryHour: Int = 9,
    val deliveryMinute: Int = 0,
    val language: String = "en", // en / zh
    val scriptOnly: Boolean = false,
    val sourceHn: Boolean = true,
    val sourceReddit: Boolean = true,
    val sourceAiRss: Boolean = true,
    val accentName: String = "Pandan"
)
