package mcc.app.ui

import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import mcc.app.MachineService
import mcc.app.i18n.L
import mcc.recipe.RecipeRunner
import mcc.recipe.Step

/**
 * Full-screen running view: appears whenever the motor or heater runs, with countdown digits that can be
 * read from across the kitchen, plus Pause (recipes) and a large STOP. It can be minimised for this run.
 * Beside the digits, fixed −1 min / −30 s and +30 s / +1 min presets change the time while it runs (the motor keeps
 * going), like a microwave's "+30 s"; turning the knob does the same in 30 s steps.
 */
class RunOverlay(private val app: AppUi) {
    private val c = app.ctx
    private val S get() = L.s
    val view: FrameLayout = FrameLayout(c).apply { visibility = View.GONE; isClickable = true }
    private val digits: GradientText
    private val mode: TextView
    private val detail: TextView
    private val bar: View
    private val barTrack: FrameLayout
    private val pauseBtn: HoldButton
    private val minusCol: LinearLayout
    private val plusCol: LinearLayout
    private val presets = ArrayList<Pair<HoldButton, Long>>()
    /** What a preset just changed, floating above the digits and fading. */
    private val pop: TextView
    private var burstMillis = 0L
    private var burstUntil = 0L
    private var minimisedForRun = false
    private var wasRunning = false
    private var shown = false

    init {
        view.background = BackdropSlice(view)
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(T.dp(30), T.dp(10), T.dp(30), T.dp(20)) }
        val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        mode = T.text(c, "", 22f, T.TEXT, T.heavy)
        top.addView(mode, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(HoldButton(c).apply { label = ""; icon = Icon.DOWN; holdMillis = 0; style(T.SURFACE_3, T.SURFACE_3); onConfirm = { minimise() } },
            LinearLayout.LayoutParams(T.dp(64), T.dp(56)))
        col.addView(top, LinearLayout.LayoutParams(-1, -2))
        digits = GradientText(c, T.TEXT, T.TEAL).apply { textSize = 150f; typeface = T.heavy; fontFeatureSettings = "tnum"; includeFontPadding = false; gravity = Gravity.CENTER }
        // the presets sit on the side they point to: less time on the left, more on the right, the bigger step outside
        val middle = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun preset(millis: Long) = HoldButton(c).apply {
            label = S.timeDelta((millis / 1000).toInt()); icon = null; holdMillis = 0; style(T.SURFACE_3, T.SURFACE_3)
            contentDescription = if (millis > 0) S.moreTime else S.lessTime
            onConfirm = { nudge(millis, this) }
        }.also { presets += it to millis }
        fun column(outer: Long, inner: Long) = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(preset(inner), LinearLayout.LayoutParams(T.dp(132), T.dp(64)))
            addView(preset(outer), LinearLayout.LayoutParams(T.dp(132), T.dp(64)).apply { topMargin = T.dp(14) })
        }
        minusCol = column(-60_000, -30_000)
        plusCol = column(60_000, 30_000)
        middle.addView(minusCol)
        val face = FrameLayout(c)
        face.addView(digits, FrameLayout.LayoutParams(-1, -1))
        pop = T.text(c, "", 26f, T.AMBER, T.heavy).apply { alpha = 0f; fontFeatureSettings = "tnum"; gravity = Gravity.CENTER }
        face.addView(pop, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = T.dp(4) })
        middle.addView(face, LinearLayout.LayoutParams(0, -1, 1f))
        middle.addView(plusCol)
        col.addView(middle, LinearLayout.LayoutParams(-1, 0, 1f))
        detail = T.text(c, "", 20f, T.TEXT_2, T.bold).apply { gravity = Gravity.CENTER }
        col.addView(detail, LinearLayout.LayoutParams(-1, -2))
        barTrack = FrameLayout(c).apply { background = T.round(T.ink(0x24), 6) }
        bar = View(c).apply { background = T.gradient(T.TEAL, T.TEAL_DEEP, 6, android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT); pivotX = 0f }
        barTrack.addView(bar, FrameLayout.LayoutParams(-1, -1))
        col.addView(barTrack, LinearLayout.LayoutParams(-1, T.dp(12)).apply { setMargins(T.dp(40), T.dp(18), T.dp(40), T.dp(22)) })
        val buttons = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        pauseBtn = HoldButton(c).apply { label = S.pause; icon = Icon.PAUSE; holdMillis = 0; style(T.SURFACE_3, T.SURFACE_3); onConfirm = { app.service?.recipePause() } }
        buttons.addView(pauseBtn, LinearLayout.LayoutParams(T.dp(220), T.dp(72)).apply { rightMargin = T.dp(16) })
        buttons.addView(HoldButton(c).apply { label = S.stop; icon = Icon.STOP; holdMillis = 0; style(T.DANGER, T.DANGER_DEEP); onConfirm = { app.service?.stop() } },
            LinearLayout.LayoutParams(T.dp(320), T.dp(72)))
        col.addView(buttons)
        view.addView(col, FrameLayout.LayoutParams(-1, -1))
    }

    fun isShown() = shown

    /** Knob over the running view: 30 s a detent. */
    fun onKnob(keyCode: Int) { if (plusCol.visibility == View.VISIBLE) nudge(if (keyCode == 136) 30_000 else -30_000, null) }

    private fun nudge(millis: Long, from: HoldButton?) {
        val s = app.service ?: return
        val before = leftNow() ?: return
        val result = s.adjustRunTime(millis)
        val changed = (leftNow() ?: before) - before
        if (changed != 0L) { app.play(mcc.app.Sounds.Cue.KNOB); showChange(changed) }
        when (result) {
            RecipeRunner.Retime.AT_MAX -> { (from ?: presets.first { it.second == 60_000L }.first).let { Anim.shake(it) }; app.notify(S.stepTimeMax, Notice.WARN) }
            RecipeRunner.Retime.AT_MIN -> { (from ?: presets.first { it.second == -60_000L }.first).let { Anim.shake(it) }
                app.notify(S.stepTimeMin((RecipeRunner.MIN_STEP_MILLIS / 1000).toInt()), Notice.WARN) }
            else -> {}
        }
        render()
    }

    /** Time left of what runs: the recipe step as a whole, or the manual run. */
    private fun leftNow(): Long? {
        val rs = MachineService.runnerState
        return if (rs?.phase == RecipeRunner.Phase.RUNNING) rs.remainingMillis else MachineService.snapshot?.takeIf { it.running }?.remainingMillis
    }

    /** Presses close together add up ("+2 min" after four +30 s). */
    private fun showChange(millis: Long) {
        val now = android.os.SystemClock.elapsedRealtime()
        // rounded to whole seconds: the clock runs on between the two readings
        val m = Math.round(millis / 1000.0) * 1000
        burstMillis = if (now < burstUntil && (burstMillis > 0) == (m > 0)) burstMillis + m else m
        burstUntil = now + 1200
        if (burstMillis == 0L) return
        pop.text = S.timeDelta((burstMillis / 1000).toInt())
        pop.setTextColor(if (burstMillis > 0) T.AMBER else T.TEAL)
        pop.animate().cancel()
        pop.alpha = 1f; pop.translationY = T.dpf(6f)
        pop.animate().translationY(0f).setDuration(160).withEndAction {
            pop.animate().alpha(0f).translationY(-T.dpf(14f)).setStartDelay(700).setDuration(500).start()
        }.start()
    }

    fun minimise() { minimisedForRun = true; hide() }

    /** Shows the running view again after [minimise] (tap on the status pill). */
    fun restore() { minimisedForRun = false; render() }

    private fun show() {
        if (shown) return
        shown = true
        // shown again while still fading out: carry on from where it is instead of jumping back to transparent
        if (view.visibility != View.VISIBLE) { view.alpha = 0f; view.translationY = T.dpf(40f) }
        view.visibility = View.VISIBLE
        view.animate().alpha(1f).translationY(0f).setDuration(280).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun hide() {
        if (!shown) return
        shown = false
        view.animate().alpha(0f).translationY(T.dpf(30f)).setDuration(220).withEndAction { view.visibility = View.GONE }.start()
    }

    fun render() {
        val s = MachineService.snapshot
        val running = s?.running == true
        if (running && !wasRunning) minimisedForRun = false
        wasRunning = running
        // turbo is held from the Manual screen: covering the button would hide what the finger is doing
        if (!running || minimisedForRun || s?.request?.mode == mcc.machine.RunMode.TURBO) { hide(); return }
        show()
        val req = s!!.request ?: return
        val rs = MachineService.runnerState
        val step = rs?.step as? Step.Machine
        val hot = req.temperatureC > 0
        val left = if (rs?.phase == RecipeRunner.Phase.RUNNING && rs.remainingMillis != null) rs.remainingMillis!! else s.remainingMillis
        val watch = if (req.open && rs?.phase != RecipeRunner.Phase.RUNNING) MachineService.stopwatchMillis(s) else null
        val text = if (watch != null) fmtElapsed(watch) else fmtClock(left)
        digits.textSize = if (text.length > 5) 108f else 150f // hours: keep it on one line between the presets
        digits.put(text)
        digits.colors(T.TEXT, if (hot) T.AMBER else T.TEAL)
        mode.put(if (step != null) S.modeName(step.mode, step.segments.maxOf { it.tempC }, step.segments[0].speed, step.segments.size > 1) + " · " + (app.service?.recipe?.title ?: "")
            else S.running)
        val f = s.lastFrame
        detail.put(buildString {
            append(S.speedN(req.speedLevel))
            if (req.reverse) append(" · ").append(S.reverse.lowercase())
            if (hot) append(" · ").append(S.heatingTo(req.temperatureC).lowercase())
            if (f != null && f.temperatureStepC > 0) append(" · ").append(S.bowlTemp(f.temperatureStepC))
            rs?.heatingTo?.let { append(" · ").append(S.waitingForHeat(it)) }
            if (watch != null) append(" · ").append(S.stopwatch.lowercase(S.locale))
        })
        val total = if (step != null) rs.totalMillis ?: mcc.recipe.MachinePlan.expand(step).sumOf { it.durationMillis }
            else MachineService.resumedTotalMillis ?: req.durationMillis
        // presets only where there is a set time to change: not a stopwatch run, not while heating on past the time
        val adjustable = watch == null && rs?.heatingTo == null && !req.open
        minusCol.visibility = if (adjustable) View.VISIBLE else View.INVISIBLE
        plusCol.visibility = minusCol.visibility
        val minLeft = left <= RecipeRunner.MIN_STEP_MILLIS
        presets.forEach { (b, ms) -> if (ms < 0) b.isEnabled = !minLeft }
        bar.scaleX = if (watch != null) (watch % 60_000) / 60_000f else (1f - left / total.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
        bar.background = if (hot) T.gradient(T.AMBER, T.EMBER_HOT, 6, android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT)
            .takeIf { bar.tag != "hot" }?.also { bar.tag = "hot" } ?: bar.background
        else if (bar.tag == "hot") T.gradient(T.TEAL, T.TEAL_DEEP, 6, android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT).also { bar.tag = null } else bar.background
        pauseBtn.visibility = if (rs?.phase == RecipeRunner.Phase.RUNNING) View.VISIBLE else View.GONE
    }
}
