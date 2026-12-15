package mcc.recipe

import kotlin.math.roundToInt

/**
 * The automatic soup: any mix of vegetables, worked out from their weight. The cook just puts the vegetables in: that
 * step measures them ([Step.Weigh.measure]), and when it ends the runner asks [measured] for the same recipe worked out
 * for that weight (water, cooking time, portions). It is an ordinary recipe, so it runs through the same runner and
 * machine limits as any other, and a heated step that is not boiling yet when its time ends keeps going until it is.
 */
object Soup {
    /** How long the vegetables take: courgette, leek, spinach, tomato... / a mix / potato, carrot, pumpkin, turnip. */
    enum class Kind { TENDER, MIXED, FIRM }

    /** 0 = chunky (not blended), 1 = rustic, 2 = smooth, 3 = velvety. */
    const val BLEND_MAX = 3

    const val MIN_VEG = 300
    const val MAX_VEG = 1200
    /** What the steps are drafted for before the vegetables are weighed. */
    private const val DRAFT_VEG = 600
    /** Most the bowl should hold with a boiling soup. */
    const val MAX_TOTAL = 2000
    /** Onion base: onion, garlic and olive oil. */
    private const val BASE_GRAMS = 140
    /** Olive oil for sautéing the vegetables when there is no onion base (which brings its own). */
    private const val SAUTE_OIL = 20
    /** Sautéing the vegetables, in seconds. */
    private const val SAUTE_SECONDS = 300

    /** [vegGrams]: null until the vegetables are weighed. */
    /** [saute]: the vegetables are sautéed in olive oil before the water goes in. */
    data class Options(val vegGrams: Int? = null, val kind: Kind = Kind.MIXED, val blend: Int = 2, val onionBase: Boolean = true,
                       val saute: Boolean = false)

    private fun extras(o: Options) = (if (o.onionBase) BASE_GRAMS else 0) + (if (o.saute && !o.onionBase) SAUTE_OIL else 0)

    data class Plan(val vegGrams: Int, val waterGrams: Int, val cookSeconds: Int, val portions: Int)

    /** Water, cooking time and portions for [o]. */
    fun plan(o: Options): Plan {
        val veg = (o.vegGrams ?: DRAFT_VEG).coerceIn(MIN_VEG, MAX_VEG)
        val extras = extras(o)
        // blended soups are thick with about as much water as vegetables; a chunky soup is more of a broth
        val ratio = if (o.blend > 0) 1.0 else 1.4
        // to the nearest 50 g, but never over what the bowl holds (rounded down then)
        val water = minOf((veg * ratio / 50).roundToInt() * 50, (MAX_TOTAL - veg - extras) / 50 * 50)
        val total = veg + water + extras
        // minutes at the boil
        val simmer = when (o.kind) { Kind.TENDER -> 12.0; Kind.MIXED -> 20.0; Kind.FIRM -> 25.0 }
        // chopped by the machine first (soups to be blended) cooks faster than pieces cut by hand
        val cut = if (o.blend > 0) 0.85 else 1.0
        // The step's time includes coming to the boil, which is most of it for a full bowl: from tap water (~15 °C) at
        // about 850 W in the water, 4.18 J/g·K × 85 K / 850 W ≈ 0.42 s per gram (1.7 kg ≈ 12 min). The first version
        // only counted a minute per 250 g over 1 kg, and the vegetables came out hard.
        val heatUp = total * 0.42 / 60
        val minutes = (simmer * cut + heatUp).coerceIn(15.0, 45.0)
        return Plan(veg, water, (minutes * 60).roundToInt() / 30 * 30, maxOf(1, (total / 300.0).roundToInt()))
    }

    fun blendSegments(level: Int): List<Segment> = when (level.coerceIn(1, BLEND_MAX)) {
        // longer than the first version, which left a "smooth" soup with bits in it
        1 -> listOf(Segment(10, 4), Segment(20, 6), Segment(20, 7))
        2 -> listOf(Segment(10, 4), Segment(10, 6), Segment(20, 8), Segment(60, 10))
        else -> listOf(Segment(10, 4), Segment(10, 6), Segment(10, 8), Segment(120, 10))
    }

    private const val REF = "soup:"

    fun isSoup(r: Recipe) = r.source?.kind == "program" && r.source.ref?.startsWith(REF) == true

    /** The same soup worked out for [grams] of vegetables (null if [r] isn't one, or [grams] is out of range). */
    fun measured(r: Recipe, grams: Int): Recipe? {
        if (!isSoup(r) || grams !in MIN_VEG..MAX_VEG) return null
        val parts = r.source!!.ref!!.removePrefix(REF).split(':')
        val kind = runCatching { Kind.valueOf(parts[0]) }.getOrNull() ?: return null
        val o = Options(grams, kind, parts.getOrNull(1)?.toIntOrNull() ?: 2, parts.getOrNull(2) != "0", parts.getOrNull(3) == "1")
        return recipe(o, r.language ?: "pt")
    }

    /** The soup in [lang] (one recipe with its texts in every language of the programs, [Programs.LANGUAGES]). */
    fun recipe(o: Options, lang: String): Recipe = MultiRecipe.of(Programs.LANGUAGES.map { build(o, it) }).inLanguage(lang)

    private fun build(o: Options, lang: String): Recipe {
        fun t(en: String, pt: String) = if (lang == "pt") pt else en
        val p = plan(o)
        val weighed = o.vegGrams != null
        val blended = o.blend > 0
        val steps = ArrayList<Step>()
        val ingredients = ArrayList<String>()
        if (o.onionBase) {
            ingredients += t("1 onion (100 g), halved", "1 cebola (100 g) em metades")
            ingredients += t("2 garlic cloves", "2 dentes de alho")
            ingredients += t("30 g olive oil", "30 g de azeite")
            steps += Step.Instruction(t("Put the onion and garlic in the empty bowl and close the lid.", "Coloque a cebola e o alho no copo vazio e feche a tampa."))
            steps += Step.Machine(t("Chop.", "Picar."), Mode.RUN, listOf(Segment(5, 5)))
            steps += Step.Weigh(t("Scrape down the sides with the spatula and add the olive oil.", "Raspe as paredes com a espátula e junte o azeite."), 30)
            steps += Step.Machine(t("Soften the onion (the blade turns now and then).", "Refogar a cebola (a lâmina roda de vez em quando)."), Mode.ROAST, listOf(Segment(240, 0, 120)))
        }
        if (weighed) {
            ingredients += t("${p.vegGrams} g vegetables, peeled", "${p.vegGrams} g de legumes descascados")
            ingredients += t("${p.waterGrams} g water", "${p.waterGrams} g de água")
        } else {
            ingredients += t("Vegetables, peeled: as many as you like (300 g to 1.2 kg)", "Legumes descascados: os que quiser (300 g a 1,2 kg)")
            ingredients += t("Water: worked out from the vegetables", "Água: calculada a partir dos legumes")
        }
        ingredients += t("Salt (about 1 tsp per litre) and olive oil to serve", "Sal (cerca de 1 c. chá por litro) e azeite para servir")
        val weigh = t(" Then tap Next: the machine weighs them and works out the water and the time.",
            " Depois toque em Seguinte: a máquina pesa-os e calcula a água e o tempo.")
        if (blended) {
            steps += Step.Weigh(t("Add the vegetables in rough pieces (about 4 cm), as many as you like.", "Junte os legumes em pedaços grosseiros (cerca de 4 cm), os que quiser.") + weigh, MAX_VEG, measure = true)
            steps += Step.Machine(t("Chop the vegetables, so they cook faster.", "Picar os legumes, para cozerem mais depressa."), Mode.RUN, listOf(Segment(6, 5)))
        } else {
            steps += Step.Weigh(t("Add the vegetables cut into small cubes (1 to 2 cm), the firm ones the smallest, as many as you like.",
                "Junte os legumes cortados em cubos pequenos (1 a 2 cm), os mais rijos mais pequenos, os que quiser.") + weigh, MAX_VEG, measure = true)
        }
        if (o.saute) {
            if (!o.onionBase) {
                ingredients += t("$SAUTE_OIL g olive oil", "$SAUTE_OIL g de azeite")
                steps += Step.Weigh(t("Add the olive oil.", "Junte o azeite."), SAUTE_OIL)
            }
            steps += Step.Machine(t("Sauté the vegetables (the blade turns now and then).", "Refogar os legumes (a lâmina roda de vez em quando)."),
                Mode.ROAST, listOf(Segment(SAUTE_SECONDS, 0, 120)))
        }
        steps += Step.Weigh(t("Add the water and the salt.", "Junte a água e o sal."), p.waterGrams)
        // chunky: reverse at speed 1, the blunt side of the blade stirs without cutting the pieces
        steps += Step.Machine(t("Cook the soup.", "Cozer a sopa."), Mode.RUN, listOf(Segment(p.cookSeconds, 1, 100, reverse = !blended)))
        if (blended) {
            steps += Step.Instruction(t("Put the measuring cup in the lid: the soup is hot.", "Coloque o copo medidor na tampa: a sopa está quente."))
            steps += Step.Machine(t("Blend, speeding up gradually.", "Triturar, aumentando a velocidade aos poucos."), Mode.RUN, blendSegments(o.blend))
        }
        steps += Step.Instruction(t("Taste, adjust the salt and serve with a drizzle of olive oil.", "Prove, rectifique o sal e sirva com um fio de azeite."))
        val total = p.vegGrams + p.waterGrams + extras(o)
        return Recipe(
            format = Recipe.FORMAT, id = "program-soup", title = t("Vegetable soup", "Sopa de legumes"), language = lang,
            image = Programs.ASSET + "reheat.jpg", // the bundled vegetable-soup photo (credits in THIRD-PARTY.md)
            servings = if (weighed) t("${p.portions} portions", "${p.portions} doses") else null,
            totalMinutes = (p.cookSeconds / 60) + (if (o.onionBase) 6 else 0) + (if (o.saute) SAUTE_SECONDS / 60 + 1 else 0) + 6,
            tags = listOf(if (lang == "pt") Programs.TAG_PT else Programs.TAG_EN),
            source = Source(kind = "program", ref = REF + "${o.kind}:${o.blend}:${if (o.onionBase) 1 else 0}:${if (o.saute) 1 else 0}"),
            ingredients = listOf(IngredientGroup(items = ingredients.map { Ingredient(it) })), steps = steps,
            notes = listOf(if (weighed) t("Worked out for $total g in the bowl. If the vegetables are still firm, cook 5 more minutes at 100 °C, speed 1, in Manual.",
                "Calculada para $total g no copo. Se os legumes ainda estiverem rijos, coza mais 5 minutos a 100 °C, velocidade 1, no Manual.")
                else t("The water and the cooking time are worked out from the weight of the vegetables when you add them.",
                "A água e o tempo de cozedura são calculados a partir do peso dos legumes quando os juntar.")),
        )
    }
}
