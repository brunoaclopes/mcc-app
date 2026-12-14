package mcc.app

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import mcc.recipe.Recipe
import mcc.recipe.Step

/**
 * "Ready by…": when to start a recipe so it is done at a chosen time. Both apps show it on the recipe page; the
 * phone reminds with a notification and the machine on Home. It never starts anything (see ROADMAP, Not planned).
 */
object ReadyBy {
    private const val MIN = 60_000L

    /** Minutes from starting to eating: the recipe's total time, or else at least the time its machine steps run. */
    fun minutes(r: Recipe): Int? = r.totalMinutes?.takeIf { it > 0 }
        ?: r.steps.filterIsInstance<Step.Machine>().sumOf { m -> m.segments.sumOf { it.seconds } }.takeIf { it > 0 }?.let { (it + 59) / 60 }

    /** The first round half hour (:00 or :30) at which a recipe started now would be done. */
    fun defaultTarget(now: Long, minutes: Int, tz: TimeZone = TimeZone.getDefault()): Long {
        val c = Calendar.getInstance(tz).apply { timeInMillis = now + minutes * MIN; set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val m = c.get(Calendar.MINUTE)
        if (m != 0 && m != 30) c.add(Calendar.MINUTE, if (m < 30) 30 - m else 60 - m)
        // done exactly on the half hour still needs a moment to plate up: take the next one only when seconds were cut
        if (c.timeInMillis < now + minutes * MIN) c.add(Calendar.MINUTE, 30)
        return c.timeInMillis
    }

    fun startAt(target: Long, minutes: Int): Long = target - minutes * MIN

    /** The next time the clock shows [hour]:[minute] (today, or tomorrow when that is past): what a time picker means. */
    fun nextAt(hour: Int, minute: Int, now: Long, tz: TimeZone = TimeZone.getDefault()): Long {
        val c = Calendar.getInstance(tz).apply {
            timeInMillis = now; set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (c.timeInMillis <= now) c.add(Calendar.DAY_OF_MONTH, 1)
        return c.timeInMillis
    }

    /** A clock time, 24-hour ("19:30") or 12-hour ("7:30 pm") as the phone or the language is set. */
    fun clock(at: Long, locale: Locale, h24: Boolean, tz: TimeZone = TimeZone.getDefault()): String =
        java.text.SimpleDateFormat(if (h24) "HH:mm" else "h:mm a", locale).apply { timeZone = tz }.format(java.util.Date(at))

    /** Whether the language writes times on a 24-hour clock (en-GB and pt-PT do; en-US does not). */
    fun uses24h(locale: Locale): Boolean =
        (java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, locale) as? java.text.SimpleDateFormat)?.toPattern()?.let { 'H' in it || 'k' in it } ?: true

    /** A reminder: start [title] at [startAt] to eat at [readyAt]. Kept as one line in the app's preferences. */
    data class Plan(val recipeId: String, val title: String, val startAt: Long, val readyAt: Long) {
        fun encode() = "$recipeId|$startAt|$readyAt|$title"

        companion object {
            fun decode(s: String?): Plan? {
                val p = s?.split('|', limit = 4)?.takeIf { it.size == 4 } ?: return null
                return Plan(p[0], p[3], p[1].toLongOrNull() ?: return null, p[2].toLongOrNull() ?: return null)
            }
        }
    }
}
