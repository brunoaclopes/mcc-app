package mcc.app.ui

import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import mcc.app.ReadyBy
import mcc.app.RecipeNotes
import mcc.recipe.Recipe

/** The "How was it?" notes and the "Ready by…" reminder on the machine: dialogs and the note card of the recipe page. */
object RecipeExtras {
    private val S get() = mcc.app.i18n.L.s

    /** Chips and a line of text for the recipe's note; [onDone] runs after it was saved or deleted. */
    fun editNote(app: AppUi, r: Recipe, onDone: () -> Unit = {}) {
        val c = app.ctx
        val old = app.prefs.notes.get(r.id)
        val picked = LinkedHashSet(old?.chips.orEmpty())
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        fun style(v: TextView, on: Boolean) {
            v.background = if (on) T.gradient(T.AMBER, T.EMBER, 21) else T.pressable(T.glass(21))
            v.setTextColor(if (on) T.ON_ACCENT else T.TEXT)
        }
        // two rows of chips: the card is 640 dp wide and plain Views have no flow layout
        RecipeNotes.Chip.values().toList().chunked(4).forEach { row ->
            val line = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEach { chip ->
                val v = T.text(c, S.noteChip(chip), 15f, T.TEXT, T.bold).apply { gravity = Gravity.CENTER; setPadding(T.dp(14), 0, T.dp(14), 0); maxLines = 1 }
                style(v, chip in picked)
                v.setOnClickListener { if (!picked.add(chip)) picked.remove(chip); style(v, chip in picked); Anim.pop(v) }
                line.addView(v, LinearLayout.LayoutParams(-2, T.dp(44)).apply { rightMargin = T.dp(8) })
            }
            box.addView(line, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = T.dp(8) })
        }
        val text = EditText(c).apply {
            hint = S.noteHint; setHintTextColor(T.TEXT_3); setTextColor(T.TEXT); textSize = 16f; typeface = T.semibold
            background = T.glass(14); setPadding(T.dp(14), T.dp(10), T.dp(14), T.dp(10)); maxLines = 3
            filters = arrayOf(android.text.InputFilter.LengthFilter(RecipeNotes.MAX_TEXT))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText(old?.text.orEmpty())
        }
        box.addView(text, LinearLayout.LayoutParams(-1, -2).apply { topMargin = T.dp(4) })
        val delete = old?.let { S.noteDelete to { app.prefs.notes.delete(r.id); app.notify(S.noteDeleted, Notice.OK); onDone() } }
        app.form(S.noteTitle, S.noteBody, box, S.noteSave, high = true, extra = delete) {
            val n = RecipeNotes.Note(picked, text.text.toString().trim(), System.currentTimeMillis())
            app.prefs.notes.put(r.id, n)
            app.notify(if (n.isEmpty) S.noteDeleted else S.noteSaved, Notice.OK)
            onDone()
        }
    }

    /** The recipe's note for the recipe page (tap to edit), or null when it has none. */
    fun noteCard(app: AppUi, r: Recipe, onChange: () -> Unit): View? {
        val n = app.prefs.notes.get(r.id) ?: return null
        val c = app.ctx
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; setPadding(T.dp(14), T.dp(12), T.dp(14), T.dp(12))
            background = T.pressable(T.round(T.withAlpha(T.AMBER, 0x1C), 16, T.withAlpha(T.AMBER, 0x66), 1))
            setOnClickListener { editNote(app, r, onChange) }
        }
        val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(T.text(c, S.noteYours(S.noteDate(n.at)).uppercase(S.locale), 12.5f, T.AMBER, T.heavy).apply { letterSpacing = 0.08f }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(T.text(c, S.noteEdit, 13f, T.TEXT_2, T.bold))
        card.addView(head)
        if (n.chips.isNotEmpty()) card.addView(T.text(c, n.chips.joinToString(" · ") { S.noteChip(it) }, 16f, T.TEXT, T.bold).apply { setPadding(0, T.dp(6), 0, 0) })
        if (n.text.isNotBlank()) card.addView(T.text(c, n.text, 15f, T.TEXT_2, T.regular).apply { setPadding(0, T.dp(4), 0, 0); setLineSpacing(0f, 1.15f) })
        T.press(card)
        return card
    }

    fun clock(at: Long) = ReadyBy.clock(at, S.locale, ReadyBy.uses24h(S.locale))

    /**
     * "Ready by…": a time to eat (15 minutes a press, from the next half hour the recipe can make), the start time
     * under it, and a reminder on Home at the start time. [onDone] runs once a reminder was set or cancelled.
     */
    fun readyBy(app: AppUi, r: Recipe, onDone: () -> Unit = {}) {
        val minutes = ReadyBy.minutes(r) ?: return
        val c = app.ctx
        val now = System.currentTimeMillis()
        val current = app.prefs.readyBy?.takeIf { mcc.app.recipeKey(it.recipeId) == mcc.app.recipeKey(r.id) && it.readyAt > now }
        var target = current?.readyAt ?: ReadyBy.defaultTarget(now, minutes)
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val big = GradientText(c, T.AMBER, T.EMBER).apply { textSize = 48f; typeface = T.heavy; fontFeatureSettings = "tnum"; includeFontPadding = false; gravity = Gravity.CENTER }
        val start = T.text(c, "", 18f, T.TEXT, T.bold).apply { gravity = Gravity.CENTER; setPadding(0, T.dp(10), 0, 0) }
        fun show() {
            big.text = clock(target)
            val at = ReadyBy.startAt(target, minutes)
            if (at < System.currentTimeMillis()) { start.text = S.readyByLate(clock(System.currentTimeMillis() + minutes * 60_000L)); start.setTextColor(T.AMBER) }
            else { start.text = S.readyByStart(clock(at)); start.setTextColor(T.TEXT) }
        }
        fun step(sign: String, d: Int) = FrameLayout(c).apply {
            background = T.pressable(T.round(T.ink(0x1A), 28))
            addView(T.text(c, sign, 28f, T.TEXT, T.heavy).apply { gravity = Gravity.CENTER; includeFontPadding = false }, FrameLayout.LayoutParams(-1, -1))
            setOnClickListener {
                // never earlier than the recipe can make it from now
                target = maxOf(target + d * 60_000L, ReadyBy.defaultTarget(System.currentTimeMillis(), minutes) - 30 * 60_000L)
                show()
            }
            T.press(this)
        }
        row.addView(step("−", -15), LinearLayout.LayoutParams(T.dp(56), T.dp(56)))
        row.addView(big, LinearLayout.LayoutParams(T.dp(240), -2))
        row.addView(step("+", 15), LinearLayout.LayoutParams(T.dp(56), T.dp(56)))
        box.addView(row)
        box.addView(start)
        show()
        val cancel = current?.let { S.readyByCancel to { app.prefs.readyBy = null; app.notify(S.readyByCancelled); onDone() } }
        app.form(S.readyBy.trimEnd('…'), S.readyByBody(S.minutesShort(minutes)), box, S.readyByRemind, extra = cancel) {
            val at = ReadyBy.startAt(target, minutes)
            app.prefs.readyBy = ReadyBy.Plan(r.id, r.title, maxOf(at, System.currentTimeMillis()), target)
            app.notify(S.readyBySet(r.title, clock(at)), Notice.OK)
            onDone()
        }
    }
}
