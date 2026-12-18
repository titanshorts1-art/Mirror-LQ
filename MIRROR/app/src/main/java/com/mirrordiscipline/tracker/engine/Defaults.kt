package com.mirrordiscipline.tracker.engine

/**
 * First-launch contents only. After seeding, everything lives in the database and is fully editable;
 * deleted defaults never come back. The engine never reads from this file.
 */
object Defaults {
    data class Seed(
        val name: String,
        val thresholdMinutes: Int,
        val cooldownMinutes: Int,
        val resetAfterSeconds: Int,
        val apps: List<Pair<String, String>>,
        val messages: List<String>,
    )

    val seeds = listOf(
        Seed(
            "Food & Ordering", thresholdMinutes = 0, cooldownMinutes = 2, resetAfterSeconds = 120,
            apps = listOf(
                "com.grofers.customerapp" to "Blinkit", "in.swiggy.android" to "Swiggy",
                "com.application.zomato" to "Zomato", "com.Dominos" to "Domino's",
            ),
            messages = listOf(
                "Before you order: is this a deliberate choice, or did the app make the decision for you? Pause and choose.",
                "Your money, your time and your health deserve thoughtful decisions. Don't let convenience decide everything for you.",
            ),
        ),
        Seed(
            "Distractions", thresholdMinutes = 10, cooldownMinutes = 5, resetAfterSeconds = 60,
            apps = listOf(
                "com.instagram.android" to "Instagram", "com.google.android.youtube" to "YouTube",
                "com.android.vending" to "Play Store",
            ),
            messages = listOf(
                "You opened this without a plan. What exactly are you here to do? If you don't know, close it and make that decision first.",
                "You keep saying your time matters. Does this decision reflect that, or are you just running on autopilot?",
                "Another scroll won't make the decision you've been avoiding. Go do the thing you already know needs doing.",
                "Stop handing your attention away without even negotiating. You decide what gets your time.",
                "You don't need another video telling you what to do. You need to decide what you're doing next.",
            ),
        ),
        Seed(
            "Search & AI", thresholdMinutes = 15, cooldownMinutes = 5, resetAfterSeconds = 60,
            apps = listOf(
                "com.google.android.googlequicksearchbox" to "Google", "com.android.chrome" to "Chrome",
                "com.openai.chatgpt" to "ChatGPT", "com.google.android.apps.bard" to "Gemini",
                "com.anthropic.claude" to "Claude", "com.google.ar.lens" to "Google Lens",
            ),
            messages = listOf(
                "Are you researching to move forward, or researching to avoid moving forward? Be honest about the difference.",
                "Stop collecting answers. Take the next step with what you already know.",
                "Another search is not automatically progress. What is the actual outcome you're trying to reach?",
            ),
        ),
    )
}
