package mcc.app

import android.content.SharedPreferences

/**
 * "How was it?": one note per recipe, by [recipeKey] (so both languages share it), kept per device in the app's
 * preferences like [Favourites]. A note is a few quick verdicts ([Chip]) and an optional line of text. The chips are
 * stored as codes, not words, so a note reads right after the language changes.
 */
class RecipeNotes(private val sp: SharedPreferences) {
    enum class Chip(val code: String) {
        PERFECT("perfect"), SALTY("salty"), BLAND("bland"), MORE_TIME("moreTime"), OVERCOOKED("overcooked"), THICK("thick"), RUNNY("runny");
        companion object { fun of(code: String) = values().firstOrNull { it.code == code } }
    }

    data class Note(val chips: Set<Chip>, val text: String, val at: Long) {
        val isEmpty get() = chips.isEmpty() && text.isBlank()
    }

    fun get(id: String): Note? = sp.getString(PREFIX + recipeKey(id), null)?.let { decode(it) }

    /** Saves the note, or deletes it when it says nothing. */
    fun put(id: String, note: Note) {
        if (note.isEmpty) delete(id) else sp.edit().putString(PREFIX + recipeKey(id), encode(note)).apply()
    }

    fun delete(id: String) = sp.edit().remove(PREFIX + recipeKey(id)).apply()

    companion object {
        private const val PREFIX = "note:"
        /** Longest text kept: a note, not a recipe. */
        const val MAX_TEXT = 300

        /** "at|chip,chip|text": the text goes last, so it may contain anything. */
        fun encode(n: Note): String = "${n.at}|${n.chips.joinToString(",") { it.code }}|${n.text.trim().take(MAX_TEXT)}"

        fun decode(s: String): Note? {
            val parts = s.split('|', limit = 3)
            if (parts.size != 3) return null
            val at = parts[0].toLongOrNull() ?: return null
            val chips = parts[1].split(',').mapNotNull { Chip.of(it) }.toCollection(LinkedHashSet())
            return Note(chips, parts[2], at).takeUnless { it.isEmpty }
        }
    }
}
