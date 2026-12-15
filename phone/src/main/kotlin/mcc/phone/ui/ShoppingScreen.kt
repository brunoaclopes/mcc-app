@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package mcc.phone.ui

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import mcc.app.i18n.L
import mcc.app.ui.visible
import mcc.app.ui.Icon
import mcc.phone.Menu
import mcc.phone.P
import mcc.phone.PhoneApp
import mcc.phone.Recipes
import mcc.phone.Shopping
import mcc.recipe.Groceries
import java.time.LocalDate
import java.time.format.TextStyle

/** The Shopping tab: the list by aisle, and the week's menu that fills it. */
@Composable
fun ShoppingScreen(modifier: Modifier, onOpenRecipe: (String) -> Unit) {
    var menu by rememberSaveable { mutableStateOf(false) }
    val S = P.s
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to S.segList, true to S.segMenu).forEach { (m, label) ->
                    FilterChip(selected = menu == m, onClick = { menu = m }, label = { Text(label) },
                        leadingIcon = { McIcon(if (m) Icon.CLOCK else Icon.LIST, if (menu == m) Mc.onAccent else Mc.text2, 16.dp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Mc.amber, selectedLabelColor = Mc.onAccent))
                }
            }
        }
        if (menu) menuItems(onOpenRecipe) else listItems()
    }
}

private fun LazyListScope.listItems() {
    item(key = "list") { ShoppingList() }
}

/** Kept as one composable inside the column: the merged lines change as a whole when anything is ticked or added. */
@Composable
private fun ShoppingList() {
    val shop = PhoneApp.app.shopping
    val items by shop.items.collectAsState()
    val ctx = LocalContext.current
    val ui = LocalUi.current
    val haptic = rememberHaptic()
    val S = P.s
    val comma = L.s.recipeLanguage == "pt"
    val done = items.count { it.checked }
    val aisles = androidx.compose.runtime.remember(items, comma) { Shopping.byAisle(items, comma) }
    var collapsed by rememberSaveable { mutableStateOf(setOf<String>()) }
    fun undoable(text: String, gone: List<IndexedValue<Shopping.Item>>) = ui.scope.launch {
        ui.snackbar.currentSnackbarData?.dismiss()
        if (ui.snackbar.showSnackbar(text, S.undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) shop.putBack(gone)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(S.listTitle, style = MaterialTheme.typography.headlineMedium, color = Mc.text, modifier = Modifier.weight(1f))
            if (done > 0) TextButton(onClick = {
                haptic(false)
                val gone = shop.clearChecked()
                undoable(S.clearedN(gone.size), gone)
            }) { Text(S.clearChecked, color = Mc.teal) }
            if (items.isNotEmpty()) TextButton(onClick = {
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, shop.asText(S.listTitle, comma) { S.aisle(it) }), S.share))
            }) { Text(S.share, color = Mc.amber) }
        }
        if (items.isNotEmpty()) {
            Text(S.bought(done, items.size), style = MaterialTheme.typography.bodyMedium, color = Mc.text2)
            Spacer(Modifier.height(2.dp))
            LinearWavyProgressIndicator(progress = { done / items.size.toFloat() }, color = Mc.teal, trackColor = Mc.surface3,
                modifier = Modifier.fillMaxWidth().height(10.dp))
        } else Empty(Icon.LIST, S.listEmpty)
        aisles.forEach { (aisle, lines) ->
            val open = aisle.name !in collapsed
            AisleHeader(aisle, lines, open) { collapsed = if (open) collapsed + aisle.name else collapsed - aisle.name }
            if (open) lines.forEach { line ->
                androidx.compose.runtime.key(aisle.name, line.text, line.items.size) {
                    LineRow(line, onToggle = { haptic(!line.checked); shop.setChecked(line.items, !line.checked) }) {
                        undoable(S.removed(line.text), shop.remove(line.items))
                    }
                }
            }
        }
    }
}

@Composable
private fun AisleHeader(aisle: Groceries.Aisle, lines: List<Shopping.Line>, open: Boolean, onClick: () -> Unit) {
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "chevron")
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(smooth(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        McIcon(Icon.NEXT, Mc.text2, 16.dp, 2.4f, Modifier.rotate(turn))
        Spacer(Modifier.width(8.dp))
        Text(P.s.aisle(aisle), style = MaterialTheme.typography.titleSmall, color = Mc.text, modifier = Modifier.weight(1f))
        Text(P.s.bought(lines.count { it.checked }, lines.size), style = MaterialTheme.typography.bodySmall, color = Mc.text2)
    }
}

@Composable
private fun LineRow(line: Shopping.Line, onToggle: () -> Unit, onRemove: () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(state, enableDismissFromStartToEnd = false, onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) onRemove() },
        backgroundContent = {
            Box(Modifier.fillMaxSize().clip(smooth(18.dp)).background(Mc.danger).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterEnd) {
                McIcon(Icon.TRASH, androidx.compose.ui.graphics.Color.White, 22.dp)
            }
        }) {
        val checked = line.checked
        val box by animateColorAsState(if (checked) Mc.teal else Mc.surface3, label = "check")
        Row(
            Modifier.fillMaxWidth().clip(smooth(18.dp)).background(Mc.surface.copy(alpha = if (checked) 0.6f else 0.95f)).clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(26.dp).clip(smooth(8.dp)).background(box), contentAlignment = Alignment.Center) {
                if (checked) McIcon(Icon.CHECK, Mc.onAccent, 16.dp, 2.8f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(line.text, style = MaterialTheme.typography.bodyLarge, color = if (checked) Mc.text3 else Mc.text,
                    textDecoration = if (checked) TextDecoration.LineThrough else null)
                // which recipes it is for: an added-up line can stand for several
                line.recipes.takeIf { it.isNotEmpty() }?.let {
                    Text(it.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Mc.text3, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Empty(icon: Icon, text: String) {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(110.dp).clip(smooth(36.dp)).background(Mc.surface), contentAlignment = Alignment.Center) {
            McIcon(icon, Mc.amber, 52.dp, 1.6f)
        }
        Spacer(Modifier.size(16.dp))
        Text(text, color = Mc.text2, style = MaterialTheme.typography.bodyLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** "Today", "Tomorrow", then "Wednesday 16". */
fun dayLabel(d: LocalDate): String {
    val today = LocalDate.now()
    return when (d) {
        today -> P.s.today
        today.plusDays(1) -> P.s.tomorrow
        else -> d.dayOfWeek.getDisplayName(TextStyle.FULL, L.s.locale).replaceFirstChar { it.titlecase(L.s.locale) } + " ${d.dayOfMonth}"
    }
}

private fun LazyListScope.menuItems(onOpenRecipe: (String) -> Unit) {
    item(key = "menu") { WeekMenu(onOpenRecipe) }
}

@Composable
private fun WeekMenu(onOpenRecipe: (String) -> Unit) {
    val app = PhoneApp.app
    val entries by app.menu.items.collectAsState()
    val index = Recipes.state.collectAsState().value.index.let { androidx.compose.runtime.remember(it) { it.visible(L.s.recipeLanguage) } }
    val ui = LocalUi.current
    val haptic = rememberHaptic()
    val S = P.s
    LaunchedEffect(Unit) { app.menu.prune() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(S.menuTitle, style = MaterialTheme.typography.headlineMedium, color = Mc.text)
        if (entries.isEmpty()) Text(S.menuEmpty, style = MaterialTheme.typography.bodyMedium, color = Mc.text2)
        else Button(onClick = {
            haptic(true)
            ui.scope.launch { ui.say(S.addedToList(app.menu.addToShopping(app.shopping))) }
        }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = smooth(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Mc.ember, contentColor = Mc.onAccent)) { Text(S.weekToList) }
        Menu.days().forEach { day ->
            val planned = entries.filter { it.day == day.toString() }
            Text(dayLabel(day), style = MaterialTheme.typography.titleSmall, color = if (planned.isEmpty()) Mc.text2 else Mc.text,
                modifier = Modifier.padding(top = 10.dp))
            if (planned.isEmpty()) Text(S.menuDayEmpty, style = MaterialTheme.typography.bodySmall, color = Mc.text3)
            planned.forEach { m ->
                val e = index.firstOrNull { it.id == m.id } ?: index.firstOrNull { mcc.app.recipeKey(it.id) == mcc.app.recipeKey(m.id) }
                Row(Modifier.fillMaxWidth().clip(smooth(18.dp)).background(Mc.surface.copy(alpha = 0.95f)).clickable { onOpenRecipe(m.id) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (e != null) Cover(e.id, e.title, e.tags, e.image, 160, Modifier.size(44.dp).clip(smooth(12.dp)))
                    else Box(Modifier.size(44.dp).clip(smooth(12.dp)).background(Mc.surface3), contentAlignment = Alignment.Center) { McIcon(Icon.BOOK, Mc.text3, 20.dp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.title, style = MaterialTheme.typography.bodyLarge, color = Mc.text)
                        m.people?.let { Text(S.servings("$it"), style = MaterialTheme.typography.bodySmall, color = Mc.text2) }
                    }
                    IconButton(onClick = {
                        haptic(false)
                        app.menu.remove(m)
                        ui.scope.launch {
                            ui.snackbar.currentSnackbarData?.dismiss()
                            if (ui.snackbar.showSnackbar(S.removed(m.title), S.undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed)
                                app.menu.putBack(m)
                        }
                    }) { McIcon(Icon.CLOSE, Mc.text2, 18.dp, 2.4f) }
                }
            }
        }
    }
}
