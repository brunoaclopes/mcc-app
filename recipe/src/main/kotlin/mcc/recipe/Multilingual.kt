package mcc.recipe

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A text of a mcc-recipe/2 file in several languages: `{"en": "Chop.", "pt": "Picar."}`. A plain string in a file is
 * the same in every language ([ANY]).
 */
data class LText(val texts: Map<String, String>) {
    /** The text in [lang], else in English, else in any language there is. */
    fun pick(lang: String): String = texts[lang] ?: texts[ANY] ?: texts[ENGLISH] ?: texts.values.firstOrNull() ?: ""
    fun has(lang: String) = lang in texts || ANY in texts

    companion object {
        const val ENGLISH = "en"
        /** A plain string: no language of its own. */
        const val ANY = ""

        fun of(en: String, pt: String) = LText(mapOf(ENGLISH to en, "pt" to pt))

        /** A string or a {"lang": "text"} object of a recipe file; null for anything else. */
        fun of(e: JsonElement?): LText? = when {
            e is JsonPrimitive && e.isString -> LText(mapOf(ANY to e.content))
            e is JsonObject && e.values.all { it is JsonPrimitive && it.isString } ->
                LText(e.mapValues { it.value.jsonPrimitive.content })
            else -> null
        }

        /** Of [available], the language to show for [lang]: [lang] itself, else English, else the first one. */
        fun pickLanguage(available: List<String>, lang: String): String? =
            if (lang in available) lang else if (ENGLISH in available) ENGLISH else available.firstOrNull()
    }
}

/**
 * A recipe file with its texts in every language it has (mcc-recipe/2, recipe-repo/FORMAT.md), or a mcc-recipe/1 file
 * (one language). The apps resolve it to one language with [inLanguage], which gives the plain [Recipe] the screens use.
 */
class MultiRecipe private constructor(val json: JsonObject) {
    val id: String = json["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
    /** The languages it has complete texts in. */
    val languages: List<String> = (json["languages"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        ?: listOfNotNull(json["language"]?.let { (it as? JsonPrimitive)?.contentOrNull })

    fun has(lang: String) = lang in languages

    /**
     * The recipe in [lang]: every text in [lang], else in English, else in any language it has. [Recipe.language] is
     * the language picked for it, [Recipe.languages] the ones the file has (so the apps know when it was a fallback).
     */
    fun inLanguage(lang: String): Recipe {
        val picked = LText.pickLanguage(languages, lang) ?: lang
        val m = mapTexts(json) { e -> LText.of(e)?.let { JsonPrimitive(it.pick(lang)) } ?: e }.toMutableMap()
        m["format"] = JsonPrimitive(Recipe.FORMAT)
        m["language"] = JsonPrimitive(picked)
        m["languages"] = JsonArray(languages.map { JsonPrimitive(it) })
        return Recipe.parseOne(JsonObject(m).toString())
    }

    /** Every language it has, resolved. */
    fun all(): List<Recipe> = languages.ifEmpty { listOf(LText.ENGLISH) }.map { inLanguage(it) }

    /**
     * This recipe with [r]'s texts as language [lang] (added, or replacing that language). [r] must be this same recipe
     * in another language: same steps, amounts and settings, else [IllegalArgumentException]. The file is written
     * again from its resolved languages (fields the apps don't know are not kept).
     */
    fun withLanguage(r: Recipe, lang: String = r.language ?: LText.ENGLISH): MultiRecipe =
        of(languages.filter { it != lang }.map { inLanguage(it) } + r.copy(language = lang), id)

    /** Its list entry (as tools/build_index.py writes it), [file] being where it is read from. */
    fun entry(file: String): RecipeIndex.Entry {
        val rs = all()
        val main = rs.firstOrNull { it.language == LText.ENGLISH } ?: rs.first()
        return RecipeIndex.Entry(id, main.title, main.language, main.tags, main.totalMinutes, main.image, file,
            languages = languages, titles = rs.associate { it.language.orEmpty() to it.title },
            tagsByLanguage = rs.associate { it.language.orEmpty() to it.tags })
    }

    /** The file: mcc-recipe/2 (pretty-printed). */
    fun encode(): String = pretty.encodeToString(JsonObject.serializer(), json)

    companion object {
        const val FORMAT = "mcc-recipe/2"
        private val pretty = kotlinx.serialization.json.Json { prettyPrint = true }

        /** Whether [text] is a mcc-recipe/2 file (a quick look; [parse] checks it properly). */
        fun isMulti(text: String) = text.contains(FORMAT)

        /** A mcc-recipe/2 or mcc-recipe/1 file; throws [IllegalArgumentException] when it is not a valid one. */
        fun parse(text: String): MultiRecipe {
            val o = try { Recipe.json.parseToJsonElement(text).jsonObject } catch (e: Exception) {
                throw IllegalArgumentException("not a valid recipe: ${e.message}", e)
            }
            val m = MultiRecipe(o)
            if (o["format"]?.jsonPrimitive?.contentOrNull == FORMAT) {
                require(m.languages.isNotEmpty()) { "${m.id}: languages missing" }
                val bad = texts(o).count { LText.of(it) == null }
                require(bad == 0) { "${m.id}: a text must be a string or {\"<language>\": \"…\"}" }
            }
            m.all() // validates every language
            return m
        }

        /**
         * One file from the same recipe in several languages ([versions], each with its [Recipe.language]): texts
         * become {"lang": "…"} maps, the rest is written once. [id] defaults to the first one's without its -pt/-en
         * ending. Throws [IllegalArgumentException] when the versions differ in anything but their words.
         */
        fun of(versions: List<Recipe>, id: String = baseId(versions.first().id)): MultiRecipe {
            require(versions.isNotEmpty()) { "no recipe" }
            val docs = versions.map { (it.language ?: LText.ENGLISH) to encode(it.copy(id = id, format = Recipe.FORMAT, languages = emptyList())) }
            require(docs.map { it.first }.toSet().size == docs.size) { "$id: a language is there twice" }
            val base = docs.first().second
            for ((lang, o) in docs.drop(1)) {
                require(structure(o) == structure(base)) { "$id: the $lang version differs from the ${docs.first().first} one in more than its words" }
            }
            val texts = docs.map { (lang, o) -> lang to texts(o).iterator() }
            val m = mapTexts(base) { JsonObject(texts.associate { (lang, it) -> lang to it.next() }) }.toMutableMap()
            m["format"] = JsonPrimitive(FORMAT)
            m.remove("language")
            m["languages"] = JsonArray(docs.map { JsonPrimitive(it.first) })
            return MultiRecipe(JsonObject(m))
        }

        /** "sample-hummus-pt" → "sample-hummus": a mcc-recipe/1 id without its language ending. */
        fun baseId(id: String) = id.replace(Regex("-(pt|en)$"), "")

        private fun encode(r: Recipe): JsonObject = Recipe.json.encodeToJsonElement(Recipe.serializer(), r).jsonObject

        /** Whether [a] and [b] are the same recipe but for their words (and id and language): steps, amounts, settings, photo. */
        fun sameStructure(a: Recipe, b: Recipe) = structure(encode(a)) == structure(encode(b))

        /** The texts of a recipe document, in a fixed order (the order [mapTexts] visits them). */
        fun texts(o: JsonObject): List<JsonElement> = ArrayList<JsonElement>().also { out -> mapTexts(o) { out += it; it } }

        /** The document with every text replaced by a marker, and without id, language and format: what must match across languages. */
        fun structure(o: JsonObject): JsonObject =
            JsonObject(mapTexts(o) { JsonPrimitive("·") } - setOf("id", "language", "languages", "format"))

        /**
         * Applies [f] to every human text of a recipe document: title, servings, tags, ingredient group names and
         * items, step texts and notes (absent and null ones are left alone). Everything else (amounts, settings,
         * photo…) is language-free.
         */
        fun mapTexts(o: JsonObject, f: (JsonElement) -> JsonElement): JsonObject {
            fun MutableMap<String, JsonElement>.field(k: String) { val v = this[k]; if (v != null && v !is JsonNull) this[k] = f(v) }
            fun MutableMap<String, JsonElement>.list(k: String) {
                (this[k] as? JsonArray)?.let { a -> this[k] = JsonArray(a.map { if (it is JsonNull) it else f(it) }) }
            }
            fun JsonElement.obj(g: MutableMap<String, JsonElement>.() -> Unit) = if (this is JsonObject) JsonObject(toMutableMap().apply(g)) else this
            val m = o.toMutableMap()
            m.field("title"); m.field("servings"); m.list("tags")
            (m["ingredients"] as? JsonArray)?.let { gs ->
                m["ingredients"] = JsonArray(gs.map { g ->
                    g.obj { field("group"); (this["items"] as? JsonArray)?.let { items -> this["items"] = JsonArray(items.map { it.obj { field("text") } }) } }
                })
            }
            (m["steps"] as? JsonArray)?.let { ss -> m["steps"] = JsonArray(ss.map { it.obj { field("text") } }) }
            m.list("notes")
            return JsonObject(m)
        }
    }
}
