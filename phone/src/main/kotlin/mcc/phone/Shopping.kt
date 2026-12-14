package mcc.phone

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import mcc.recipe.Groceries

/** Shopping list built from recipe ingredients, kept on the phone. */
class Shopping(private val prefs: PhonePrefs) {
    @Serializable data class Item(val text: String, val recipe: String? = null, val checked: Boolean = false)

    private val json = Json { ignoreUnknownKeys = true }
    private val ser = ListSerializer(Item.serializer())
    private val _items = MutableStateFlow(runCatching { json.decodeFromString(ser, prefs.shopping) }.getOrDefault(emptyList()))
    val items: StateFlow<List<Item>> = _items

    private fun save(l: List<Item>) { _items.value = l; prefs.shopping = json.encodeToString(ser, l) }

    /** Adds what is not on the list yet (same text from the same recipe); returns how many were added. */
    fun add(texts: List<String>, recipe: String): Int {
        val cur = _items.value
        val new = texts.filter { t -> cur.none { it.text == t && it.recipe == recipe } }.map { Item(it, recipe) }
        if (new.isNotEmpty()) save(cur + new)
        return new.size
    }

    fun toggle(i: Item) = save(_items.value.map { if (it == i) it.copy(checked = !it.checked) else it })
    /** Ticks or unticks all of [l] (one merged line of the list stands for several items). */
    fun setChecked(l: List<Item>, checked: Boolean) = save(_items.value.map { if (it in l) it.copy(checked = checked) else it })
    /** Removes [l]; returns them with their places, for [putBack]. */
    fun remove(l: List<Item>): List<IndexedValue<Item>> {
        val gone = _items.value.withIndex().filter { it.value in l }
        save(_items.value - l.toSet())
        return gone
    }
    /** Removes the bought items; returns them with their places, for [putBack]. */
    fun clearChecked(): List<IndexedValue<Item>> {
        val gone = _items.value.withIndex().filter { it.value.checked }
        save(_items.value.filterNot { it.checked })
        return gone
    }
    /** Undo of [remove] and [clearChecked]: the items go back where they were (items added since stay). */
    fun putBack(gone: List<IndexedValue<Item>>) {
        val l = _items.value.toMutableList()
        gone.sortedBy { it.index }.forEach { (at, item) -> if (item !in l) l.add(at.coerceAtMost(l.size), item) }
        save(l)
    }

    /** One line as shown: the same ingredient from several recipes added up ([Groceries.merge]). */
    data class Line(val text: String, val aisle: Groceries.Aisle, val items: List<Item>) {
        val checked get() = items.all { it.checked }
        val recipes get() = items.mapNotNull { it.recipe }.distinct()
    }

    companion object {
        /** [items] by aisle, in shop order; [comma] writes added-up decimals with a comma (pt). */
        fun byAisle(items: List<Item>, comma: Boolean): Map<Groceries.Aisle, List<Line>> =
            Groceries.merge(items.map { it.text }, comma).map { l -> Line(l.text, l.aisle, l.sources.map { items[it] }) }
                .groupBy { it.aisle }.toSortedMap()
    }

    fun asText(title: String, comma: Boolean, aisleName: (Groceries.Aisle) -> String): String = buildString {
        append(title).append('\n')
        byAisle(_items.value.filterNot { it.checked }, comma).forEach { (a, l) ->
            append('\n').append(aisleName(a)).append('\n')
            l.forEach { append("• ").append(it.text).append('\n') }
        }
    }
}
