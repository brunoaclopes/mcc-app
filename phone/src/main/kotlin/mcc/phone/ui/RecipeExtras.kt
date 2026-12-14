@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package mcc.phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import mcc.app.ReadyBy
import mcc.app.RecipeNotes
import mcc.app.i18n.L
import mcc.app.recipeKey
import mcc.app.ui.Icon
import mcc.phone.P
import mcc.phone.PhoneApp
import mcc.phone.ReadyByAlarm
import mcc.recipe.Recipe

/**
 * Under the photo of a recipe: "Ready by…" (when to start, with a reminder on this phone) and the "How was it?" note.
 * Notes and reminders stay on the phone: the machine keeps its own, as it does favourites.
 */
@Composable
fun PlanAndNote(r: Recipe) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val prefs = PhoneApp.app.prefs
    // the preferences are not observable: a counter re-reads them after a change here
    var version by remember { mutableIntStateOf(0) }
    val now = System.currentTimeMillis()
    val plan = remember(version, r.id) { prefs.readyBy?.takeIf { recipeKey(it.recipeId) == recipeKey(r.id) && it.readyAt > now } }
    val note = remember(version, r.id) { prefs.notes.get(r.id) }
    val minutes = remember(r) { ReadyBy.minutes(r) }
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val clock = { t: Long -> ReadyByAlarm.clock(ctx, t) }

    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (minutes != null) ActionPill(Icon.CLOCK, plan?.let { L.s.readyByLine(clock(it.startAt), clock(it.readyAt)) } ?: L.s.readyBy, plan != null) { picking = true }
            if (note == null) ActionPill(Icon.STAR, L.s.noteAdd, false) { editing = true }
        }
        if (note != null) Column(
            Modifier.fillMaxWidth().clip(smooth(20.dp)).background(Mc.amber.copy(alpha = 0.12f)).border(1.dp, Mc.amber.copy(alpha = 0.4f), smooth(20.dp))
                .clickable { editing = true }.padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L.s.noteYours(L.s.noteDate(note.at)).uppercase(L.s.locale), style = MaterialTheme.typography.labelMedium, color = Mc.amber, modifier = Modifier.weight(1f))
                Text(L.s.noteEdit, style = MaterialTheme.typography.labelLarge, color = Mc.text2)
            }
            if (note.chips.isNotEmpty()) Text(note.chips.joinToString(" · ") { L.s.noteChip(it) }, style = MaterialTheme.typography.titleSmall, color = Mc.text,
                modifier = Modifier.padding(top = 6.dp))
            if (note.text.isNotBlank()) Text(note.text, style = MaterialTheme.typography.bodyMedium, color = Mc.text2, modifier = Modifier.padding(top = 4.dp))
        }
    }

    if (picking && minutes != null) ReadyByDialog(r, minutes, plan, onDismiss = { picking = false }) { msg -> picking = false; version++; ui.say(msg) }
    if (editing) NoteDialog(r, note, onDismiss = { editing = false }) { msg -> editing = false; version++; ui.say(msg) }
}

@Composable
private fun ActionPill(icon: Icon, text: String, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(smooth(14.dp)).background(if (active) Mc.amber.copy(alpha = 0.16f) else Mc.surface.copy(alpha = 0.9f))
            .border(1.dp, if (active) Mc.amber else Mc.stroke, smooth(14.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        McIcon(icon, if (active) Mc.amber else Mc.text2, 16.dp); Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (active) Mc.amber else Mc.text)
    }
}

/** Pick when to eat (the next half hour the recipe can make, at first); shows when to start, and sets the reminder. */
@Composable
private fun ReadyByDialog(r: Recipe, minutes: Int, plan: ReadyBy.Plan?, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val ctx = LocalContext.current
    val start = remember { plan?.readyAt ?: ReadyBy.defaultTarget(System.currentTimeMillis(), minutes) }
    val cal = remember { java.util.Calendar.getInstance().apply { timeInMillis = start } }
    val state = rememberTimePickerState(cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE),
        is24Hour = android.text.format.DateFormat.is24HourFormat(ctx))
    val now = System.currentTimeMillis()
    val target = ReadyBy.nextAt(state.hour, state.minute, now)
    val startAt = ReadyBy.startAt(target, minutes)
    val late = startAt < now
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { McIcon(Icon.CLOCK, Mc.amber, 26.dp) },
        title = { Text(L.s.readyBy.trimEnd('…')) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(L.s.readyByBody(L.s.minutesShort(minutes)), style = MaterialTheme.typography.bodyMedium, color = Mc.text2, modifier = Modifier.padding(bottom = 12.dp))
                TimePicker(state)
                Text(if (late) L.s.readyByLate(ReadyByAlarm.clock(ctx, now + minutes * 60_000L)) else L.s.readyByStart(ReadyByAlarm.clock(ctx, startAt)),
                    style = MaterialTheme.typography.titleMedium, color = if (late) Mc.amber else Mc.text)
            }
        },
        confirmButton = {
            TextButton(enabled = !late, onClick = {
                ReadyByAlarm.set(ctx, ReadyBy.Plan(r.id, r.title, startAt, target))
                val allowed = ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                onDone(if (allowed) L.s.readyBySet(r.title, ReadyByAlarm.clock(ctx, startAt)) else P.s.readyByNoNotif)
            }) { Text(L.s.readyByRemind) }
        },
        dismissButton = {
            Row {
                if (plan != null) TextButton(onClick = { ReadyByAlarm.cancel(ctx); onDone(L.s.readyByCancelled) }) { Text(L.s.readyByCancel, color = Mc.danger) }
                TextButton(onClick = onDismiss) { Text(L.s.cancel) }
            }
        },
    )
}

/** "How was it?": quick verdicts and a line of text, saved on this phone. */
@Composable
private fun NoteDialog(r: Recipe, old: RecipeNotes.Note?, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val notes = PhoneApp.app.prefs.notes
    var chips by remember { mutableStateOf(old?.chips.orEmpty()) }
    var text by remember { mutableStateOf(old?.text.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { McIcon(Icon.STAR, Mc.amber, 26.dp) },
        title = { Text(L.s.noteTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(L.s.noteBody, style = MaterialTheme.typography.bodyMedium, color = Mc.text2)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RecipeNotes.Chip.values().forEach { c ->
                        FilterChip(selected = c in chips, onClick = { chips = if (c in chips) chips - c else chips + c }, label = { Text(L.s.noteChip(c)) },
                            shape = smooth(12.dp), colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Mc.amber, selectedLabelColor = Mc.onAccent))
                    }
                }
                OutlinedTextField(text, { text = it.take(RecipeNotes.MAX_TEXT) }, placeholder = { Text(L.s.noteHint) }, minLines = 2, modifier = Modifier.fillMaxWidth(),
                    shape = smooth(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Mc.amber))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = RecipeNotes.Note(RecipeNotes.Chip.values().filter { it in chips }.toSet(), text.trim(), System.currentTimeMillis())
                notes.put(r.id, n)
                onDone(if (n.isEmpty) L.s.noteDeleted else L.s.noteSaved)
            }) { Text(L.s.noteSave) }
        },
        dismissButton = {
            Row {
                if (old != null) TextButton(onClick = { notes.delete(r.id); onDone(L.s.noteDeleted) }) { Text(L.s.noteDelete, color = Mc.danger) }
                TextButton(onClick = onDismiss) { Text(L.s.cancel) }
            }
        },
    )
}
