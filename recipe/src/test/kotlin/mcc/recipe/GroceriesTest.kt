package mcc.recipe

import mcc.recipe.Groceries.Aisle
import kotlin.test.Test
import kotlin.test.assertEquals

class GroceriesTest {
    @Test fun aislesInBothLanguages() {
        val cases = mapOf(
            "1 cebola (100 g)" to Aisle.PRODUCE, "2 dentes de alho" to Aisle.PRODUCE, "3 Limões" to Aisle.PRODUCE,
            "2 garlic cloves" to Aisle.PRODUCE, "1 red pepper" to Aisle.PRODUCE, "1 batata-doce" to Aisle.PRODUCE,
            "500 g de peito de frango" to Aisle.MEAT_FISH, "400 g bacalhau demolhado" to Aisle.MEAT_FISH, "200 g minced beef" to Aisle.MEAT_FISH,
            "3 ovos" to Aisle.DAIRY_EGGS, "200 ml de natas" to Aisle.DAIRY_EGGS, "50 g unsalted butter" to Aisle.DAIRY_EGGS,
            "Queijo ralado" to Aisle.DAIRY_EGGS, "4 fatias de pão" to Aisle.BAKERY, "1 baguette" to Aisle.BAKERY,
            "200 g de farinha (tipo 405)" to Aisle.PANTRY, "1 l de caldo de galinha" to Aisle.PANTRY, "400 ml coconut milk" to Aisle.PANTRY,
            "2 tbsp olive oil" to Aisle.PANTRY, "1 lata de tomate pelado" to Aisle.PANTRY, "300 g egg noodles" to Aisle.PANTRY,
            "Sal q.b." to Aisle.SPICES, "1 c. de chá de canela" to Aisle.SPICES, "Pimenta preta moída" to Aisle.SPICES,
            "1 tsp ground cumin" to Aisle.SPICES, "1 tsp garlic powder" to Aisle.SPICES,
            "200 g ervilhas congeladas" to Aisle.FROZEN, "300 g frozen peas" to Aisle.FROZEN,
            "100 ml de vinho branco" to Aisle.DRINKS, "1 c. de chá de sumo de limão" to Aisle.PRODUCE,
            "Água" to Aisle.OTHER,
        )
        cases.forEach { (text, aisle) -> assertEquals(aisle, Groceries.aisle(text), text) }
    }

    @Test fun parsesAmountsAndUnits() {
        val p = Groceries.parse("1,5 kg de batatas")
        assertEquals(1500.0, p.value); assertEquals("g", p.base); assertEquals(" de batatas", p.rest); assertEquals("batata", p.key)
        assertEquals(30.0, Groceries.parse("3 cl rum").value)
        assertEquals("tsp", Groceries.parse("½ c. de chá de sal").base)
        assertEquals(0.5, Groceries.parse("½ c. de chá de sal").value)
        assertEquals("", Groceries.parse("3 gemas").base)   // not grams
        assertEquals(null, Groceries.parse("2-3 tomatoes").key)
        assertEquals("sal", Groceries.parse("Sal q.b.").key)
    }

    @Test fun mergesSameIngredient() {
        val lines = Groceries.merge(
            listOf("200 g de farinha", "1 kg farinha", "1 cebola (100 g)", "2 cebolas médias", "250 ml leite", "1 l de leite",
                "1 c. de sopa de azeite", "2 c. de sopa de azeite", "Sal q.b.", "sal", "100 g de cebola"),
            comma = true,
        )
        assertEquals(
            listOf("1,2 kg de farinha", "3 cebolas médias", "1,25 l leite", "3 c. de sopa de azeite", "Sal q.b.", "100 g de cebola"),
            lines.map { it.text },
        )
        assertEquals(listOf(0, 1), lines[0].sources)
        assertEquals(listOf(8, 9), lines[4].sources)
    }

    @Test fun englishMergeAndPlurals() {
        val lines = Groceries.merge(listOf("1 tomato", "2 tomatoes", "500 ml milk", "0.5 l milk", "1 tbsp sugar", "2 tsp sugar"), comma = false)
        assertEquals(listOf("3 tomatoes", "1 l milk", "1 tbsp sugar", "2 tsp sugar"), lines.map { it.text })
    }

    @Test fun singleLinesKeepTheirText() {
        val lines = Groceries.merge(listOf("2-3 tomatoes", "2-3 tomatoes", "1 egg (medium)"), comma = false)
        assertEquals(listOf("2-3 tomatoes", "2-3 tomatoes", "1 egg (medium)"), lines.map { it.text })
    }
}
