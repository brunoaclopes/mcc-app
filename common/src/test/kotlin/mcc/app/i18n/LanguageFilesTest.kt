package mcc.app.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The language files in common/src/main/assets/i18n. English is the reference: every text the code asks for must be
 * in en.properties. The languages the project maintains ([COMPLETE]) must have every key; a contributed language may
 * lag behind (its missing texts show in English, and this test lists them) but must not have unknown keys or
 * different {placeholders}.
 */
class LanguageFilesTest {
    private fun strict(code: String) = L::class.java.classLoader!!.getResourceAsStream("i18n/$code.properties")!!.use { Texts.read(code, it) }
    private val en = strict("en")

    @Test fun everyTextTheCodeAsksForIsInEnglish() {
        // without a fallback, a missing key throws; the dump calls every text with every kind of argument
        val dump = TextDump.dump(Strings(en))
        assertFalse(dump.lines().filter { "IllegalStateException" in it }.joinToString("\n"), "IllegalStateException" in dump)
    }

    @Test fun everyFileMatchesEnglish() {
        val problems = ArrayList<String>()
        for (code in L.codes) {
            val t = strict(code)
            val missing = en.keys - t.keys
            if (missing.isNotEmpty()) {
                if (code in COMPLETE) problems += "$code.properties is missing ${missing.sorted()}"
                else println("$code.properties: ${missing.size} texts not translated yet (shown in English): ${missing.sorted()}")
            }
            (t.keys - en.keys - OPTIONAL).takeIf { it.isNotEmpty() }?.let { problems += "$code.properties has keys English doesn't: ${it.sorted()}" }
            for (k in t.keys intersect en.keys) {
                val want = Texts.placeholders(en[k]); val got = Texts.placeholders(t[k])
                if (want != got) problems += "$code.properties $k: placeholders $got, English has $want"
            }
            t.own("language.recipes")?.let { if (!it.matches(Regex("[a-z]{2,3}"))) problems += "$code.properties: language.recipes must be a language code (en, pt, it...)" }
            if (L.strings(code).recipeLanguage != (t.own("language.recipes") ?: code)) problems += "$code: the recipe language is the UI language unless language.recipes says otherwise"
            if (t.locale.language != code) problems += "$code.properties: language.locale ${t["language.locale"]} is not a $code locale"
            if (t["language.name"].isBlank()) problems += "$code.properties: language.name is empty"
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun everyLanguageWorks() {
        for (code in L.codes) {
            val dump = TextDump.dump(L.strings(code))
            assertFalse("$code: " + dump.lines().filter { "IllegalStateException" in it }, "IllegalStateException" in dump)
        }
    }

    @Test fun pickerListsEveryFile() {
        assertTrue(L.codes.containsAll(COMPLETE))
        assertEquals(L.codes.toSet(), L.choices().map { it.first }.toSet())
    }

    @Test fun unknownLanguageFallsBack() {
        assertTrue(L.systemDefault() in L.codes)
        assertEquals(L.systemDefault(), L.known("xx"))
        assertEquals(L.systemDefault(), L.known(null))
        assertEquals("pt", L.known("pt"))
    }

    @Test fun placeholders() {
        assertEquals("3 g of 5", Texts.format("{a} g of {b}", arrayOf("a" to 3, "b" to 5)))
        assertEquals("{x} stays", Texts.format("{x} stays", arrayOf("a" to 1)))
    }

    companion object {
        /** Maintained with the code: a new text needs its translation in these before it merges. */
        val COMPLETE = setOf("en", "pt")
        /** Optional keys English doesn't have: language.recipes (recipes in another language than the UI's). */
        val OPTIONAL = setOf("language.recipes")
    }
}
