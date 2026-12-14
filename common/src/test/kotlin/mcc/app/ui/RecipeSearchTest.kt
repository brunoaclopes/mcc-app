package mcc.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeSearchTest {
    private class R(val title: String, tags: List<String>, ingredients: String) {
        val doc = RecipeSearch.Doc(title, tags, ingredients)
    }

    private val recipes = listOf(
        R("Bacalhau à Brás", listOf("Peixe"), "400 g de bacalhau demolhado | 300 g de batata palha | 6 ovos | 1 cebola | azeite"),
        R("Bolo de chocolate", listOf("Sobremesas"), "200 g de chocolate negro | 150 g de açúcar | 4 ovos | 100 g de farinha"),
        R("Sopa de legumes", listOf("Sopas"), "2 cenouras | 1 courgette | 1 batata | água | sal | azeite"),
        R("Arroz de pato", listOf("Carne"), "1 pato | 300 g de arroz | chouriço | cebola | sal"),
        R("Mousse de chocolate", listOf("Sobremesas"), "200 g de chocolate | 4 ovos | 50 g de açúcar"),
        R("Caldo verde", listOf("Sopas"), "couve galega | 3 batatas | chouriço | azeite | água"),
        R("Frango com arroz", listOf("Carne"), "1 frango | 250 g de arroz | tomate | cebola"),
        R("Chocolate chip cookies", listOf("Baking"), "200 g butter | 150 g sugar | 200 g flour | 100 g chocolate chips"),
        R("Batata assada", listOf("Acompanhamentos"), "1 kg de batata | sal"),
    )

    private fun search(q: String): List<String> {
        val query = RecipeSearch.Query(q)
        return RecipeSearch.rank(query, recipes) { RecipeSearch.score(query, it.doc) }.map { it.title }
    }

    @Test fun accentsAndCase() {
        assertEquals("Bacalhau à Brás", search("BRAS").first())
        assertEquals(listOf("Bolo de chocolate", "Mousse de chocolate"), search("acucar"))
    }

    @Test fun typos() {
        assertEquals("Bacalhau à Brás", search("bacalau").first())
        assertTrue("Bolo de chocolate" in search("chocolat"))
        assertTrue("Bolo de chocolate" in search("chocolta"))
        assertTrue("Frango com arroz" in search("frnago"))
        // eight letters and more: two letters off
        assertEquals(listOf("Bacalhau à Brás"), search("bacalhaau demolado"))
    }

    @Test fun shortWordsAreStrict() {
        // "sopa" must not catch everything one letter away ("sal", "soja", "copa"...): just the soups
        assertEquals(listOf("Sopa de legumes", "Caldo verde"), search("sopa"))
        assertEquals(0, RecipeSearch.match("ovo", "ova"))
        assertEquals(0, RecipeSearch.match("sal", "sol"))
    }

    @Test fun prefixWhileTyping() {
        assertEquals(listOf("Bolo de chocolate", "Mousse de chocolate", "Chocolate chip cookies"), search("choc"))
    }

    @Test fun ranking() {
        // title, then an exact ingredient, then the start of one
        assertEquals(listOf("Batata assada", "Bacalhau à Brás", "Sopa de legumes", "Caldo verde"), search("batata"))
        // an exact word beats a typo
        assertEquals(listOf("Bolo de chocolate", "Mousse de chocolate", "Chocolate chip cookies"), search("chocolate"))
        assertTrue(RecipeSearch.match("arroz", "arroz") > RecipeSearch.match("arroz", "arrozes"))
        assertTrue(RecipeSearch.match("arroz", "arrozes") > RecipeSearch.match("arroz", "aroz"))
    }

    @Test fun everyTermAndWordMustMatch() {
        assertEquals(listOf("Frango com arroz"), search("frango, arroz"))
        assertEquals(listOf("Arroz de pato"), search("arroz pato"))
        assertTrue(search("frango, chocolate").isEmpty())
    }

    @Test fun shortWordsInLongerQueriesAreIgnored() {
        assertEquals(listOf("Arroz de pato"), search("arroz de pato"))
        assertEquals(recipes.size, search("").size)
        assertEquals(recipes.size, search(" , ").size)
    }

    @Test fun distance() {
        assertEquals(1, RecipeSearch.distance("bacalau", "bacalhau"))
        assertEquals(1, RecipeSearch.distance("chocolta", "chocolat"))
        assertEquals(2, RecipeSearch.distance("abcd", "badc"))
        assertEquals(3, RecipeSearch.distance("", "abc"))
        assertTrue(RecipeSearch.distance("tomate", "chocolate", max = 2) > 2)
    }
}
