package mcc.recipe

import mcc.recipe.online.RecipeManagers
import mcc.recipe.online.RecipeManagers.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecipeManagersTest {
    private val mealie = """
        {"id":"5f1c","name":"Sopa de abóbora","slug":"sopa-de-abobora","description":"Uma sopa simples.","recipeYield":"4 doses","recipeServings":4,
         "totalTime":"45 minutes","prepTime":null,"orgURL":"https://example.com/sopa",
         "tags":[{"name":"Sopas"}],"recipeCategory":[{"name":"Jantar"}],
         "recipeIngredient":[
          {"title":"Sopa","note":"","quantity":1,"unit":{"name":"kg"},"food":{"name":"abóbora"},"display":"","originalText":"1 kg abóbora"},
          {"title":null,"note":"picada","quantity":1,"unit":null,"food":{"name":"cebola"},"display":"","originalText":null},
          {"title":"Para servir","note":"Sementes de abóbora q.b.","quantity":0,"unit":null,"food":null,"display":"","originalText":null}],
         "recipeInstructions":[{"id":"a","title":"","text":"Corte a abóbora."},{"id":"b","title":"Cozer","text":"Coza 20 minutos."}],
         "notes":[{"title":"Dica","text":"Fica melhor no dia seguinte."}]}
    """.trimIndent()

    private val tandoor = """
        {"id":42,"name":"Chicken curry","description":"Weeknight curry","servings":4,"servings_text":"portions","working_time":15,"waiting_time":30,
         "source_url":"https://example.org/curry","keywords":[{"id":1,"name":"curry","label":"curry"}],
         "steps":[
          {"name":"","instruction":"Chop the onion and fry it.","ingredients":[
            {"food":{"name":"onion"},"unit":null,"amount":1,"note":"","is_header":false,"no_amount":false},
            {"food":{"name":"olive oil"},"unit":{"name":"tbsp"},"amount":2,"note":"","is_header":false,"no_amount":false}]},
          {"name":"Sauce","instruction":"Add the rest and simmer.","ingredients":[
            {"food":null,"unit":null,"amount":0,"note":"For the sauce","is_header":true,"no_amount":true},
            {"food":{"name":"coconut milk"},"unit":{"name":"ml"},"amount":400,"note":"","is_header":false,"no_amount":false},
            {"food":{"name":"salt"},"unit":null,"amount":0,"note":"to taste","is_header":false,"no_amount":true}]}]}
    """.trimIndent()

    @Test fun mealieRecipe() {
        val m = RecipeManagers.parseRecipe(mealie)!!
        assertEquals("Sopa de abóbora", m.title)
        assertEquals("4 doses", m.servings)
        assertEquals("45 minutes", m.time)
        assertEquals(listOf("Sopa" to listOf("1 kg abóbora", "1 cebola, picada"), "Para servir" to listOf("Sementes de abóbora q.b.")), m.ingredients)
        assertEquals(listOf("Corte a abóbora.", "Cozer: Coza 20 minutos."), m.steps)
        assertEquals(listOf("Dica: Fica melhor no dia seguinte."), m.notes)
        assertEquals(listOf("Sopas", "Jantar"), m.tags)
        assertEquals("https://example.com/sopa", m.url)
    }

    @Test fun tandoorRecipe() {
        val m = RecipeManagers.parseRecipe(tandoor)!!
        assertEquals("Chicken curry", m.title)
        assertEquals("4 portions", m.servings)
        assertEquals("PT45M", m.time)
        assertEquals(listOf(null to listOf("1 onion", "2 tbsp olive oil"), "For the sauce" to listOf("400 ml coconut milk", "salt, to taste")), m.ingredients)
        assertEquals(listOf("Chop the onion and fry it.", "Sauce: Add the rest and simmer."), m.steps)
        assertEquals(listOf("curry"), m.tags)
        assertEquals("https://example.org/curry", m.url)
    }

    @Test fun schemaOrgForTheImport() {
        val text = RecipeManagers.parseRecipe(mealie)!!.asSchemaOrg()
        assertTrue(text.startsWith("Recipe data from a recipe manager (schema.org):\n"))
        val ld = Recipe.json.parseToJsonElement(text.substringAfter('\n')).toString()
        assertTrue("\"@type\":\"Recipe\"" in ld)
        assertTrue("\"recipeIngredient\":[\"Sopa:\",\"1 kg abóbora\",\"1 cebola, picada\",\"Para servir:\",\"Sementes de abóbora q.b.\"]" in ld, ld)
        assertTrue("\"text\":\"Corte a abóbora.\"" in ld)
    }

    @Test fun lists() {
        val ml = RecipeManagers.parseList(Kind.MEALIE, """{"page":1,"items":[{"id":"1","slug":"sopa","name":"Sopa","description":"x"},{"slug":"bolo","name":"Bolo","description":null}]}""")
        assertEquals(listOf(RecipeManagers.Summary("sopa", "Sopa", "x"), RecipeManagers.Summary("bolo", "Bolo", null)), ml)
        val tl = RecipeManagers.parseList(Kind.TANDOOR, """{"count":1,"next":null,"results":[{"id":42,"name":"Chicken curry","description":"Weeknight"}]}""")
        assertEquals(listOf(RecipeManagers.Summary("42", "Chicken curry", "Weeknight")), tl)
        assertEquals("http://nas:9000/api/recipes?search=sopa+de+ab%C3%B3bora&page=1&perPage=50", RecipeManagers.searchUrl(Kind.MEALIE, "http://nas:9000/", "sopa de abóbora"))
        assertEquals("http://nas:8080/api/recipe/42/", RecipeManagers.detailUrl(Kind.TANDOOR, "http://nas:8080", "42"))
    }

    @Test fun files() {
        assertEquals(2, RecipeManagers.parseFile("[$mealie, $tandoor]").size)
        // a web page's JSON-LD with plain strings works too
        val ld = RecipeManagers.parseFile("""{"@graph":[{"@type":"WebPage","name":"x"},{"@type":"Recipe","name":"Bolo","recipeIngredient":["200 g farinha"],"recipeInstructions":"Misture.\nLeve ao forno."}]}""")
        assertEquals(listOf(null to listOf("200 g farinha")), ld.single().ingredients)
        assertEquals(listOf("Misture.", "Leve ao forno."), ld.single().steps)
        assertNull(RecipeManagers.parseRecipe("""{"name":"not a recipe"}"""))
        assertEquals(emptyList(), RecipeManagers.parseFile("not json"))
    }
}
