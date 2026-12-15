package mcc.app.ui

import mcc.recipe.RecipeIndex
import org.junit.Test
import kotlin.test.assertEquals

class RecipeFilterTest {
    private fun v1(id: String, lang: String, title: String) = RecipeIndex.Entry(id, title, lang, file = "recipes/$id.json")
    private val v2 = RecipeIndex.Entry("sample-hummus", "Hummus", "en", file = "recipes/sample-hummus.json",
        languages = listOf("en", "pt"), titles = mapOf("en" to "Hummus", "pt" to "Húmus"),
        tagsByLanguage = mapOf("en" to listOf("Sample"), "pt" to listOf("Exemplo")))

    @Test fun oneEntryPerRecipeInTheRecipeLanguage() {
        val list = listOf(v1("soup-en", "en", "Soup"), v1("soup-pt", "pt", "Sopa"), v2)
        assertEquals(listOf("Sopa", "Húmus"), list.visible("pt").map { it.title })
        assertEquals(listOf("Soup", "Hummus"), list.visible("en").map { it.title })
        assertEquals(listOf("Exemplo"), list.visible("pt")[1].tags)
    }

    @Test fun anyOtherLanguageFallsBackToEnglish() {
        val list = listOf(v1("soup-pt", "pt", "Sopa"), v1("soup-en", "en", "Soup"), v2, v1("caldo-pt", "pt", "Caldo verde"))
        val it = list.visible("it")
        assertEquals(listOf("Soup", "Hummus", "Caldo verde"), it.map { e -> e.title })
        assertEquals(listOf("en", "en", "pt"), it.map { e -> e.language })
    }
}
