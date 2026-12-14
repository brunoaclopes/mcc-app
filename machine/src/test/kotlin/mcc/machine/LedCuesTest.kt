package mcc.machine

import kotlin.test.Test
import kotlin.test.assertEquals

class LedCuesTest {
    private val cook = RunRequest(speedLevel = 1, temperatureC = 100, durationMillis = 5 * 60_000L)

    @Test fun countdownOnlyInTheLastTenSecondsOfATimedRun() {
        val c = LedCues()
        assertEquals(LedCues.Cue.NONE, c.update(true, cook, 60_000, 90, false))
        assertEquals(LedCues.Cue.NONE, c.update(true, cook, 10_001, 90, false))
        assertEquals(LedCues.Cue.COUNTDOWN, c.update(true, cook, 10_000, 90, false))
        assertEquals(LedCues.Cue.COUNTDOWN, c.update(true, cook, 1, 90, false))
    }

    @Test fun noCountdownForOpenTurboOrShortRuns() {
        val c = LedCues()
        assertEquals(LedCues.Cue.NONE, c.update(true, cook.copy(open = true), 5_000, 30, false))
        assertEquals(LedCues.Cue.NONE, c.update(true, RunRequest(10, 0, 10_000, mode = RunMode.TURBO), 5_000, 30, false))
        assertEquals(LedCues.Cue.NONE, c.update(true, RunRequest(5, 0, 15_000), 5_000, 30, false))
        assertEquals(LedCues.Cue.NONE, c.update(true, null, 5_000, 30, false))
    }

    @Test fun hotBowlAfterARunUntilItCools() {
        val c = LedCues()
        c.update(true, cook, 1_000, 98, false)
        assertEquals(LedCues.Cue.HOT_BOWL, c.update(false, null, 0, 98, false))
        assertEquals(LedCues.Cue.HOT_BOWL, c.update(false, null, 0, 50, false))
        assertEquals(LedCues.Cue.NONE, c.update(false, null, 0, 49, false))
        // once cleared it stays clear, even if the reading wobbles back up
        assertEquals(LedCues.Cue.NONE, c.update(false, null, 0, 50, false))
    }

    @Test fun lidOpenOrANewRunEndsTheHotBowl() {
        val c = LedCues()
        c.update(true, cook, 1_000, 90, false)
        assertEquals(LedCues.Cue.HOT_BOWL, c.update(false, null, 0, 90, false))
        assertEquals(LedCues.Cue.NONE, c.update(false, null, 0, 90, true))
        assertEquals(LedCues.Cue.NONE, c.update(false, null, 0, 90, false))

        c.update(true, cook, 1_000, 90, false)
        assertEquals(LedCues.Cue.HOT_BOWL, c.update(false, null, 0, 90, false))
        assertEquals(LedCues.Cue.NONE, c.update(true, cook, 60_000, 90, false))
    }

    @Test fun aWarmBowlWithoutARunOrACoolRunIsNoNews() {
        val c = LedCues()
        assertEquals(LedCues.Cue.NONE, c.update(false, null, 0, 80, false))
        c.update(true, cook, 1_000, 40, false)
        assertEquals(LedCues.Cue.NONE, c.update(false, null, 0, 40, false))
    }
}
