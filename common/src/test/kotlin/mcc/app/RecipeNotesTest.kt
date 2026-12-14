package mcc.app

import mcc.app.RecipeNotes.Chip
import mcc.app.RecipeNotes.Note
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecipeNotesTest {
    @Test fun roundTrip() {
        val n = Note(setOf(Chip.SALTY, Chip.MORE_TIME), "Less salt | more time, 5 min", 1_765_000_000_000)
        assertEquals(n, RecipeNotes.decode(RecipeNotes.encode(n)))
        val chipsOnly = Note(setOf(Chip.PERFECT), "", 1L)
        assertEquals(chipsOnly, RecipeNotes.decode(RecipeNotes.encode(chipsOnly)))
    }

    @Test fun unknownChipsAndBadDataAreDropped() {
        assertEquals(Note(setOf(Chip.RUNNY), "x", 5), RecipeNotes.decode("5|runny,spicy|x"))
        assertNull(RecipeNotes.decode("garbage"))
        assertNull(RecipeNotes.decode("5||"))
    }

    @Test fun longTextIsCut() {
        val n = Note(emptySet(), "a".repeat(1000), 1)
        assertEquals(RecipeNotes.MAX_TEXT, RecipeNotes.decode(RecipeNotes.encode(n))!!.text.length)
    }
}
