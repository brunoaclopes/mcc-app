package mcc.recipe

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProgramsTest {
    @Test fun everyProgramIsValidAndFitsTheMachine() {
        val all = Programs.LANGUAGES.flatMap { Programs.all(it) }
        assertTrue(all.size >= 18)
        assertEquals(Programs.multi.size, Programs.multi.map { it.id }.toSet().size, "ids must be unique")
        for (r in all) {
            assertEquals(emptyList(), r.validate(), r.id)
            assertEquals(emptyList(), RecipeFit.problems(r, RecipeFit.SPECIAL), r.id)
            val json = Recipe.json.encodeToString(Recipe.serializer(), r)
            assertEquals(r, Recipe.parse(json), r.id)
        }
    }

    @Test fun bothLanguagesHaveTheSamePrograms() {
        for (m in Programs.multi) assertEquals(Programs.LANGUAGES, m.languages, m.id)
        assertEquals("Arroz branco", Programs.byId("program-rice-pt", "pt")?.title, "ids of older versions still work")
        assertEquals("White rice", Programs.byId("program-rice", "it")?.title, "English where the programs lack the language")
    }

    @Test fun heatingProgramsAskForEnoughContent() {
        for (r in Programs.LANGUAGES.flatMap { Programs.all(it) }) {
            val heats = r.steps.any { it is Step.Machine && it.segments.any { s -> s.tempC > 0 } }
            if (!heats) continue
            val weigh = r.steps.filterIsInstance<Step.Weigh>().maxOfOrNull { it.grams }
            val text = r.steps.joinToString(" ") { it.text } + " " + r.notes.joinToString(" ") + " " +
                r.ingredients.flatMap { g -> g.items.map { it.text } }.joinToString(" ")
            val need = 50 // as the machine layer (SafetyLimits.minContentForHeatGrams / minContentForRoastGrams)
            assertTrue((weigh ?: 0) >= need || "$need g" in text || Regex("\\d kg").containsMatchIn(text), r.id)
        }
    }

    @Test fun everyProgramPhotoIsBundled() {
        val dir = java.io.File("../common/src/main/assets")
        for (r in Programs.LANGUAGES.flatMap { Programs.all(it) }) {
            val img = r.image ?: continue // drawn cover
            assertTrue(img.startsWith(Programs.ASSET), r.id)
            assertTrue(java.io.File(dir, img.removePrefix("asset:")).isFile, "missing ${img} for ${r.id}")
        }
    }

    @Test fun cleaningIsKeptOutOfTheCookingPrograms() {
        assertTrue(Programs.cooking().none { Programs.isCleaning(it) })
        assertEquals("pt", Programs.cleaning("pt").language)
        assertTrue(Programs.isCleaning(Programs.cleaning("en")))
    }

    @Test fun prewashIsAShortWarmSoakListedWithTheCleanings() {
        for (lang in listOf("en", "pt")) {
            val r = Programs.cleanings(lang).single { it.id == "program-clean-prewash" }
            assertTrue(Programs.isCleaning(r))
            assertEquals(500, r.steps.filterIsInstance<Step.Weigh>().single().grams)
            val soak = r.steps.filterIsInstance<Step.Machine>().single().segments.single()
            assertEquals(240, soak.seconds)
            assertEquals(60, soak.tempC)
            assertTrue(soak.speed in 1..3)
        }
        assertEquals("Prewash", Programs.cleanings("en").first { it.id.contains("prewash") }.title)
        assertEquals("Pré-lavagem", Programs.cleanings("pt").first { it.id.contains("prewash") }.title)
    }
}
