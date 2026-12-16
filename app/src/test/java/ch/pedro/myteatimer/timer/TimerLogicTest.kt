package ch.pedro.myteatimer.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests der reinen Timer-Regeln (laufen auf dem PC, ohne Handy). */
class TimerLogicTest {

    private val now = 1_000_000L
    private val defaultDuration: (TimerDefinition) -> Long = { it.durationMillis }
    private val blackTeaDefault = BLACK_TEA_TIMER.durationMillis

    // --- Anfangs-Timer ---

    @Test
    fun initialTimers_startsBlackTeaAndCoolDown() {
        val timers = TimerLogic.initialTimers(now, withHerbalTea = false, defaultDuration)

        assertEquals(listOf(TIMER_BLACK_TEA, TIMER_COOL_DOWN), timers.map { it.id })
        assertTrue(timers.all { it.status == TimerStatus.RUNNING })
        assertEquals(now + 2 * 60_000L, timers[0].endElapsed)
        assertEquals(now + 21 * 60_000L, timers[1].endElapsed)
    }

    @Test
    fun initialTimers_withHerbalTea_replacesBlackTea() {
        val timers = TimerLogic.initialTimers(now, withHerbalTea = true, defaultDuration)

        assertEquals(listOf(TIMER_HERBAL_TEA, TIMER_COOL_DOWN), timers.map { it.id })
        assertEquals(now + 8 * 60_000L, timers[0].endElapsed)
    }

    @Test
    fun initialTimers_usesOverriddenDurations() {
        val overrides = mapOf(TIMER_BLACK_TEA to 3 * 60_000L + 30_000L)
        val durationFor: (TimerDefinition) -> Long = { overrides[it.id] ?: it.durationMillis }

        val timers = TimerLogic.initialTimers(now, withHerbalTea = false, durationFor)

        assertEquals(210_000L, timers[0].durationMillis)
        assertEquals(now + 210_000L, timers[0].endElapsed)
        // Nicht übersteuert: Standarddauer.
        assertEquals(COOL_DOWN_TIMER.durationMillis, timers[1].durationMillis)
    }

    // --- Status ---

    @Test
    fun withStatus_changesOnlyTheGivenTimer() {
        val timers = TimerLogic.initialTimers(now, withHerbalTea = false, defaultDuration)

        val result = TimerLogic.withStatus(timers, TIMER_COOL_DOWN, TimerStatus.CANCELLED)

        assertEquals(TimerStatus.RUNNING, TimerLogic.find(result, TIMER_BLACK_TEA)?.status)
        assertEquals(TimerStatus.CANCELLED, TimerLogic.find(result, TIMER_COOL_DOWN)?.status)
    }

    @Test
    fun hasActive_trueWhileRunningOrRinging() {
        val running = TimerLogic.initialTimers(now, withHerbalTea = false, defaultDuration)
        val ringing = TimerLogic.withStatus(
            TimerLogic.withStatus(running, TIMER_BLACK_TEA, TimerStatus.RINGING),
            TIMER_COOL_DOWN, TimerStatus.CANCELLED
        )
        val done = TimerLogic.withStatus(ringing, TIMER_BLACK_TEA, TimerStatus.FINISHED)

        assertTrue(TimerLogic.hasActive(running))
        assertTrue(TimerLogic.hasActive(ringing))
        assertFalse(TimerLogic.hasActive(done))
        assertFalse(TimerLogic.hasActive(emptyList()))
    }

    @Test
    fun restoredStatus_ringingBecomesFinished() {
        assertEquals(TimerStatus.FINISHED, TimerLogic.restoredStatus(TimerStatus.RINGING))
        assertEquals(TimerStatus.RUNNING, TimerLogic.restoredStatus(TimerStatus.RUNNING))
        assertEquals(TimerStatus.CANCELLED, TimerLogic.restoredStatus(TimerStatus.CANCELLED))
    }

    // --- Grüntee ---

    @Test
    fun withGreenTea_addsGreenTea() {
        val timers = TimerLogic.initialTimers(now, withHerbalTea = false, defaultDuration)

        val result = TimerLogic.withGreenTea(timers, now + 5_000L, 90_000L)

        val greenTea = TimerLogic.find(result, TIMER_GREEN_TEA)
        assertEquals(TimerStatus.RUNNING, greenTea?.status)
        assertEquals(now + 5_000L + 90_000L, greenTea?.endElapsed)
        assertEquals(3, result.size)
    }

    @Test
    fun withGreenTea_replacesOldGreenTea() {
        val first = TimerLogic.withGreenTea(emptyList(), now, 60_000L)
        val finished = TimerLogic.withStatus(first, TIMER_GREEN_TEA, TimerStatus.FINISHED)

        val result = TimerLogic.withGreenTea(finished, now + 100_000L, 60_000L)

        assertEquals(1, result.count { it.id == TIMER_GREEN_TEA })
        assertEquals(TimerStatus.RUNNING, result.single().status)
        assertEquals(now + 160_000L, result.single().endElapsed)
    }

    // --- Kräutertee wird wieder Schwarztee ---

    @Test
    fun normalized_runningHerbalTeaStays() {
        val timers = TimerLogic.initialTimers(now, withHerbalTea = true, defaultDuration)

        val result = TimerLogic.normalized(timers, blackTeaDefault)

        assertEquals(TIMER_HERBAL_TEA, result.first().id)
        assertEquals("Kräutertee", result.first().label)
    }

    @Test
    fun normalized_ringingHerbalTeaStays() {
        val timers = TimerLogic.withStatus(
            TimerLogic.initialTimers(now, withHerbalTea = true, defaultDuration),
            TIMER_HERBAL_TEA, TimerStatus.RINGING
        )

        val result = TimerLogic.normalized(timers, blackTeaDefault)

        assertEquals(TIMER_HERBAL_TEA, result.first().id)
    }

    @Test
    fun normalized_cancelledHerbalTeaBecomesBlackTea() {
        val timers = TimerLogic.withStatus(
            TimerLogic.initialTimers(now, withHerbalTea = true, defaultDuration),
            TIMER_HERBAL_TEA, TimerStatus.CANCELLED
        )

        val result = TimerLogic.normalized(timers, blackTeaDuration = 150_000L)

        val first = result.first()
        assertEquals(TIMER_BLACK_TEA, first.id)
        assertEquals("Schwarztee", first.label)
        assertEquals(TimerStatus.CANCELLED, first.status)
        assertEquals(150_000L, first.durationMillis)
        assertNull(TimerLogic.find(result, TIMER_HERBAL_TEA))
    }

    @Test
    fun normalized_finishedHerbalTeaBecomesBlackTea() {
        val timers = TimerLogic.withStatus(
            TimerLogic.initialTimers(now, withHerbalTea = true, defaultDuration),
            TIMER_HERBAL_TEA, TimerStatus.FINISHED
        )

        val result = TimerLogic.normalized(timers, blackTeaDefault)

        assertEquals(TIMER_BLACK_TEA, result.first().id)
        assertEquals(TimerStatus.FINISHED, result.first().status)
    }

    @Test
    fun normalized_sortsInDisplayOrder() {
        val unsorted = TimerLogic.withGreenTea(emptyList(), now, 60_000L) +
            TimerLogic.initialTimers(now, withHerbalTea = true, defaultDuration).reversed()

        val result = TimerLogic.normalized(unsorted, blackTeaDefault)

        assertEquals(listOf(TIMER_HERBAL_TEA, TIMER_COOL_DOWN, TIMER_GREEN_TEA), result.map { it.id })
    }

    // --- Abgelaufen / ausstehend ---

    @Test
    fun expiredAndPending_splitRunningTimersByEndTime() {
        val timers = TimerLogic.initialTimers(now, withHerbalTea = false, defaultDuration)
        // 5 Minuten später: Schwarztee (2 min) vorbei, Abkühlen (21 min) läuft noch.
        val later = now + 5 * 60_000L

        assertEquals(listOf(TIMER_BLACK_TEA), TimerLogic.expired(timers, later).map { it.id })
        assertEquals(listOf(TIMER_COOL_DOWN), TimerLogic.pending(timers, later).map { it.id })
    }

    @Test
    fun expired_ignoresTimersThatAreNotRunning() {
        val timers = TimerLogic.withStatus(
            TimerLogic.initialTimers(now, withHerbalTea = false, defaultDuration),
            TIMER_BLACK_TEA, TimerStatus.CANCELLED
        )

        assertTrue(TimerLogic.expired(timers, now + 60 * 60_000L).none { it.id == TIMER_BLACK_TEA })
    }

    // --- Reihenfolge der Benachrichtigungen ---

    @Test
    fun runningInNotificationOrder_postsBlackTeaLast() {
        val timers = TimerLogic.withGreenTea(
            TimerLogic.initialTimers(now, withHerbalTea = false, defaultDuration), now, 60_000L
        )

        val order = TimerLogic.runningInNotificationOrder(timers).map { it.id }

        // Zuletzt gepostet = zuoberst angezeigt.
        assertEquals(listOf(TIMER_GREEN_TEA, TIMER_COOL_DOWN, TIMER_BLACK_TEA), order)
    }

    @Test
    fun runningInNotificationOrder_skipsTimersThatAreNotRunning() {
        val timers = TimerLogic.withStatus(
            TimerLogic.initialTimers(now, withHerbalTea = false, defaultDuration),
            TIMER_COOL_DOWN, TimerStatus.FINISHED
        )

        assertEquals(
            listOf(TIMER_BLACK_TEA),
            TimerLogic.runningInNotificationOrder(timers).map { it.id }
        )
    }
}
