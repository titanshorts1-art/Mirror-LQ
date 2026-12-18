package com.mirrordiscipline.tracker

import com.mirrordiscipline.tracker.engine.*
import org.junit.Assert.*
import org.junit.Test

class ConfigTest {
    private fun sample() = BackupData(
        PrefsConfig(masterEnabled = false, quietEnabled = true, quietStartMinute = 22 * 60 + 30, quietEndMinute = 6 * 60),
        listOf(CollectionConfig(1, "Food & \"Ordering\"", PickMode.RANDOM, 0), CollectionConfig(7, "Focus", PickMode.SEQUENTIAL, 1)),
        listOf(
            AppConfig("in.swiggy.android", "Swiggy", 1, true, 0, false, 5, 3, 2, 120),
            AppConfig("com.reddit.frontpage", "Reddit", 7, false, 20, true, 4, 5, 8, 90),
        ),
        listOf(
            MessageConfig(3, 1, "Line one\nLine two with \"quotes\", a \\ backslash and a tab\t.", true, 1000),
            MessageConfig(9, 7, "Hindi: ये क्या कर रहे हो? Emoji: 😀 — dash", false, 2000),
        ),
    )

    @Test fun backupRoundTripKeepsEverything() {
        val original = sample()
        val back = BackupCodec.decode(BackupCodec.encode(original)).getOrThrow()
        assertEquals(original, back)
    }

    @Test fun backupSurvivesWhitespaceAndPrettyPrinting() {
        val text = BackupCodec.encode(sample()).replace("\":", "\" :  ").replace("{\"", "{\n  \"").replace("],\"", "],\n \"")
        assertEquals(sample(), BackupCodec.decode("  \n$text\n ").getOrThrow())
    }

    @Test fun emptyConfigurationIsAValidBackup() {
        val empty = BackupData(PrefsConfig(), emptyList(), emptyList(), emptyList())
        assertEquals(empty, BackupCodec.decode(BackupCodec.encode(empty)).getOrThrow())
    }

    private fun assertRejected(text: String) = assertTrue("should reject: $text", BackupCodec.decode(text).isFailure)

    @Test fun garbageIsRejected() {
        assertRejected(""); assertRejected("hello"); assertRejected("[]"); assertRejected("{}")
        assertRejected("{\"format\":\"other\",\"version\":1}")
        assertRejected(BackupCodec.encode(sample()).dropLast(5))
        assertRejected(BackupCodec.encode(sample()) + " extra")
        assertRejected("[".repeat(500))
    }

    @Test fun newerVersionIsRejected() {
        assertRejected(BackupCodec.encode(sample()).replace("\"version\":1", "\"version\":2"))
    }

    @Test fun brokenReferencesAreRejected() {
        val ok = BackupCodec.encode(sample())
        assertRejected(ok.replace("\"collectionId\":7,\"enabled\":false", "\"collectionId\":99,\"enabled\":false"))
        assertRejected(ok.replace("\"id\":9,\"collectionId\":7", "\"id\":9,\"collectionId\":55"))
        assertRejected(ok.replace("com.reddit.frontpage", "in.swiggy.android"))
        assertRejected(ok.replace("\"id\":9,", "\"id\":3,"))
        assertRejected(ok.replace("\"mode\":\"SEQUENTIAL\"", "\"mode\":\"SHUFFLE\""))
    }

    @Test fun outOfRangeNumbersAreClampedNotTrusted() {
        val text = BackupCodec.encode(sample()).replace("\"thresholdMinutes\":20", "\"thresholdMinutes\":999999")
            .replace("\"cooldownMinutes\":8", "\"cooldownMinutes\":-5").replace("\"quietEndMinute\":360", "\"quietEndMinute\":5000")
        val back = BackupCodec.decode(text).getOrThrow()
        assertEquals(Limits.THRESHOLD_MINUTES.last, back.apps[1].thresholdMinutes)
        assertEquals(0, back.apps[1].cooldownMinutes)
        assertEquals(1439, back.prefs.quietEndMinute)
    }

    @Test fun jsonParserBasics() {
        assertEquals(mapOf("a" to listOf(1L, 2.5, true, null, "x")), MiniJson.parse("""{"a":[1,2.5,true,null,"x"]}"""))
        assertEquals("é😀", MiniJson.parse("\"\\u00e9\\ud83d\\ude00\""))
        assertEquals("a\u0001b", MiniJson.parse(MiniJson.encode("a\u0001b")))
    }

    @Test fun rulesFollowThePerAppSettings() {
        val apps = sample().apps
        val rules = buildRules(PrefsConfig(masterEnabled = true), apps)
        assertTrue(rules.getValue("in.swiggy.android").onOpen)
        assertTrue(rules.getValue("in.swiggy.android").active)
        val reddit = rules.getValue("com.reddit.frontpage")
        assertFalse(reddit.active)
        assertEquals(20 * 60_000L, reddit.thresholdMs)
        assertEquals(4 * 60_000L, reddit.repeatIntervalMs)
        assertEquals(8 * 60_000L, reddit.cooldownMs)
        assertEquals(90_000L, reddit.resetAfterMs)
        assertEquals(5, reddit.maxPerVisit)
    }

    @Test fun masterSwitchTurnsEveryAppOff() {
        val rules = buildRules(PrefsConfig(masterEnabled = false), listOf(AppConfig("a", "A", 1, enabled = true)))
        assertFalse(rules.getValue("a").active)
    }

    @Test fun rulesNeverExceedTheLimits() {
        val r = buildRules(PrefsConfig(), listOf(AppConfig("a", "A", 1, thresholdMinutes = 99999, cooldownMinutes = -3,
            repeatIntervalMinutes = 0, maxPerVisit = 1, resetAfterSeconds = 1))).getValue("a")
        assertEquals(240 * 60_000L, r.thresholdMs); assertEquals(0L, r.cooldownMs)
        assertEquals(60_000L, r.repeatIntervalMs); assertEquals(2, r.maxPerVisit); assertEquals(10_000L, r.resetAfterMs)
    }

    @Test fun defaultsMatchTheRequestedLibraryAndApps() {
        val seeds = Defaults.seeds
        assertEquals(listOf("Food & Ordering", "Distractions", "Search & AI"), seeds.map { it.name })
        assertEquals(listOf(2, 5, 3), seeds.map { it.messages.size })
        assertEquals(10, seeds.sumOf { it.messages.size })
        assertEquals(listOf(0, 10, 15), seeds.map { it.thresholdMinutes })
        assertEquals(13, seeds.sumOf { it.apps.size })
        val packages = seeds.flatMap { it.apps }.map { it.first }
        assertEquals(packages.size, packages.toSet().size)
        assertTrue(seeds.flatMap { it.messages }.all { it.isNotBlank() && it.length <= Limits.MAX_MESSAGE_LENGTH })
    }

    @Test fun appSummaryDescribesTheTiming() {
        assertEquals("On opening · once per visit · cooldown 2 min", AppConfig("a", "A", 1, thresholdMinutes = 0, cooldownMinutes = 2).timingSummary())
        assertEquals("After 20 min · repeats every 4 min, max 5 · cooldown 8 min",
            AppConfig("a", "A", 1, thresholdMinutes = 20, repeatEnabled = true, repeatIntervalMinutes = 4, maxPerVisit = 5, cooldownMinutes = 8).timingSummary())
    }
}
