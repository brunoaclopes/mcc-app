package mcc.recipe.online

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.net.URLEncoder

/**
 * Self-hosted recipe managers (Mealie, Tandoor): their API's JSON shapes and export files, read into a plain recipe.
 * They have no machine settings, so a recipe from them is imported like a web page: [Mapped.asSchemaOrg] is the
 * schema.org Recipe the AI import reads, and the result goes through the same parsing and machine limits
 * (`AiClient`, `RecipeFit`). The HTTP calls live in the phone app.
 */
object RecipeManagers {
    enum class Kind(val label: String) { MEALIE("Mealie"), TANDOOR("Tandoor") }

    /** One search result: [ref] is what [detailUrl] takes (Mealie's slug, Tandoor's id). */
    data class Summary(val ref: String, val name: String, val description: String?)

    /** A recipe as the manager has it; [ingredients] are (group heading, lines). */
    data class Mapped(
        val title: String, val description: String? = null, val servings: String? = null, val time: String? = null,
        val ingredients: List<Pair<String?, List<String>>> = emptyList(), val steps: List<String> = emptyList(),
        val notes: List<String> = emptyList(), val tags: List<String> = emptyList(), val url: String? = null,
    ) {
        /** The recipe as schema.org JSON-LD, the way a recipe web page gives it to the AI import. */
        fun asSchemaOrg(): String = "Recipe data from a recipe manager (schema.org):\n" + buildJsonObject {
            put("@context", "https://schema.org"); put("@type", "Recipe"); put("name", title)
            description?.let { put("description", it) }
            servings?.let { put("recipeYield", it) }
            time?.let { put("totalTime", it) }
            // schema.org has no ingredient groups: a heading goes in as its own line
            putJsonArray("recipeIngredient") { ingredients.forEach { (g, l) -> g?.let { add("$it:") }; l.forEach { add(it) } } }
            putJsonArray("recipeInstructions") { steps.forEach { s -> addJsonObject { put("@type", "HowToStep"); put("text", s) } } }
            if (tags.isNotEmpty()) put("keywords", tags.joinToString(", "))
            if (notes.isNotEmpty()) put("comment", notes.joinToString("\n"))
            url?.let { put("url", it) }
        }.toString()
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private fun enc(s: String) = URLEncoder.encode(s.trim(), "UTF-8")
    private fun base(url: String) = url.trim().trimEnd('/')

    fun searchUrl(kind: Kind, server: String, query: String): String = when (kind) {
        Kind.MEALIE -> "${base(server)}/api/recipes?search=${enc(query)}&page=1&perPage=50"
        Kind.TANDOOR -> "${base(server)}/api/recipe/?query=${enc(query)}&page=1&page_size=50"
    }

    fun detailUrl(kind: Kind, server: String, ref: String): String = when (kind) {
        Kind.MEALIE -> "${base(server)}/api/recipes/${enc(ref)}"
        Kind.TANDOOR -> "${base(server)}/api/recipe/${enc(ref)}/"
    }

    /** Both send the token as a bearer token (Tandoor's API tokens and Mealie's long-lived tokens). */
    fun headers(token: String) = mapOf("Authorization" to "Bearer ${token.trim()}", "Accept" to "application/json")

    fun parseList(kind: Kind, text: String): List<Summary> {
        val root = json.parseToJsonElement(text)
        val list = (root as? JsonArray) ?: (root as? JsonObject)?.let { it[if (kind == Kind.MEALIE) "items" else "results"] as? JsonArray } ?: return emptyList()
        return list.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val ref = str(o, if (kind == Kind.MEALIE) "slug" else "id") ?: return@mapNotNull null
            Summary(ref, str(o, "name") ?: ref, str(o, "description"))
        }
    }

    /** A recipe from either API, an export file's recipe JSON, or plain schema.org; null when it is none of these. */
    fun parseRecipe(text: String): Mapped? = runCatching { recipe(json.parseToJsonElement(text)) }.getOrNull()

    /** Every recipe in a JSON file (one recipe, a list of them, or a JSON-LD @graph). */
    fun parseFile(text: String): List<Mapped> {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
        val all = when (root) {
            is JsonArray -> root.toList()
            is JsonObject -> (root["@graph"] as? JsonArray)?.toList() ?: listOf(root)
            else -> emptyList()
        }
        return all.mapNotNull { runCatching { recipe(it) }.getOrNull() }
    }

    private fun recipe(e: JsonElement): Mapped? {
        val o = e as? JsonObject ?: return null
        val name = str(o, "name")?.takeIf { it.isNotBlank() } ?: return null
        return when {
            o["steps"] is JsonArray -> tandoor(o, name)
            o["recipeIngredient"] != null || o["recipeInstructions"] != null -> mealie(o, name)
            else -> null
        }
    }

    // ---- Mealie (and plain schema.org, which Mealie's own fields follow) ----

    private fun mealie(o: JsonObject, name: String): Mapped {
        val groups = mutableListOf<Pair<String?, MutableList<String>>>()
        fun into(g: String?) = groups.lastOrNull()?.takeIf { g == null || it.first == g } ?: (g to mutableListOf<String>()).also { groups += it }
        (o["recipeIngredient"] as? JsonArray)?.forEach { i ->
            when (i) {
                is JsonPrimitive -> into(null).second += i.content.trim()
                is JsonObject -> {
                    val title = str(i, "title")?.takeIf { it.isNotBlank() }
                    val line = mealieLine(i)
                    val g = into(title)
                    if (line.isNotBlank()) g.second += line
                }
                else -> {}
            }
        }
        val steps = (o["recipeInstructions"] as? JsonArray)?.mapNotNull { s ->
            when (s) {
                is JsonPrimitive -> s.content
                is JsonObject -> listOfNotNull(str(s, "title")?.takeIf { it.isNotBlank() }, str(s, "text")).joinToString(": ")
                else -> null
            }?.trim()?.takeIf { it.isNotEmpty() }
        } ?: (o["recipeInstructions"] as? JsonPrimitive)?.content?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val servings = str(o, "recipeYield")?.takeIf { it.isNotBlank() }
            ?: (o["recipeServings"] as? JsonPrimitive)?.content?.toDoubleOrNull()?.takeIf { it > 0 }?.let { num(it) }
        return Mapped(
            title = name, description = str(o, "description")?.takeIf { it.isNotBlank() }, servings = servings,
            time = listOf("totalTime", "performTime", "cookTime").firstNotNullOfOrNull { str(o, it)?.takeIf { t -> t.isNotBlank() } },
            ingredients = groups.filter { it.second.isNotEmpty() },
            steps = steps,
            notes = (o["notes"] as? JsonArray)?.mapNotNull { n -> (n as? JsonObject)?.let { listOfNotNull(str(it, "title"), str(it, "text")).filter { s -> s.isNotBlank() }.joinToString(": ") } }
                ?.filter { it.isNotBlank() }.orEmpty(),
            tags = names(o["tags"]) + names(o["recipeCategory"]) + names(o["keywords"]),
            url = (str(o, "orgURL") ?: str(o, "url"))?.takeIf { it.startsWith("http") },
        )
    }

    /** Mealie keeps both: a parsed line (quantity, unit, food, note) and, for recipes it couldn't parse, the text in note. */
    private fun mealieLine(i: JsonObject): String {
        str(i, "display")?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        val food = (i["food"] as? JsonObject)?.let { str(it, "name") }
        val note = str(i, "note")?.takeIf { it.isNotBlank() }
        if (food == null) return note ?: str(i, "originalText").orEmpty()
        val qty = (i["quantity"] as? JsonPrimitive)?.content?.toDoubleOrNull()?.takeIf { it > 0 }
        val unit = (i["unit"] as? JsonObject)?.let { str(it, "name") }
        return listOfNotNull(qty?.let { num(it) }, unit, food).joinToString(" ") + (note?.let { ", $it" } ?: "")
    }

    // ---- Tandoor (API and export recipe.json): ingredients belong to steps ----

    private fun tandoor(o: JsonObject, name: String): Mapped {
        val groups = mutableListOf<Pair<String?, MutableList<String>>>()
        val steps = mutableListOf<String>()
        (o["steps"] as JsonArray).forEach { s ->
            val st = s as? JsonObject ?: return@forEach
            var current: Pair<String?, MutableList<String>>? = null
            (st["ingredients"] as? JsonArray)?.forEach { ie ->
                val i = ie as? JsonObject ?: return@forEach
                if (bool(i, "is_header")) {
                    val heading = str(i, "note")?.takeIf { it.isNotBlank() } ?: (i["food"] as? JsonObject)?.let { str(it, "name") }
                    current = Pair(heading, mutableListOf<String>()).also { groups += it }
                    return@forEach
                }
                val line = tandoorLine(i).takeIf { it.isNotBlank() } ?: return@forEach
                val g = current ?: (groups.lastOrNull()?.takeIf { it.first == null } ?: (null to mutableListOf<String>()).also { groups += it })
                g.second += line
            }
            val text = listOfNotNull(str(st, "name")?.takeIf { it.isNotBlank() }, str(st, "instruction")?.trim()?.takeIf { it.isNotEmpty() }).joinToString(": ")
            if (text.isNotBlank()) steps += text
        }
        val minutes = listOf("working_time", "waiting_time").sumOf { (o[it] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0 }
        val servings = (o["servings"] as? JsonPrimitive)?.content?.toDoubleOrNull()?.takeIf { it > 0 }?.let { num(it) }
        return Mapped(
            title = name, description = str(o, "description")?.takeIf { it.isNotBlank() },
            servings = servings?.let { s -> listOfNotNull(s, str(o, "servings_text")?.takeIf { it.isNotBlank() }).joinToString(" ") },
            time = if (minutes > 0) "PT${minutes}M" else null,
            ingredients = groups.filter { it.second.isNotEmpty() },
            steps = steps,
            tags = names(o["keywords"]),
            url = str(o, "source_url")?.takeIf { it.startsWith("http") },
        )
    }

    private fun tandoorLine(i: JsonObject): String {
        val food = (i["food"] as? JsonObject)?.let { str(it, "name") }
        val note = str(i, "note")?.takeIf { it.isNotBlank() }
        if (food == null) return note ?: str(i, "original_text").orEmpty()
        val amount = if (bool(i, "no_amount")) null else (i["amount"] as? JsonPrimitive)?.content?.toDoubleOrNull()?.takeIf { it > 0 }
        val unit = (i["unit"] as? JsonObject)?.let { str(it, "name") }
        return listOfNotNull(amount?.let { num(it) }, unit?.takeIf { amount != null }, food).joinToString(" ") + (note?.let { ", $it" } ?: "")
    }

    // ---- helpers ----

    private fun str(o: JsonObject, k: String): String? = (o[k] as? JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content
    private fun bool(o: JsonObject, k: String) = (o[k] as? JsonPrimitive)?.content == "true"
    private fun names(e: JsonElement?): List<String> = when (e) {
        is JsonArray -> e.mapNotNull { (it as? JsonObject)?.let { o -> str(o, "name") ?: str(o, "label") } ?: (it as? JsonPrimitive)?.content }
        is JsonPrimitive -> e.content.split(',').map { it.trim() }
        else -> emptyList()
    }.filter { it.isNotBlank() }

    /** 2.0 → "2", 0.5 → "0.5" */
    private fun num(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else ((v * 100).toLong() / 100.0).toString()
}
