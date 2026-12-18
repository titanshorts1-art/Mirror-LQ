package com.mirrordiscipline.tracker

import com.mirrordiscipline.tracker.engine.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

private const val S = 1_000L
private const val M = 60_000L
private const val T0 = 1_000_000_000L

/** An app that notifies when opened. */
private fun food(
    pkg: String = "swiggy", active: Boolean = true, repeat: Boolean = false, interval: Long = 5 * M,
    max: Int = 3, cooldown: Long = 5 * M, reset: Long = 2 * M,
) = AppRule(pkg, active, 0, repeat, interval, max, cooldown, reset)

/** An app that notifies after a set amount of use. */
private fun timed(
    pkg: String = "insta", threshold: Long = 10 * M, active: Boolean = true,
    repeat: Boolean = false, interval: Long = 5 * M, max: Int = 3, cooldown: Long = 5 * M, reset: Long = 1 * M,
) = AppRule(pkg, active, threshold, repeat, interval, max, cooldown, reset)

private fun rules(vararg r: AppRule) = r.associateBy { it.pkg }
private fun resume(t: Long, p: String, a: String = "Main") = AppEvent(t, EventType.RESUMED, p, a)
private fun pause(t: Long, p: String, a: String = "Main") = AppEvent(t, EventType.PAUSED, p, a)

/** Drives the monitor every 2 seconds, as the service does, and records when it notifies. */
private class Sim(var rules: Map<String, AppRule>, var core: MonitorCore = MonitorCore(emptyList(), 0)) {
    var now = T0
    var quiet = false
    var deliver = true
    val log = mutableListOf<Pair<Long, String>>()
    private val queue = mutableListOf<AppEvent>()

    fun open(p: String, a: String = "Main") { queue += resume(now, p, a) }
    fun close(p: String, a: String = "Main") { queue += pause(now, p, a) }

    fun run(ms: Long, screenOn: Boolean = true) {
        val end = now + ms
        while (now < end) {
            now += 2 * S
            val r = core.step(queue.toList(), now, screenOn, rules, quiet)
            queue.clear()
            if (r != null && deliver) {
                core.engine.markSent(r.pkg, now)
                log += (now - T0) to r.pkg
            }
        }
    }
}

class EngineTest {
    @Test fun foodNotifiesOnceWhileAppStaysOpen() {
        val s = Sim(rules(food()))
        s.open("swiggy"); s.run(30 * M)
        assertEquals(1, s.log.size)
        assertTrue(s.log[0].first <= 2 * S)
    }

    @Test fun switchingScreensInsideAnAppIsNotANewOpening() {
        val s = Sim(rules(food(cooldown = 0)))
        s.open("swiggy", "Home"); s.run(10 * M)
        s.close("swiggy", "Home"); s.open("swiggy", "Cart"); s.run(10 * M)
        assertEquals(1, s.log.size)
    }

    @Test fun shortTripToPaymentAppIsNotANewOpening() {
        val s = Sim(rules(food(cooldown = 0)))
        s.open("swiggy"); s.run(M)
        s.close("swiggy"); s.open("upi"); s.run(90 * S)
        s.close("upi"); s.open("swiggy"); s.run(M)
        assertEquals(1, s.log.size)
    }

    @Test fun returningAfterTheResetGapIsANewOpening() {
        val s = Sim(rules(food(cooldown = 0)))
        s.open("swiggy"); s.run(M)
        s.close("swiggy"); s.run(3 * M)
        s.open("swiggy"); s.run(M)
        assertEquals(2, s.log.size)
    }

    @Test fun cooldownBlocksAQuickReopenAndDoesNotFireLate() {
        val s = Sim(rules(food(cooldown = 30 * M)))
        s.open("swiggy"); s.run(M)
        s.close("swiggy"); s.run(3 * M)
        s.open("swiggy"); s.run(40 * M)
        assertEquals(1, s.log.size)
    }

    @Test fun staleOpeningIsNotAnnounced() {
        val core = MonitorCore(emptyList(), 0)
        val r = core.step(listOf(resume(T0, "swiggy")), T0 + 10 * M, true, rules(food()), false)
        assertNull(r)
    }

    @Test fun durationFiresAtThresholdOnly() {
        val s = Sim(rules(timed()))
        s.open("insta"); s.run(10 * M - 2 * S)
        assertTrue(s.log.isEmpty())
        s.run(20 * M)
        assertEquals(listOf(10 * M to "insta"), s.log)
    }

    @Test fun briefAbsenceKeepsUsageButDoesNotCountIt() {
        val s = Sim(rules(timed()))
        s.open("insta"); s.run(6 * M)
        s.close("insta"); s.run(30 * S)
        s.open("insta"); s.run(6 * M)
        assertEquals(1, s.log.size)
        assertEquals(10 * M + 30 * S, s.log[0].first)
    }

    @Test fun longAbsenceResetsUsage() {
        val s = Sim(rules(timed()))
        s.open("insta"); s.run(6 * M)
        s.close("insta"); s.run(2 * M)
        s.open("insta"); s.run(6 * M)
        assertTrue(s.log.isEmpty())
    }

    @Test fun repeatsFollowIntervalAndStopAtLimit() {
        val s = Sim(rules(timed(repeat = true, interval = 5 * M, max = 3, cooldown = 0)))
        s.open("insta"); s.run(60 * M)
        assertEquals(listOf(10 * M, 15 * M, 20 * M), s.log.map { it.first })
    }

    @Test fun cooldownWinsOverAShorterRepeatInterval() {
        val s = Sim(rules(timed(repeat = true, interval = 2 * M, max = 3, cooldown = 7 * M)))
        s.open("insta"); s.run(60 * M)
        assertEquals(listOf(10 * M, 17 * M, 24 * M), s.log.map { it.first })
    }

    @Test fun repeatsStopAfterLeavingTheApp() {
        val s = Sim(rules(timed(repeat = true, cooldown = 0)))
        s.open("insta"); s.run(11 * M)
        s.close("insta"); s.run(60 * M)
        assertEquals(1, s.log.size)
    }

    @Test fun foodCanRepeatWhenEnabled() {
        val s = Sim(rules(food(repeat = true, interval = 3 * M, max = 3, cooldown = 0)))
        s.open("swiggy"); s.run(30 * M)
        assertEquals(3, s.log.size)
    }

    @Test fun screenOffPausesUsage() {
        val s = Sim(rules(timed()))
        s.open("insta"); s.run(9 * M)
        s.run(60 * M, screenOn = false)
        assertTrue(s.log.isEmpty())
        s.open("insta"); s.run(9 * M)
        assertTrue(s.log.isEmpty())
    }

    @Test fun screenOffEventClearsTheForegroundApp() {
        val t = ForegroundTracker()
        t.apply(resume(1, "insta")); t.apply(AppEvent(2, EventType.SCREEN_OFF))
        assertNull(t.current)
    }

    @Test fun eachAppHasItsOwnTimingAndUsage() {
        val s = Sim(rules(timed("insta"), timed("youtube", threshold = 5 * M), timed("chrome", threshold = 15 * M)))
        s.open("insta"); s.run(10 * M); s.close("insta")
        s.open("youtube"); s.run(5 * M); s.close("youtube")
        s.open("chrome"); s.run(14 * M)
        assertEquals(listOf("insta", "youtube"), s.log.map { it.second })
        s.run(M)
        assertEquals("chrome", s.log.last().second)
    }

    @Test fun disabledRuleSendsNothing() {
        val s = Sim(rules(timed(active = false), food(active = false)))
        s.open("insta"); s.run(30 * M); s.close("insta")
        s.open("swiggy"); s.run(M)
        assertTrue(s.log.isEmpty())
    }

    @Test fun unselectedAppSendsNothing() {
        val s = Sim(rules(food()))
        s.open("maps"); s.run(60 * M)
        assertTrue(s.log.isEmpty())
    }

    @Test fun quietHoursSuppressAndSkippedOpeningIsNotReplayed() {
        val s = Sim(rules(food()))
        s.quiet = true; s.open("swiggy"); s.run(30 * S)
        s.quiet = false; s.run(10 * M)
        assertTrue(s.log.isEmpty())
    }

    @Test fun durationStillInUseWhenQuietEndsNotifiesOnce() {
        val s = Sim(rules(timed()))
        s.quiet = true; s.open("insta"); s.run(20 * M)
        assertTrue(s.log.isEmpty())
        s.quiet = false; s.run(20 * M)
        assertEquals(1, s.log.size)
    }

    @Test fun failedDeliveryIsNotCounted() {
        val s = Sim(rules(timed()))
        s.deliver = false; s.open("insta"); s.run(12 * M)
        assertEquals(0, s.core.engine.visit("insta")!!.sent)
        assertNull(s.core.engine.visit("insta")!!.lastNotifiedAt)
        s.deliver = true; s.run(M)
        assertEquals(1, s.log.size)
    }

    @Test fun serviceRestartDoesNotNotifyTwice() {
        val first = Sim(rules(food(cooldown = 0)))
        first.open("swiggy"); first.run(5 * M)
        val second = MonitorCore(first.core.engine.snapshot(), first.now)
        val replay = listOf(resume(T0, "swiggy"))
        assertNull(second.step(replay, first.now + 30 * S, true, first.rules, false))
        assertEquals(1, second.engine.visit("swiggy")!!.sent)
    }

    @Test fun serviceRestartKeepsAccumulatedUsage() {
        val first = Sim(rules(timed()))
        first.open("insta"); first.run(7 * M)
        val second = MonitorCore(first.core.engine.snapshot(), first.now)
        val r = second.step(listOf(resume(T0, "insta")), T0 + 10 * M, true, first.rules, false)
        assertEquals("insta", r?.pkg)
    }

    @Test fun restartSeesThatTheUserLeftWhileItWasStopped() {
        val first = Sim(rules(timed()))
        first.open("insta"); first.run(7 * M)
        val second = MonitorCore(first.core.engine.snapshot(), first.now)
        val events = listOf(resume(T0, "insta"), pause(T0 + 8 * M, "insta"), resume(T0 + 20 * M, "insta"))
        assertNull(second.step(events, T0 + 22 * M, true, first.rules, false))
        assertEquals(2 * M, second.engine.visit("insta")!!.used(T0 + 22 * M))
    }

    @Test fun overlappingEventQueriesAreIgnored() {
        val core = MonitorCore(emptyList(), 0)
        val r = rules(timed())
        val a = resume(T0, "insta"); val b = pause(T0 + S, "insta")
        core.step(listOf(a, b), T0 + 2 * S, true, r, false)
        core.step(listOf(a, b), T0 + 4 * S, true, r, false)
        assertNull(core.foreground)
        assertEquals(S, core.engine.visit("insta")!!.used(T0 + 4 * S))
    }

    @Test fun clockMovedBackDoesNotLockCooldown() {
        val e = ReminderEngine(listOf(Visit("swiggy", T0, activeSince = T0, lastNotifiedAt = T0 + 999 * M)))
        assertNotNull(e.evaluate(T0 + S, rules(food()), false))
    }

    // ---- Live configuration changes: the engine always uses the latest rules ----

    @Test fun raisingTheTimeMidVisitAppliesTheNewTiming() {
        val s = Sim(rules(timed(threshold = 10 * M)))
        s.open("insta"); s.run(8 * M)
        s.rules = rules(timed(threshold = 20 * M))
        s.run(11 * M)
        assertTrue("must not fire at the old 10 min mark", s.log.isEmpty())
        s.run(2 * M)
        assertEquals(listOf(20 * M to "insta"), s.log)
    }

    @Test fun loweringTheTimeMidVisitFiresAtOnce() {
        val s = Sim(rules(timed(threshold = 30 * M)))
        s.open("insta"); s.run(12 * M)
        s.rules = rules(timed(threshold = 10 * M))
        s.run(4 * S)
        assertEquals(1, s.log.size)
    }

    @Test fun removingAnAppStopsItAndForgetsItsVisit() {
        val s = Sim(rules(timed(), timed("youtube")))
        s.open("insta"); s.run(8 * M)
        s.rules = rules(timed("youtube"))
        s.run(30 * M)
        assertTrue(s.log.isEmpty())
        assertNull(s.core.engine.visit("insta"))
    }

    @Test fun disablingAnAppMidVisitStopsReminders() {
        val s = Sim(rules(timed()))
        s.open("insta"); s.run(8 * M)
        s.rules = rules(timed(active = false))
        s.run(30 * M)
        assertTrue(s.log.isEmpty())
    }

    @Test fun addingAnAppWhileItIsOpenStartsCountingFromThen() {
        val s = Sim(rules(timed("youtube")))
        s.open("reddit"); s.run(20 * M)
        s.rules = rules(timed("youtube"), timed("reddit", threshold = 5 * M))
        s.run(4 * M)
        assertTrue(s.log.isEmpty())
        s.run(2 * M)
        assertEquals(listOf("reddit"), s.log.map { it.second })
    }

    @Test fun turningRepeatsOnMidVisitStartsRepeating() {
        val s = Sim(rules(timed(cooldown = 0)))
        s.open("insta"); s.run(11 * M)
        s.rules = rules(timed(cooldown = 0, repeat = true, interval = 3 * M, max = 3))
        s.run(30 * M)
        assertEquals(3, s.log.size)
    }

    // ---- Message choice ----

    @Test fun pickerNeverRepeatsImmediatelyWhenThereIsAChoice() {
        val random = Random(7); var last: Long? = null
        val seen = mutableSetOf<Long>()
        repeat(500) {
            val next = MessagePicker.pick(listOf(1L, 2L, 3L), last, random) { it }!!
            assertNotEquals(last, next); last = next; seen += next
        }
        assertEquals(setOf(1L, 2L, 3L), seen)
    }

    @Test fun pickerHandlesOneAndZeroMessages() {
        assertEquals(1L, MessagePicker.pick(listOf(1L), 1L) { it })
        assertNull(MessagePicker.pick(emptyList<Long>(), null) { it })
    }

    @Test fun sequentialGoesInOrderAndWraps() {
        var last: Long? = null
        val got = (1..7).map { MessagePicker.next(listOf(30L, 10L, 20L), last, PickMode.SEQUENTIAL) { it }!!.also { last = it } }
        assertEquals(listOf(10L, 20L, 30L, 10L, 20L, 30L, 10L), got)
    }

    @Test fun sequentialKeepsItsPlaceWhenTheLastMessageIsDeleted() {
        assertEquals(30L, MessagePicker.next(listOf(10L, 30L), 20L, PickMode.SEQUENTIAL) { it })
        assertEquals(10L, MessagePicker.next(listOf(10L, 20L), 99L, PickMode.SEQUENTIAL) { it })
    }

    @Test fun sequentialWithOneOrNoMessages() {
        assertEquals(5L, MessagePicker.next(listOf(5L), 5L, PickMode.SEQUENTIAL) { it })
        assertNull(MessagePicker.next(emptyList<Long>(), null, PickMode.SEQUENTIAL) { it })
    }

    @Test fun randomModeThroughNextAvoidsImmediateRepeat() {
        val random = Random(3); var last: Long? = null
        repeat(200) {
            val n = MessagePicker.next(listOf(1L, 2L), last, PickMode.RANDOM, random) { it }!!
            assertNotEquals(last, n); last = n
        }
    }

    // ---- Quiet hours and text ----

    @Test fun quietHoursHandleMidnight() {
        assertTrue(QuietHours.isQuiet(true, 23 * 60, 7 * 60, 23 * 60))
        assertTrue(QuietHours.isQuiet(true, 23 * 60, 7 * 60, 30))
        assertFalse(QuietHours.isQuiet(true, 23 * 60, 7 * 60, 7 * 60))
        assertTrue(QuietHours.isQuiet(true, 60, 120, 90))
        assertFalse(QuietHours.isQuiet(true, 60, 120, 130))
        assertFalse(QuietHours.isQuiet(true, 60, 60, 60))
        assertFalse(QuietHours.isQuiet(false, 0, 1439, 5))
    }

    @Test fun durationText() {
        assertEquals("45 min", LogText.duration(45))
        assertEquals("2 h", LogText.duration(120))
        assertEquals("1 h 30 min", LogText.duration(90))
        assertEquals("09:05", LogText.time(9 * 60 + 5))
    }
}
