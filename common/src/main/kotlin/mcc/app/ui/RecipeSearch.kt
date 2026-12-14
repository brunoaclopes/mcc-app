package mcc.app.ui

import java.text.Normalizer

/**
 * The recipe search of both apps: forgiving about accents, case and small typos, since people type on a greasy
 * touch screen with one finger ("bacalau" finds Bacalhau, "chocolat" finds Chocolate).
 *
 * The query is split at commas into terms that must all match ("frango, arroz" = recipes with both). Every word of
 * a term must match a word of the title, a category or an ingredient: the same word, the start of one (still
 * typing), or, for words of 4 letters or more, one or two letters off. Results rank exact over start over typo, and
 * the title over the categories over the ingredients.
 */
object RecipeSearch {
    private val marks = Regex("\\p{M}+")
    private val splitter = Regex("[^\\p{L}\\p{N}]+")

    /** Lower case, no accents: "Açúcar" -> "acucar". Locale-free, so it folds the same whatever the UI language. */
    fun fold(s: String): String = marks.replace(Normalizer.normalize(s.lowercase(java.util.Locale.ROOT), Normalizer.Form.NFD), "")

    /** The distinct folded words of a text (letters and digits; everything else separates). */
    fun words(s: String): List<String> = splitter.split(fold(s)).filter { it.isNotEmpty() }.distinct()

    /** A parsed query: terms of words. Parse once per search, not per recipe. */
    class Query(text: String) {
        val terms: List<List<String>> = text.split(',').mapNotNull { t ->
            val w = words(t)
            // "sopa de tomate": short words ("de", "a", "of") would match nearly every recipe through its ingredients,
            // so they only count when the term has nothing else
            w.filter { it.length > 2 }.ifEmpty { w }.ifEmpty { null }
        }
        val isEmpty get() = terms.isEmpty()
    }

    /** What a recipe is searched by, worked out once per recipe. Ingredients can come later (read in the background). */
    class Doc(title: String, tags: Collection<String>, ingredients: String? = null) {
        val title = words(title)
        val tags = tags.flatMap { words(it) }.distinct()
        val ingredients = ingredients?.let { words(it) } ?: emptyList()
    }

    // a word's best match: level (3 exact, 2 start, 1 typo) * 10 + field (3 title, 2 category, 1 ingredient)
    private const val EXACT = 3; private const val PREFIX = 2; private const val FUZZY = 1

    /** 0 when the recipe does not match, else higher for a better match. */
    fun score(q: Query, d: Doc, ingredients: List<String> = d.ingredients): Int {
        if (q.isEmpty) return 1
        var total = 0
        for (term in q.terms) for (w in term) {
            val best = maxOf(best(w, d.title) * 10 + 3, best(w, d.tags) * 10 + 2, best(w, ingredients) * 10 + 1)
            if (best < 10) return 0
            total += best
        }
        return total
    }

    /** Matching recipes, best first; equal scores keep the list's order. */
    fun <T> rank(q: Query, items: List<T>, score: (T) -> Int): List<T> {
        if (q.isEmpty) return items
        return items.map { it to score(it) }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    }

    private fun best(q: String, words: List<String>): Int {
        var best = 0
        for (w in words) {
            val m = match(q, w)
            if (m > best) { best = m; if (m == EXACT) break }
        }
        return best
    }

    /** How a query word matches one word of the recipe: [EXACT], [PREFIX], [FUZZY] or 0. */
    fun match(q: String, w: String): Int {
        if (w == q) return EXACT
        if (w.startsWith(q)) return PREFIX
        val max = allowedTypos(q.length)
        if (max == 0) return 0
        if (kotlin.math.abs(w.length - q.length) <= max && distance(q, w, max) <= max) return FUZZY
        // still typing a long word, with a typo: "chocolta" for "chocolate"
        if (q.length >= 6 && w.length > q.length && distance(q, w.substring(0, q.length), max) <= max) return FUZZY
        return 0
    }

    /** Typos forgiven: none in short words (too many words are one letter apart), one up to 7 letters, then two. */
    fun allowedTypos(len: Int) = when { len < 4 -> 0; len < 8 -> 1; else -> 2 }

    /**
     * Damerau-Levenshtein distance (optimal string alignment: a swap of two neighbours counts as one), stopping early
     * once every path is over [max]: then any value above [max] is returned.
     */
    fun distance(a: String, b: String, max: Int = Int.MAX_VALUE): Int {
        val n = a.length; val m = b.length
        if (n == 0) return m
        if (m == 0) return n
        var prev2 = IntArray(m + 1)
        var prev = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > max) return max + 1
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return prev[m]
    }
}
