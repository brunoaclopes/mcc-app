package mcc.phone

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import mcc.recipe.Servings
import mcc.recipe.forPeople
import java.time.LocalDate

/** The week's menu: recipes planned for the next [DAYS] days, kept on the phone. Past days drop off by themselves. */
class Menu(private val prefs: PhonePrefs) {
    /** [day] is an ISO date; [people] what the recipe was set to when planned (null: as written). */
    @Serializable data class Entry(val day: String, val id: String, val title: String, val people: Int? = null)

    private val json = Json { ignoreUnknownKeys = true }
    private val ser = ListSerializer(Entry.serializer())
    private val _items = MutableStateFlow(current(runCatching { json.decodeFromString(ser, prefs.menu) }.getOrDefault(emptyList())))
    val items: StateFlow<List<Entry>> = _items

    private fun current(l: List<Entry>): List<Entry> {
        val today = LocalDate.now().toString()
        return l.filter { it.day >= today }.sortedBy { it.day }
    }

    private fun save(l: List<Entry>) { val c = current(l); _items.value = c; prefs.menu = json.encodeToString(ser, c) }

    /** Drops the days that have passed (the app may have been open since yesterday). */
    fun prune() { if (_items.value != current(_items.value)) save(_items.value) }

    fun add(day: LocalDate, id: String, title: String, people: Int?) = save(_items.value + Entry(day.toString(), id, title, people))
    fun remove(e: Entry) = save(_items.value - e)
    fun putBack(e: Entry) = save(_items.value + e)

    /**
     * Puts every planned recipe's ingredients on the shopping list, scaled to the people planned for; a recipe planned
     * twice is added once for everyone. Returns how many lines were added (the list skips what it already has).
     */
    suspend fun addToShopping(shopping: Shopping): Int {
        var added = 0
        _items.value.groupBy { it.id }.forEach { (id, l) ->
            val r = Recipes.byId(id) ?: return@forEach
            val base = Servings.base(r)
            val scaled = if (base != null) r.forPeople(l.sumOf { it.people ?: base.count }) else r
            added += shopping.add(scaled.ingredients.flatMap { g -> g.items.map { it.text } }, scaled.title)
        }
        return added
    }

    companion object {
        const val DAYS = 7
        fun days(): List<LocalDate> = LocalDate.now().let { t -> (0 until DAYS).map { t.plusDays(it.toLong()) } }
    }
}
