package mcc.recipe

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MultilingualTest {
    private val v1 = """{"format": "mcc-recipe/1", "id": "sample-hummus-pt", "title": "Húmus", "language": "pt",
        "tags": ["Exemplo"], "ingredients": [{"group": null, "items": [{"text": "400 g de grão"}]}],
        "steps": [{"type": "weigh", "text": "Coloque o grão no copo.", "grams": 400},
                  {"type": "machine", "text": "Triturar.", "mode": "run", "segments": [{"seconds": 30, "speed": 5}]}]}"""

    private val v2 = """{"format": "mcc-recipe/2", "id": "sample-hummus", "languages": ["en", "pt"],
        "title": {"en": "Hummus", "pt": "Húmus"}, "servings": "6",
        "tags": [{"en": "Sample", "pt": "Exemplo"}],
        "ingredients": [{"group": {"en": "Dip", "pt": "Pasta"}, "items": [{"text": {"en": "400 g chickpeas", "pt": "400 g de grão"}}]}],
        "steps": [{"type": "weigh", "text": {"en": "Put the chickpeas in the bowl.", "pt": "Coloque o grão no copo."}, "grams": 400},
                  {"type": "machine", "mode": "run", "segments": [{"seconds": 30, "speed": 5, "tempC": 0, "reverse": false}]},
                  {"type": "instruction", "text": {"en": "Serve.", "pt": "Sirva.", "it": "Servire."}}],
        "notes": [{"en": "Keeps 3 days.", "pt": "Dura 3 dias."}]}"""

    @Test fun readsVersion1AsBefore() {
        val r = Recipe.parse(v1, "en")
        assertEquals("sample-hummus-pt", r.id)
        assertEquals("pt", r.language)
        assertEquals("Húmus", r.title)
        assertEquals(listOf("pt"), r.availableLanguages)
        assertTrue(r.hasLanguage("pt")); assertFalse(r.hasLanguage("en"))
    }

    @Test fun readsVersion2InEachLanguage() {
        val en = Recipe.parse(v2, "en")
        val pt = Recipe.parse(v2, "pt")
        assertEquals("sample-hummus", en.id); assertEquals("sample-hummus", pt.id)
        assertEquals("Hummus" to "Húmus", en.title to pt.title)
        assertEquals("en" to "pt", en.language to pt.language)
        assertEquals(listOf("Exemplo"), pt.tags)
        assertEquals("Pasta", pt.ingredients[0].group)
        assertEquals("400 g de grão", pt.ingredients[0].items[0].text)
        assertEquals("Coloque o grão no copo.", pt.steps[0].text)
        assertEquals(listOf("Dura 3 dias."), pt.notes)
        assertEquals("6", pt.servings, "a plain string is the same in every language")
        assertEquals("", pt.steps[1].text, "a machine step may have no text: the apps describe it from its settings")
        assertEquals(pt.steps.drop(1).first(), en.steps.drop(1).first())
        assertEquals(listOf("en", "pt"), pt.languages)
    }

    @Test fun fallsBackToEnglishThenToAnyLanguage() {
        val it = Recipe.parse(v2, "it")
        assertEquals("en", it.language, "the language its texts are in")
        assertFalse(it.hasLanguage("it"))
        assertEquals("Hummus", it.title)
        assertEquals("Servire.", it.steps[2].text, "a text that has the language uses it")
        val ptOnly = MultiRecipe.parse(v1).inLanguage("de")
        assertEquals("Húmus", ptOnly.title)
        assertEquals("pt", ptOnly.language)
        assertEquals("x", LText(mapOf("pt" to "x")).pick("de"))
        assertEquals("y", LText(mapOf("pt" to "x", "en" to "y")).pick("de"))
    }

    @Test fun mergesLanguagesIntoOneFile() {
        val en = Recipe.parse(v2, "en").copy(id = "sample-hummus-en", languages = emptyList())
        val pt = Recipe.parse(v2, "pt").copy(id = "sample-hummus-pt", languages = emptyList())
        val m = MultiRecipe.of(listOf(en, pt))
        assertEquals("sample-hummus", m.id)
        assertEquals(listOf("en", "pt"), m.languages)
        val again = MultiRecipe.parse(m.encode())
        assertEquals("Húmus", again.inLanguage("pt").title)
        assertEquals("Hummus", again.inLanguage("en").title)
        assertTrue(m.encode().contains("\"mcc-recipe/2\""))
    }

    @Test fun refusesVersionsThatDifferInMoreThanWords() {
        val en = Recipe.parse(v2, "en")
        val pt = Recipe.parse(v2, "pt").let { r -> r.copy(steps = r.steps.mapIndexed { i, s -> if (i == 0) (s as Step.Weigh).copy(grams = 300) else s }) }
        assertFailsWith<IllegalArgumentException> { MultiRecipe.of(listOf(en, pt)) }
    }

    @Test fun addsALanguage() {
        val m = MultiRecipe.parse(v2)
        val en = m.inLanguage("en")
        val it = en.copy(title = "Hummus all'italiana", language = "it")
        val more = m.withLanguage(it)
        assertEquals(listOf("en", "pt", "it"), more.languages)
        assertEquals("Hummus all'italiana", more.inLanguage("it").title)
        assertEquals("Húmus", more.inLanguage("pt").title)
        assertTrue(more.inLanguage("it").hasLanguage("it"))
    }

    @Test fun rejectsBadTexts() {
        assertFailsWith<IllegalArgumentException> { MultiRecipe.parse(v2.replace("\"servings\": \"6\"", "\"servings\": 6")) }
        assertFailsWith<IllegalArgumentException> { MultiRecipe.parse(v2.replace("\"languages\": [\"en\", \"pt\"],", "")) }
    }

    @Test fun readsTheRepositorySamplesAndIndex() {
        val dir = java.io.File("../recipe-repo")
        val files = java.io.File(dir, "recipes").listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        assertTrue(files.isNotEmpty())
        for (f in files) {
            val m = MultiRecipe.parse(f.readText())
            assertEquals(listOf("en", "pt"), m.languages, f.name)
            for (lang in listOf("en", "pt", "it")) assertEquals(emptyList(), RecipeFit.problems(Recipe.parse(f.readText(), lang), RecipeFit.SPECIAL), f.name)
            assertTrue(MultiRecipe.sameStructure(m.inLanguage("en"), m.inLanguage("pt")))
        }
        val idx = RecipeIndex.parse(java.io.File(dir, "index.json").readText())
        val hummus = idx.recipes.first { it.id == "sample-hummus" }
        assertEquals("Húmus", hummus.inLanguage("pt").title)
        assertEquals("Hummus", hummus.inLanguage("it").title)
    }

    @Test fun indexEntryInLanguage() {
        val e = MultiRecipe.parse(v2).entry("recipes/sample-hummus.json")
        assertEquals("Hummus", e.title)
        assertEquals("Húmus", e.inLanguage("pt").title)
        assertEquals("pt", e.inLanguage("pt").language)
        assertEquals("Hummus", e.inLanguage("it").title)
        assertEquals("en", e.inLanguage("it").language)
        assertEquals(listOf("Exemplo"), e.inLanguage("pt").tags)
    }
}
