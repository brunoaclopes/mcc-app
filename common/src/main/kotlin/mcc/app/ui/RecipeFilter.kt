package mcc.app.ui

import mcc.recipe.RecipeIndex

/**
 * The recipes to show, each one once, in the recipe language [prefer]. A mcc-recipe/2 entry has every language it has
 * in one entry ([RecipeIndex.Entry.inLanguage]); older repositories have one entry per language (ids ending -pt / -en),
 * and the one in [prefer] wins, else the English one. A recipe without [prefer] still shows, in English (or the
 * language it has), rather than disappearing.
 */
fun RecipeIndex.visible(prefer: String): List<RecipeIndex.Entry> = recipes.visible(prefer)

fun List<RecipeIndex.Entry>.visible(prefer: String): List<RecipeIndex.Entry> {
    fun rank(e: RecipeIndex.Entry) = when { prefer in e.availableLanguages -> 2; "en" in e.availableLanguages -> 1; else -> 0 }
    val seen = HashMap<String, Int>()
    val out = ArrayList<RecipeIndex.Entry>()
    for (e in this) {
        val key = mcc.app.recipeKey(e.id)
        val i = seen[key]
        if (i == null) { seen[key] = out.size; out.add(e) }
        else if (rank(e) > rank(out[i])) out[i] = e
    }
    return out.map { it.inLanguage(prefer) }
}

/**
 * One name per category: the online recipes split some that the recipe repository keeps together
 * ("Vegano" and "Vegetariano" are "Vegetariano e vegano"; "One-Pot" and "All-in-One" are "One-Pot / All-in-One").
 */
fun canonicalTag(tag: String): String = TAG_ALIASES[tag] ?: tag

private val TAG_ALIASES = mapOf(
    "Vegano" to "Vegetariano e vegano", "Vegetariano" to "Vegetariano e vegano",
    "Vegan" to "Vegetarian & Vegan", "Vegetarian" to "Vegetarian & Vegan",
    "One-Pot" to "One-Pot / All-in-One", "All-in-One" to "One-Pot / All-in-One",
)
