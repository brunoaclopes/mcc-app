package mcc.recipe

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The shopping list's view of ingredient lines: which aisle each is in, and the same ingredient from several recipes
 * added up ("200 g de farinha" + "1 kg farinha" → "1,2 kg de farinha"). English and Portuguese, accents ignored.
 * Lines whose amounts can't be added (different kinds of unit, ranges) stay separate.
 */
object Groceries {
    /** In the order a shop is usually walked; [OTHER] last. */
    enum class Aisle { PRODUCE, MEAT_FISH, DAIRY_EGGS, BAKERY, PANTRY, SPICES, FROZEN, DRINKS, OTHER }

    // ---- aisles ----

    /**
     * Keywords per aisle, matched as whole words (plural endings allowed). The match with the most words wins
     * ("coconut milk" beats "milk"); between single words, the aisle listed first ("chicken stock" is pantry, not meat).
     */
    private val KEYWORDS: List<Pair<Aisle, String>> = listOf(
        Aisle.FROZEN to "frozen, ice cream, ice, congelado, congelada, ultracongelado, ultracongelada, gelado, gelo",
        Aisle.SPICES to "salt, pepper, black pepper, white pepper, peppercorn, paprika, cumin, cinnamon, nutmeg, oregano, thyme, rosemary, " +
            "bay leaf, curry, turmeric, chilli flakes, chili flakes, pepper flakes, chilli powder, chili powder, garlic powder, onion powder, " +
            "ground cloves, ground ginger, cardamom, saffron, vanilla, vanilla extract, star anise, anise, allspice, cayenne, herbes de provence, spice, " +
            "mixed herbs, stock cube, bouillon cube, " +
            "sal, sal grosso, flor de sal, pimenta, pimenta preta, pimenta branca, colorau, pimentao doce, cominhos, canela, noz moscada, " +
            "oregaos, tomilho, alecrim, louro, folha de louro, caril, curcuma, acafrao, piri piri, gengibre em po, cravinho, cravinhos, " +
            "cardamomo, baunilha, extrato de baunilha, anis, anis estrelado, especiarias, ervas de provence, caldo knorr, cubo de caldo",
        Aisle.PANTRY to "flour, sugar, brown sugar, icing sugar, rice, pasta, spaghetti, penne, macaroni, noodles, lasagne, couscous, quinoa, " +
            "oats, oil, olive oil, vinegar, stock, broth, honey, jam, syrup, maple syrup, cocoa, cocoa powder, chocolate, baking powder, " +
            "baking soda, bicarbonate, yeast, gelatine, cornflour, cornstarch, breadcrumbs, lentils, chickpeas, beans, kidney beans, " +
            "tomato paste, tomato puree, passata, chopped tomatoes, tinned tomatoes, canned tomatoes, coconut milk, coconut cream, " +
            "peanut butter, soy sauce, mustard, ketchup, mayonnaise, olives, capers, nuts, almonds, walnuts, hazelnuts, raisins, " +
            "sesame, seeds, tuna in, canned, tinned, jar, sauce, fish sauce, oyster sauce, condensed milk, " +
            "farinha, farinha de trigo, acucar, acucar mascavado, acucar em po, arroz, massa, esparguete, macarrao, massinhas, cuscuz, " +
            "quinoa, aveia, flocos de aveia, oleo, azeite, vinagre, caldo, mel, compota, doce, xarope, cacau, cacau em po, chocolate, " +
            "fermento, fermento em po, levedura, fermento de padeiro, bicarbonato, gelatina, amido de milho, maizena, pao ralado, " +
            "lentilhas, grao, grao de bico, feijao, feijao encarnado, polpa de tomate, concentrado de tomate, tomate pelado, " +
            "leite de coco, manteiga de amendoim, molho de soja, mostarda, maionese, azeitonas, alcaparras, frutos secos, " +
            "amendoas, nozes, avelas, passas, sesamo, sementes, enlatado, conserva, lata, molho, leite condensado",
        Aisle.DRINKS to "wine, white wine, red wine, beer, port, brandy, rum, whisky, vodka, sparkling water, soda, orange juice, " +
            "apple juice, coffee, tea, " +
            "vinho, vinho branco, vinho tinto, vinho do porto, cerveja, aguardente, brandy, rum, licor, agua com gas, sumo de laranja, " +
            "sumo de maca, cafe, cha",
        Aisle.DAIRY_EGGS to "milk, butter, cream, double cream, single cream, whipping cream, sour cream, cream cheese, cheese, " +
            "parmesan, mozzarella, cheddar, feta, ricotta, mascarpone, yoghurt, yogurt, egg, egg yolk, egg white, yolk, creme fraiche, " +
            "margarine, " +
            "leite, manteiga, natas, nata, natas para bater, queijo, queijo creme, parmesao, mozarela, requeijao, mascarpone, " +
            "iogurte, ovo, gema, clara, creme fraiche, margarina",
        Aisle.BAKERY to "bread, baguette, roll, bun, pita, tortilla, wrap, croissant, puff pastry, shortcrust pastry, pastry, " +
            "pao, paes, baguete, carcaca, broa, pao de forma, tortilha, massa folhada, massa quebrada, croissant",
        Aisle.MEAT_FISH to "chicken, beef, pork, lamb, veal, turkey, duck, mince, minced meat, sausage, bacon, ham, chorizo, " +
            "salmon, cod, tuna, prawn, shrimp, mussel, clam, squid, octopus, fish, hake, sea bass, sardine, steak, meat, " +
            "frango, galinha, vaca, novilho, porco, borrego, cordeiro, vitela, peru, pato, carne, carne picada, salsicha, " +
            "linguica, bacon, toucinho, presunto, fiambre, chourico, salpicao, alheira, salmao, bacalhau, atum, camarao, " +
            "camaroes, mexilhao, ameijoa, ameijoas, lula, polvo, peixe, pescada, robalo, dourada, sardinha, bife, entrecosto, lombo",
        Aisle.PRODUCE to "onion, spring onion, shallot, garlic, potato, sweet potato, carrot, tomato, cherry tomato, bell pepper, " +
            "red pepper, green pepper, yellow pepper, courgette, zucchini, aubergine, eggplant, cucumber, lettuce, spinach, cabbage, " +
            "broccoli, cauliflower, leek, celery, pumpkin, squash, butternut, mushroom, pea, green bean, corn, avocado, lemon, lime, " +
            "orange, apple, pear, banana, strawberry, raspberry, blueberry, berries, mango, pineapple, grape, peach, fig, ginger, " +
            "parsley, coriander, cilantro, basil, mint, dill, chives, chilli, chili, fruit, vegetable, herbs, salad, rocket, " +
            "cebola, cebolinho, chalota, alho, alho frances, batata, batata doce, cenoura, tomate, tomate cherry, pimento, pimentos, " +
            "pimentao, curgete, courgette, beringela, pepino, alface, espinafres, couve, couve flor, brocolos, aipo, abobora, " +
            "cogumelo, cogumelos, ervilha, ervilhas, feijao verde, milho, abacate, limao, lima, laranja, maca, pera, banana, morango, " +
            "framboesa, mirtilo, frutos vermelhos, manga, ananas, uva, pessego, figo, gengibre, salsa, coentros, manjericao, " +
            "hortela, endro, malagueta, fruta, legumes, rucula, nabo, grelos",
    ).flatMap { (a, list) -> list.split(',').map { a to it.trim() }.filter { it.second.isNotEmpty() } }

    private class Kw(val aisle: Aisle, val words: Int, val rank: Int, val re: Regex)

    private val ranks = KEYWORDS.map { it.first }.distinct()
    private val kws: List<Kw> = KEYWORDS.map { (a, k) ->
        val f = fold(k)
        // whole words, each with an optional plural ending: "cebolas", "tomatoes", "limões" (folded: "limoes" ~ "limao")
        val pat = f.split(' ').joinToString("\\s+") { w -> Regex.escape(w.removeSuffix("ao")) + (if (w.endsWith("ao")) "(?:ao|oes|aes)" else "(?:s|es)?") }
        Kw(a, f.split(' ').size, ranks.indexOf(a), Regex("(?<![a-z])$pat(?![a-z])"))
    }

    /** The aisle of an ingredient line; [Aisle.OTHER] when nothing matches. */
    fun aisle(text: String): Aisle {
        // after the amount and unit, so "1 c. de chá de canela" is not tea
        val t = fold(parse(text).rest).replace('-', ' ')
        return kws.filter { it.re.containsMatchIn(t) }
            .minWithOrNull(compareByDescending<Kw> { it.words }.thenBy { it.rank })?.aisle ?: Aisle.OTHER
    }

    // ---- amounts ----

    /** A unit: what it adds up as ("g", "ml", or its own name for spoons, cloves…) and how many of those one is. */
    private class Unit(val base: String, val factor: Double)

    private val UNITS: List<Pair<String, Unit>> = listOf(
        "g" to Unit("g", 1.0), "gr" to Unit("g", 1.0), "grs" to Unit("g", 1.0), "grama" to Unit("g", 1.0), "gramas" to Unit("g", 1.0),
        "gram" to Unit("g", 1.0), "grams" to Unit("g", 1.0), "kg" to Unit("g", 1000.0), "kilo" to Unit("g", 1000.0),
        "kilos" to Unit("g", 1000.0), "quilo" to Unit("g", 1000.0), "quilos" to Unit("g", 1000.0),
        "ml" to Unit("ml", 1.0), "cl" to Unit("ml", 10.0), "dl" to Unit("ml", 100.0), "l" to Unit("ml", 1000.0),
        "litro" to Unit("ml", 1000.0), "litros" to Unit("ml", 1000.0), "litre" to Unit("ml", 1000.0), "litres" to Unit("ml", 1000.0),
        "liter" to Unit("ml", 1000.0), "liters" to Unit("ml", 1000.0),
        "c. de sopa" to Unit("tbsp", 1.0), "colher de sopa" to Unit("tbsp", 1.0), "colheres de sopa" to Unit("tbsp", 1.0),
        "tbsp" to Unit("tbsp", 1.0), "tablespoon" to Unit("tbsp", 1.0), "tablespoons" to Unit("tbsp", 1.0),
        "c. de cha" to Unit("tsp", 1.0), "colher de cha" to Unit("tsp", 1.0), "colheres de cha" to Unit("tsp", 1.0),
        "c. de sobremesa" to Unit("dsp", 1.0), "colher de sobremesa" to Unit("dsp", 1.0), "colheres de sobremesa" to Unit("dsp", 1.0),
        "tsp" to Unit("tsp", 1.0), "teaspoon" to Unit("tsp", 1.0), "teaspoons" to Unit("tsp", 1.0),
        "cup" to Unit("cup", 1.0), "cups" to Unit("cup", 1.0), "chavena" to Unit("cup", 1.0), "chavenas" to Unit("cup", 1.0),
        "pinch" to Unit("pinch", 1.0), "pinches" to Unit("pinch", 1.0), "pitada" to Unit("pinch", 1.0), "pitadas" to Unit("pinch", 1.0),
        "clove" to Unit("clove", 1.0), "cloves" to Unit("clove", 1.0), "dente" to Unit("clove", 1.0), "dentes" to Unit("clove", 1.0),
        "can" to Unit("can", 1.0), "cans" to Unit("can", 1.0), "tin" to Unit("can", 1.0), "tins" to Unit("can", 1.0),
        "lata" to Unit("can", 1.0), "latas" to Unit("can", 1.0),
    ).sortedByDescending { it.first.length }

    private const val NUM = """(?:\d+[.,]\d+|\d+\s?[½¼¾⅓⅔]|\d+/\d+|\d+|[½¼¾⅓⅔])"""
    private val LEAD = Regex("""^\s*($NUM)(\s*[-–]\s*$NUM)?\s*""")

    /**
     * One ingredient line taken apart: the amount in its unit's base ("g", "ml", "tbsp"…, "" for a count), [unitText]
     * as written, and [rest], the text after the amount and unit (" de farinha (tipo 405)"). [key] names the ingredient
     * for adding up, or null when the line can't be added to another (a range, "2-3 tomatoes").
     */
    data class Parsed(val value: Double?, val base: String, val unitText: String, val rest: String, val key: String?)

    fun parse(text: String): Parsed {
        val m = LEAD.find(text) ?: return Parsed(null, "", "", text, nameKey(text))
        if (m.groupValues[2].isNotEmpty()) return Parsed(null, "", "", text, null)
        val n = number(m.groupValues[1])
        val after = text.substring(m.range.last + 1)
        val f = fold(after)
        for ((name, u) in UNITS) {
            if (!f.startsWith(name)) continue
            var end = name.length
            if (end < f.length && f[end].isLetter()) continue   // "gemas" is not "g"
            if (end < f.length && f[end] == '.') end++
            val rest = after.substring(end)
            return Parsed(n * u.factor, u.base, after.substring(0, end), rest, nameKey(rest))
        }
        return Parsed(n, "", "", after.let { if (it.isNotEmpty() && !it[0].isWhitespace()) " $it" else it }, nameKey(after))
    }

    private val FILLER = setOf("de", "do", "da", "dos", "das", "of", "the", "a", "an", "large", "medium", "small", "big", "grande", "grandes",
        "medio", "media", "medios", "medias", "pequeno", "pequena", "pequenos", "pequenas", "fresh", "fresco", "fresca", "frescos", "frescas")
    private val NOT_NAME = Regex("""\(.*?\)|\bq\.?\s?b\.?|\bto taste\b|\ba gosto\b|\bas needed\b""")

    /** "Cebolas (200 g), picadas" and "1 cebola média" both → "cebola". */
    private fun nameKey(s: String): String? {
        val core = fold(s).replace(NOT_NAME, " ").split(',', ';', ':').first().replace('-', ' ')
        val words = core.split(Regex("[^a-z]+")).filter { it.isNotEmpty() && it !in FILLER }.map(::stem)
        return words.joinToString(" ").ifEmpty { null }
    }

    /** Singular, roughly, so "tomatoes"/"tomato" and "limões"/"limão" meet; only used to compare names. */
    private fun stem(w: String): String = when {
        w.endsWith("oes") || w.endsWith("aes") -> w.dropLast(3) + "o"
        w.endsWith("ao") -> w.dropLast(2) + "o"
        w.endsWith("ies") && w.length > 4 -> w.dropLast(3) + "y"
        Regex("(ch|sh|ss|x|z|r)es$").containsMatchIn(w) && w.length > 4 -> w.dropLast(2)
        w.endsWith("s") && !w.endsWith("ss") && w.length > 3 -> w.dropLast(1)
        else -> w
    }

    private fun number(t: String): Double {
        val s = t.replace(" ", "")
        val frac = when (s.last()) { '½' -> 0.5; '¼' -> 0.25; '¾' -> 0.75; '⅓' -> 1 / 3.0; '⅔' -> 2 / 3.0; else -> null }
        val whole = if (frac != null) s.dropLast(1) else s
        return (frac ?: 0.0) + when {
            whole.isEmpty() -> 0.0
            '/' in whole -> whole.split('/').let { it[0].toDouble() / it[1].toDouble().coerceAtLeast(1.0) }
            else -> whole.replace(',', '.').toDouble()
        }
    }

    // ---- merging ----

    /** One line of the list as shown: [sources] are the indexes of the original lines it stands for. */
    data class Line(val text: String, val aisle: Aisle, val sources: List<Int>)

    /**
     * The lines with the same ingredient and the same kind of unit added up (g with kg, ml with l, spoons with spoons),
     * in the order they first appear. A line on its own keeps its text. [comma]: write decimals with a comma (pt).
     */
    fun merge(texts: List<String>, comma: Boolean): List<Line> {
        val parsed = texts.map(::parse)
        val groups = LinkedHashMap<String, MutableList<Int>>()
        parsed.forEachIndexed { i, p ->
            val k = p.key?.let { "$it|${if (p.value == null) "-" else p.base}" } ?: "#$i"
            groups.getOrPut(k) { mutableListOf() } += i
        }
        return groups.values.map { idx ->
            val text = if (idx.size == 1) texts[idx[0]] else combined(idx.map { parsed[it] }, texts[idx[0]], comma)
            Line(text, aisle(text), idx)
        }
    }

    private fun combined(ps: List<Parsed>, first: String, comma: Boolean): String {
        if (ps[0].value == null) return first   // "Sal q.b." twice is still salt
        val total = ps.sumOf { it.value ?: 0.0 }
        // the wording of a line that already counts more than one, so "1 cebola" + "2 cebolas" reads "3 cebolas"
        val model = ps.firstOrNull { (it.value ?: 0.0) > 1 && total > 1 } ?: ps[0]
        val rest = model.rest.replace(Regex("""\s*\([^)]*\d[^)]*\)"""), "")   // "(100 g)" belonged to one recipe's amount
        val base = ps[0].base
        val amount = when (base) {
            "g" -> if (total >= 1000) "${fmt(total / 1000, comma)} kg" else "${total.roundToInt()} g"
            "ml" -> if (total >= 1000) "${fmt(total / 1000, comma)} l" else "${total.roundToInt()} ml"
            "" -> fmt(total, comma)
            else -> "${fmt(total, comma)} ${model.unitText.trim()}"
        }
        return amount + rest
    }

    private fun fmt(v: Double, comma: Boolean): String {
        val r = (v * 100).roundToInt() / 100.0
        if (abs(r - r.roundToInt()) < 1e-9) return r.roundToInt().toString()
        val s = r.toString().trimEnd('0')
        return if (comma) s.replace('.', ',') else s
    }

    /** Lower case without accents, one character for one, so positions match the original text. */
    private fun fold(s: String): String = buildString(s.length) {
        for (c in s) append(Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull()?.lowercaseChar() ?: c)
    }
}
