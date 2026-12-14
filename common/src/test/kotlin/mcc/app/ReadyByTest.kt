package mcc.app

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import mcc.recipe.Recipe
import mcc.recipe.Segment
import mcc.recipe.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadyByTest {
    private val tz = TimeZone.getTimeZone("Europe/Lisbon")

    private fun at(day: Int, h: Int, m: Int, s: Int = 0): Long = Calendar.getInstance(tz).apply {
        clear(); set(2026, Calendar.DECEMBER, day, h, m, s)
    }.timeInMillis

    private fun hm(t: Long) = ReadyBy.clock(t, Locale.UK, true, tz)

    @Test fun defaultIsTheNextHalfHour() {
        assertEquals(at(14, 19, 30), ReadyBy.defaultTarget(at(14, 18, 40), 45, tz)) // done 19:25
        assertEquals(at(14, 20, 0), ReadyBy.defaultTarget(at(14, 18, 50), 45, tz)) // done 19:35
        assertEquals(at(14, 19, 30), ReadyBy.defaultTarget(at(14, 18, 45), 45, tz)) // done 19:30 exactly
        assertEquals(at(14, 20, 0), ReadyBy.defaultTarget(at(14, 18, 45, 20), 45, tz)) // done 19:30:20
        assertEquals(at(15, 0, 30), ReadyBy.defaultTarget(at(14, 23, 20), 61, tz)) // past midnight
    }

    @Test fun startTime() {
        val target = at(14, 19, 30)
        assertEquals("18:45", hm(ReadyBy.startAt(target, 45)))
        assertEquals("17:00", hm(ReadyBy.startAt(target, 150)))
    }

    @Test fun pickedTimeIsTheNextOne() {
        assertEquals(at(14, 19, 30), ReadyBy.nextAt(19, 30, at(14, 18, 0), tz))
        assertEquals(at(15, 12, 0), ReadyBy.nextAt(12, 0, at(14, 18, 0), tz))
    }

    @Test fun recipeMinutes() {
        val steps = listOf(Step.Machine(segments = listOf(Segment(300, 1, 100), Segment(61))), Step.Instruction("serve"))
        assertEquals(40, ReadyBy.minutes(Recipe(Recipe.FORMAT, "x", "X", totalMinutes = 40, steps = steps)))
        assertEquals(7, ReadyBy.minutes(Recipe(Recipe.FORMAT, "x", "X", steps = steps)))
        assertNull(ReadyBy.minutes(Recipe(Recipe.FORMAT, "x", "X", steps = listOf(Step.Instruction("mix")))))
    }

    @Test fun clockFollowsTheLocale() {
        assertTrue(ReadyBy.uses24h(Locale.UK))
        assertTrue(ReadyBy.uses24h(Locale.forLanguageTag("pt-PT")))
        assertFalse(ReadyBy.uses24h(Locale.US))
        assertEquals("7:30 PM", ReadyBy.clock(at(14, 19, 30), Locale.US, false, tz).uppercase())
    }

    @Test fun planRoundTrip() {
        val p = ReadyBy.Plan("bacalhau-pt", "Bacalhau | à Brás", 1L, 2L)
        assertEquals(p, ReadyBy.Plan.decode(p.encode()))
        assertNull(ReadyBy.Plan.decode("nonsense"))
    }
}
