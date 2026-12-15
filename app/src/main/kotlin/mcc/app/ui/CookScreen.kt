package mcc.app.ui

import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import mcc.app.MachineService
import mcc.recipe.MachinePlan
import mcc.recipe.Mode
import mcc.recipe.Recipe
import mcc.recipe.RecipeRunner
import mcc.recipe.Step

/** Guided cooking: one step at a time, with a live panel for machine and weighing steps. */
class CookScreen(app: AppUi) : Screen(app) {
    override val title: String get() = MachineService.runnerState?.let { st -> recipe?.let { S.stepOf(st.stepIndex + 1, it.steps.size) } } ?: S.cookTitle
    override val subtitle: String get() = recipe?.let { r ->
        // once under way, when it should be done; before that, how long it takes
        val left = if (MachineService.runnerState?.let { it.stepIndex > 0 || it.phase != mcc.recipe.RecipeRunner.Phase.READY } == true) app.service?.recipeRemainingMillis() else null
        r.title + (left?.let { " · " + S.recipeReadyAt(java.text.SimpleDateFormat("HH:mm", S.locale).format(java.util.Date(System.currentTimeMillis() + it))) }
            ?: r.totalMinutes?.let { " · " + S.aboutMinutes(it) } ?: "")
    } ?: S.guidedCooking

    private val recipe: Recipe? get() = app.service?.recipe

    private lateinit var emptyState: LinearLayout
    private lateinit var doneState: LinearLayout
    private lateinit var keepWarmBtn: HoldButton
    private lateinit var main: LinearLayout
    private lateinit var stepBar: StepBar
    private lateinit var stepCard: LinearLayout
    private lateinit var kindPill: TextView
    private lateinit var stepNo: TextView
    private lateinit var stepText: TextView
    /** What to put in or take out for this step, and the mixer attachment's limit while it is in. */
    private lateinit var accRow: LinearLayout
    private var plan: mcc.recipe.AccessoryPlan? = null
    private var planFor: Recipe? = null
    private lateinit var upNext: TextView
    private lateinit var machinePanel: LinearLayout
    private lateinit var ring: DialView
    private lateinit var action: HoldButton
    private lateinit var weighPanel: LinearLayout
    private lateinit var gauge: WeightGauge
    private lateinit var infoPanel: LinearLayout
    private lateinit var infoTitle: TextView
    private lateinit var infoText: TextView
    private lateinit var infoIcon: View
    private lateinit var message: TextView
    private lateinit var nextBtn: HoldButton
    private lateinit var backBtn: HoldButton
    private lateinit var ingredients: FrameLayout
    /** The recipe the open ingredients sheet lists. */
    private var sheetFor: Recipe? = null
    private lateinit var doneImage: RoundImage
    private var shownStep = -1
    private var shownRecipe: Recipe? = null
    private var notice: String? = null
    /** Step index whose heavy-dough notice was shown (-1: none), so it comes once per run of that step. */
    private var heavyNoticeStep = -1
    private var noticeUntil = 0L
    private var machineHint: String? = null
    private var lastPhase: RecipeRunner.Phase? = null
    private var lastPanel: View? = null

    override val view: View = build()

    private fun build(): View {
        val root = FrameLayout(c)
        main = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(T.dp(16), T.dp(2), T.dp(16), T.dp(14)) }
        stepBar = StepBar(c)
        main.addView(stepBar, LinearLayout.LayoutParams(-1, T.dp(10)).apply { bottomMargin = T.dp(14) })

        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        stepCard = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; background = T.glass(24); setPadding(T.dp(26), T.dp(22), T.dp(26), T.dp(18)) }
        val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        stepNo = GradientText(c, T.AMBER, T.EMBER).apply { textSize = 44f; typeface = T.heavy; fontFeatureSettings = "tnum"; includeFontPadding = false }
        head.addView(stepNo)
        kindPill = T.text(c, "", 13f, T.TEXT, T.heavy).apply { letterSpacing = 0.1f; setPadding(T.dp(12), T.dp(7), T.dp(12), T.dp(7)) }
        head.addView(kindPill, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = T.dp(14) })
        stepCard.addView(head)
        accRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE }
        stepCard.addView(HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(accRow) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = T.dp(12) })
        stepText = T.text(c, "", 28f, T.TEXT, T.bold).apply { setLineSpacing(0f, 1.18f) }
        stepCard.addView(ScrollView(c).apply { isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(T.dp(20)); addView(stepText) },
            LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = T.dp(12) })
        upNext = T.text(c, "", 15f, T.TEXT_2, T.semibold).apply { maxLines = 2 }
        stepCard.addView(upNext, LinearLayout.LayoutParams(-1, -2).apply { topMargin = T.dp(10) })
        row.addView(stepCard, LinearLayout.LayoutParams(0, -1, 1.25f))

        val panel = FrameLayout(c).apply { background = T.glass(24) }
        machinePanel = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(T.dp(18), T.dp(10), T.dp(18), T.dp(18)) }
        ring = DialView(c).apply { interactive = false }
        // the step's time can be changed before it starts, while it runs and while paused
        machinePanel.addView(ring, LinearLayout.LayoutParams(-1, 0, 1f))
        // time stepper: − / + (press and hold repeats), and in the middle the step size, or the way back to the recipe's time
        stepper = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        minusBtn = NudgeButton(c, plus = false).apply { contentDescription = S.lessTime; onNudge = { adjustTime(up = false) } }
        stepper.addView(minusBtn, LinearLayout.LayoutParams(T.dp(54), T.dp(54)))
        timeInfo = HoldButton(c).apply { icon = null; holdMillis = 0; style(T.SURFACE_3, T.SURFACE_3); onConfirm = { resetTime() } }
        stepper.addView(timeInfo, LinearLayout.LayoutParams(0, T.dp(44), 1f).apply { leftMargin = T.dp(10); rightMargin = T.dp(10) })
        plusBtn = NudgeButton(c, plus = true).apply { contentDescription = S.moreTime; onNudge = { adjustTime(up = true) } }
        stepper.addView(plusBtn, LinearLayout.LayoutParams(T.dp(54), T.dp(54)))
        machinePanel.addView(stepper, LinearLayout.LayoutParams(-1, -2).apply { topMargin = T.dp(2); bottomMargin = T.dp(10) })
        action = HoldButton(c).apply { onConfirm = { onAction() } }
        machinePanel.addView(action, LinearLayout.LayoutParams(-1, T.dp(66)))
        remoteBtn = HoldButton(c).apply { label = S.remote; icon = Icon.WIFI; holdMillis = 0; style(T.SURFACE_3, T.SURFACE_3); onConfirm = { toggleRemote() } }
        machinePanel.addView(remoteBtn, LinearLayout.LayoutParams(-1, T.dp(50)).apply { topMargin = T.dp(8) })
        panel.addView(machinePanel)
        weighPanel = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(T.dp(18), T.dp(18), T.dp(18), T.dp(18)) }
        weighPanel.addView(T.text(c, S.kindWeigh, 13f, T.TEAL, T.heavy).apply { letterSpacing = 0.12f })
        gauge = WeightGauge(c)
        weighPanel.addView(gauge, LinearLayout.LayoutParams(-1, 0, 1f))
        weighPanel.addView(HoldButton(c).apply { label = S.reZero; icon = Icon.REFRESH; holdMillis = 0; style(T.SURFACE_3, T.SURFACE_3)
            onConfirm = { val e = app.service?.tare(); app.notify(e ?: S.scaleZeroed, if (e == null) Notice.OK else Notice.WARN) } },
            LinearLayout.LayoutParams(T.dp(240), T.dp(54)))
        panel.addView(weighPanel)
        infoPanel = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(T.dp(26), T.dp(20), T.dp(26), T.dp(20)) }
        infoIcon = FrameLayout(c).apply { background = T.round(T.withAlpha(T.EMBER, 0x22), 60, T.withAlpha(T.EMBER, 0x70), 2) }
            .also { it.addView(IconView(c, Icon.HAND, T.AMBER, 1.8f), FrameLayout.LayoutParams(T.dp(56), T.dp(56), Gravity.CENTER)) }
        infoPanel.addView(infoIcon, LinearLayout.LayoutParams(T.dp(120), T.dp(120)))
        infoTitle = T.text(c, S.yourTurn, 24f, T.TEXT, T.heavy).apply { gravity = Gravity.CENTER; setPadding(0, T.dp(16), 0, T.dp(6)) }
        infoPanel.addView(infoTitle)
        infoText = T.text(c, "", 16f, T.TEXT_2, T.semibold).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f) }
        infoPanel.addView(infoText)
        panel.addView(infoPanel)
        row.addView(panel, LinearLayout.LayoutParams(0, -1, 1f).apply { leftMargin = T.dp(16) })
        main.addView(row, LinearLayout.LayoutParams(-1, 0, 1f))

        message = T.text(c, "", 15f, T.AMBER, T.bold).apply { gravity = Gravity.CENTER; setPadding(0, T.dp(8), 0, T.dp(2)); maxLines = 2
            setOnClickListener { if (needsEmptyBowl()) app.askEmptyBowl(S.emptyBowlNeeded) } }
        main.addView(message, LinearLayout.LayoutParams(-1, -2))

        val bottom = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        backBtn = HoldButton(c).apply { label = S.back; icon = Icon.BACK; holdMillis = 0; style(T.SURFACE_3, T.SURFACE_3); onConfirm = { go(-1) } }
        bottom.addView(backBtn, LinearLayout.LayoutParams(T.dp(170), T.dp(60)))
        ingredientsBtn = HoldButton(c).apply { label = S.ingredients; icon = Icon.LIST; holdMillis = 0; style(T.SURFACE_3, T.SURFACE_3); onConfirm = { toggleIngredients() } }
        bottom.addView(ingredientsBtn,
            LinearLayout.LayoutParams(T.dp(190), T.dp(60)).apply { leftMargin = T.dp(10) })
        bottom.addView(HoldButton(c).apply { label = S.cancelRecipe; icon = Icon.CLOSE; holdMillis = 0; style(T.SURFACE_3, T.SURFACE_3)
            onConfirm = {
                app.confirm(S.cancelRecipeTitle, S.cancelRecipeBody(recipe?.title ?: ""), S.cancelRecipe, danger = true, dismiss = S.keepRecipe) {
                    app.service?.cancelRecipe(remote = false); app.go("home")
                }
            } }, LinearLayout.LayoutParams(T.dp(240), T.dp(60)).apply { leftMargin = T.dp(10) })
        bottom.addView(View(c), LinearLayout.LayoutParams(0, 1, 1f))
        nextBtn = HoldButton(c).apply { label = S.next; icon = Icon.NEXT; holdMillis = 0; style(T.AMBER, T.EMBER); onConfirm = { go(+1) } }
        bottom.addView(nextBtn, LinearLayout.LayoutParams(T.dp(230), T.dp(60)))
        main.addView(bottom, LinearLayout.LayoutParams(-1, -2).apply { topMargin = T.dp(6) })
        root.addView(main)

        ingredients = FrameLayout(c).apply { visibility = View.GONE; setBackgroundColor(T.withAlpha(T.SCRIM, if (T.dark) 0x99 else 0x70)); isClickable = true; setOnClickListener { toggleIngredients() } }
        root.addView(ingredients, FrameLayout.LayoutParams(-1, -1))

        emptyState = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            val ic = FrameLayout(c).apply { background = T.gradient(T.withAlpha(T.AMBER, 0x40), T.withAlpha(T.EMBER_HOT, 0x20), 70) }
            ic.addView(IconView(c, Icon.POT, T.AMBER, 1.8f), FrameLayout.LayoutParams(T.dp(70), T.dp(70), Gravity.CENTER))
            addView(ic, LinearLayout.LayoutParams(T.dp(140), T.dp(140)))
            addView(T.text(c, S.nothingCooking, 28f, T.TEXT, T.heavy).apply { gravity = Gravity.CENTER; setPadding(0, T.dp(22), 0, T.dp(8)) })
            addView(T.text(c, S.nothingCookingBody, 16f, T.TEXT_2, T.semibold).apply { gravity = Gravity.CENTER })
            addView(HoldButton(c).apply { label = S.browseRecipes; icon = Icon.BOOK; holdMillis = 0; style(T.AMBER, T.EMBER); onConfirm = { app.go("recipes") } },
                LinearLayout.LayoutParams(T.dp(280), T.dp(60)).apply { topMargin = T.dp(26) })
        }
        root.addView(emptyState, FrameLayout.LayoutParams(-1, -1))

        doneState = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(T.dp(40), T.dp(20), T.dp(40), T.dp(30)); visibility = View.GONE }
        doneState.background = BackdropSlice(doneState)
        doneImage = RoundImage(c, 28f).apply { placeholder(0xFF8A3F12.toInt(), T.SURFACE) }
        doneState.addView(doneImage, LinearLayout.LayoutParams(0, -1, 1f))
        val doneText = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(T.dp(36), 0, 0, 0) }
        doneTitle = GradientText(c, T.AMBER, T.EMBER_HOT).apply { text = S.bomApetite; textSize = 44f; typeface = T.heavy; includeFontPadding = false }
        doneText.addView(doneTitle)
        doneText.addView(T.text(c, S.allDone, 18f, T.TEXT_2, T.semibold).apply { setPadding(0, T.dp(12), 0, T.dp(30)) })
        // after a heated recipe: keep it warm until people sit down (an ordinary manual run, held to start)
        keepWarmBtn = HoldButton(c).apply {
            label = S.keepWarm; icon = Icon.PLAY; holdMillis = 900; style(T.AMBER, T.EMBER_HOT)
            onConfirm = {
                if (!MachineService.armed) app.requestUnlock()
                else app.service?.keepWarm()?.let { app.notify(it, Notice.WARN) } ?: app.notify(S.keepWarmOn, Notice.OK)
            }
        }
        doneText.addView(keepWarmBtn, LinearLayout.LayoutParams(T.dp(340), T.dp(60)).apply { bottomMargin = T.dp(12) })
        // "How was it?": a note the recipe page shows the next time (salt, time, texture)
        noteBtn = HoldButton(c).apply { label = S.noteTitle; icon = Icon.STAR; holdMillis = 0; style(T.SURFACE_3, T.SURFACE_3)
            onConfirm = { recipe?.let { r -> RecipeExtras.editNote(app, r) { noteFor = null } } } }
        doneText.addView(noteBtn, LinearLayout.LayoutParams(T.dp(340), T.dp(56)).apply { bottomMargin = T.dp(12) })
        doneText.addView(HoldButton(c).apply { label = S.cookElse; icon = Icon.BOOK; holdMillis = 0; style(T.AMBER, T.EMBER); onConfirm = { app.service?.loadRecipe(null); app.go("recipes") } },
            LinearLayout.LayoutParams(T.dp(340), T.dp(60)))
        doneText.addView(HoldButton(c).apply { label = S.backToLast; icon = Icon.BACK; holdMillis = 0; style(T.SURFACE_3, T.SURFACE_3); onConfirm = { app.service?.recipeBack() } },
            LinearLayout.LayoutParams(T.dp(340), T.dp(56)).apply { topMargin = T.dp(12) })
        doneState.addView(doneText, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(doneState, FrameLayout.LayoutParams(-1, -1))
        return root
    }

    private var direction = 1

    private fun go(dir: Int) {
        direction = dir
        if (dir > 0) app.service?.recipeNext() else app.service?.recipeBack()
    }

    /** Whether the ingredients sheet is open (or opening); it can still be visible while it slides away. */
    private var ingredientsOpen = false

    private fun toggleIngredients() {
        val r = recipe ?: return
        if (ingredientsOpen) {
            ingredientsOpen = false
            val sheet = ingredients.getChildAt(0)
            sheet?.animate()?.translationX(T.dpf(60f))?.setDuration(180)?.start()
            ingredients.animate().alpha(0f).setDuration(180).withEndAction { ingredients.visibility = View.GONE }.start(); return
        }
        ingredientsOpen = true
        // tapped again while it slides away: turn it around from where it is
        if (ingredients.visibility == View.VISIBLE && sheetFor === r && ingredients.childCount > 0) {
            ingredients.animate().alpha(1f).setDuration(180).start()
            ingredients.getChildAt(0).animate().translationX(0f).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
            return
        }
        ingredients.removeAllViews()
        sheetFor = r
        val sheet = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; background = T.glass(24, strong = true); setPadding(T.dp(26), T.dp(18), T.dp(18), T.dp(18)); isClickable = true }
        val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(T.text(c, S.ingredientsFor(r) + (r.servings?.let { " · $it" } ?: ""), 22f, T.TEXT, T.heavy), LinearLayout.LayoutParams(0, -2, 1f))
        val close = FrameLayout(c).apply { background = T.pressable(T.glass(24)); setOnClickListener { toggleIngredients() } }
        close.addView(IconView(c, Icon.CLOSE, T.TEXT, 2.4f), FrameLayout.LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER))
        T.press(close)
        head.addView(close, LinearLayout.LayoutParams(T.dp(48), T.dp(48)))
        sheet.addView(head)
        val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, T.dp(8), T.dp(8)) }
        RecipesScreen.fillIngredients(list, r)
        sheet.addView(ScrollView(c).apply { isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(T.dp(24)); addView(list) }, LinearLayout.LayoutParams(-1, -1).apply { topMargin = T.dp(6) })
        ingredients.addView(sheet, FrameLayout.LayoutParams(T.dp(500), -1, Gravity.END).apply { setMargins(0, 0, T.dp(16), T.dp(14)) })
        ingredients.alpha = 0f; ingredients.visibility = View.VISIBLE
        sheet.translationX = T.dpf(60f)
        ingredients.animate().alpha(1f).setDuration(180).start()
        sheet.animate().translationX(0f).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun onAction() {
        val s = app.service ?: return
        when (MachineService.runnerState?.phase) {
            RecipeRunner.Phase.RUNNING -> s.recipePause()
            else -> {
                if (!MachineService.armed) { app.requestUnlock(); return }
                if (needsEmptyBowl()) { app.askEmptyBowl(S.emptyBowlNeeded); return }
                mixerOut { s.recipeStart()?.let { flash(it) } }
            }
        }
    }

    /** A heating step while the app has no empty-bowl weight: ask for it here instead of refusing to start. */
    private fun needsEmptyBowl(): Boolean {
        val step = MachineService.runnerState?.step as? Step.Machine ?: return false
        val heats = step.segments.any { it.tempC > 0 } || step.mode == Mode.ROAST || step.mode == Mode.STEAM
        return heats && MachineService.snapshot?.hasEmptyReference == false
    }

    /** How much one press (or knob detent) adds or takes off: finer when little time is left. */
    private fun timeStepMillis(leftMillis: Long): Long = when {
        leftMillis < 120_000 -> 10_000
        leftMillis < 600_000 -> 30_000
        else -> 60_000
    }

    private fun adjustTime(up: Boolean) {
        val s = app.service ?: return
        val before = MachineService.runnerState ?: return
        val left = before.remainingMillis ?: return
        val delta = timeStepMillis(left)
        val result = s.recipeAdjustTime(if (up) delta else -delta)
        val changed = (MachineService.runnerState?.totalMillis ?: 0) - (before.totalMillis ?: 0)
        if (changed != 0L) { app.play(mcc.app.Sounds.Cue.KNOB); showDelta(changed) }
        when (result) {
            RecipeRunner.Retime.AT_MAX -> { plusBtn.stopRepeat(); Anim.shake(plusBtn); flash(S.stepTimeMax) }
            RecipeRunner.Retime.AT_MIN -> { minusBtn.stopRepeat(); Anim.shake(minusBtn); flash(S.stepTimeMin((RecipeRunner.MIN_STEP_MILLIS / 1000).toInt())) }
            else -> render()
        }
    }

    private fun resetTime() {
        val s = app.service ?: return
        val before = MachineService.runnerState ?: return
        if (s.recipeResetTime() == RecipeRunner.Retime.CHANGED) {
            app.play(mcc.app.Sounds.Cue.TAP)
            showDelta((MachineService.runnerState?.totalMillis ?: 0) - (before.totalMillis ?: 0))
        }
        render()
    }

    /** Presses close together add up: holding + for a while shows "+3 min", not the last 30 s. */
    private var burstMillis = 0L
    private var burstUntil = 0L

    private fun showDelta(millis: Long) {
        val now = android.os.SystemClock.elapsedRealtime()
        burstMillis = if (now < burstUntil && (burstMillis > 0) == (millis > 0)) burstMillis + millis else millis
        burstUntil = now + 900
        if (burstMillis == 0L) return
        val sec = (burstMillis / 1000).toInt()
        // in the dial's own label, inside the disc: amber for more, teal for less, then back to the mode name
        changeLabel = S.timeDelta(sec)
        changeUntil = now + 1300
        ring.labelColor = if (sec > 0) T.AMBER else T.TEAL
        ring.label = changeLabel!!
        ring.removeCallbacks(clearChange)
        ring.postDelayed(clearChange, 1300)
    }

    private val clearChange = Runnable { changeLabel = null; ring.labelColor = null; render() }

    private fun flash(m: String) { notice = m; noticeUntil = System.currentTimeMillis() + 5000; render() }

    override fun onBack(): Boolean {
        if (ingredientsOpen) { toggleIngredients(); return true }
        return false
    }

    /** Knob: turn = previous/next step, or more/less time while the machine runs; push = Next on non-machine steps. */
    override fun onKnob(keyCode: Int): Boolean {
        val st = MachineService.runnerState ?: return false
        // a press on a machine step works like the big button: start (unlocked only), or pause while it runs
        if (keyCode == 23 && (st.phase == RecipeRunner.Phase.RUNNING || st.step is Step.Machine)) { onAction(); return true }
        // while it runs, turning changes the time left
        if (st.phase == RecipeRunner.Phase.RUNNING) { if (keyCode == 136 || keyCode == 137) adjustTime(up = keyCode == 136); return true }
        val r = recipe ?: return true
        when (keyCode) {
            136, 137 -> {
                // turning browses steps: one step per detent burst, and never past the last step into "finished"
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastKnobStep < 300) return true
                if (st.phase == RecipeRunner.Phase.DONE) return true
                if (keyCode == 136 && st.stepIndex >= r.steps.lastIndex) return true
                lastKnobStep = now
                go(if (keyCode == 136) +1 else -1)
            }
            else -> if (st.step !is Step.Machine) go(+1) // a press is deliberate: it may finish the recipe
        }
        return true
    }

    private var lastKnobStep = 0L

    // ------------------------------------------------------------------ render

    override fun render() {
        val r = recipe
        val st = MachineService.runnerState
        val none = r == null || st == null
        // the recipe was closed or replaced (from the phone, Home Assistant, Cancel): its ingredients sheet goes too
        if (ingredients.visibility == View.VISIBLE && r !== sheetFor) {
            ingredients.animate().cancel(); ingredients.visibility = View.GONE; ingredients.removeAllViews(); sheetFor = null; ingredientsOpen = false
        }
        emptyState.visibility = if (none) View.VISIBLE else View.GONE
        if (r == null || st == null) { main.visibility = View.GONE; doneState.visibility = View.GONE; lastPhase = null; return }
        val done = st.phase == RecipeRunner.Phase.DONE
        if (done && lastPhase != RecipeRunner.Phase.DONE && lastPhase != null) app.celebrate()
        lastPhase = st.phase
        if (done) doneTitle.put(S.doneFor(r))
        ingredientsBtn.label = S.ingredientsFor(r)
        if (done && doneState.visibility != View.VISIBLE) {
            doneState.visibility = View.VISIBLE
            Anim.stagger(listOf(doneImage) + (0 until (doneState.getChildAt(1) as LinearLayout).childCount).map { (doneState.getChildAt(1) as LinearLayout).getChildAt(it) }, step = 70)
        } else if (!done) doneState.visibility = View.GONE
        main.visibility = if (done) View.GONE else View.VISIBLE
        if (done) {
            val hot = r.steps.lastOrNull { it is Step.Machine }?.let { m -> (m as Step.Machine).segments.any { it.tempC >= 60 } } == true
            keepWarmBtn.visibility = if (hot && MachineService.snapshot?.running != true) View.VISIBLE else View.GONE
            if (doneImage.tag != "${r.image}@${T.dp(500)}") ImageLoader.load(app.store, r.image, doneImage, T.dp(500))
            if (noteFor !== r) {
                noteFor = r
                noteBtn.label = app.prefs.notes.get(r.id)?.let { S.noteYours(S.noteDate(it.at)) } ?: S.noteTitle
            }
            return
        }

        stepBar.count = r.steps.size; stepBar.current = st.stepIndex
        val step = st.step
        if (st.stepIndex != shownStep || r !== shownRecipe) {
            val first = shownRecipe !== r
            val dir = if (st.stepIndex >= shownStep) 1 else -1
            shownStep = st.stepIndex; shownRecipe = r
            stepNo.put("%02d".format(st.stepIndex + 1))
            fillAccessories(r, st.stepIndex)
            val text = step?.text?.ifBlank { null } ?: (step as? Step.Machine)?.let { S.stepSentence(it) } ?: ""
            stepText.text = text
            stepText.textSize = when { text.length < 70 -> 32f; text.length < 140 -> 27f; text.length < 240 -> 23f; else -> 19.5f }
            val (kind, col) = when (step) {
                is Step.Machine -> S.kindMachine to (if (step.segments.any { it.tempC > 0 } || step.mode == Mode.ROAST || step.mode == Mode.STEAM) T.EMBER else T.TEAL)
                is Step.Weigh -> S.kindWeigh to T.TEAL
                else -> S.kindPrepare to T.TEXT_2
            }
            kindPill.text = kind
            kindPill.setTextColor(col)
            kindPill.background = T.round(T.withAlpha(col, 0x22), 15, T.withAlpha(col, 0x66), 1)
            val nxt = r.steps.getOrNull(st.stepIndex + 1)
            upNext.text = when (nxt) {
                null -> S.lastStep
                is Step.Machine -> S.upNext(S.stepShort(nxt))
                is Step.Weigh -> S.upNext((if (nxt.measure) S.kindWeigh else S.weighGrams(nxt.grams)) + (nxt.text.takeIf { it.isNotBlank() }?.let { " · " + it.take(60) + if (it.length > 60) "…" else "" } ?: ""))
                else -> S.upNext(nxt.text.take(90) + if (nxt.text.length > 90) "…" else "")
            }
            // step change: the card content slides in from the side we're moving to
            if (!first) {
                listOf(stepNo, stepText, upNext).forEachIndexed { i, v ->
                    v.alpha = 0f; v.translationX = dir * T.dpf(40f)
                    v.animate().alpha(1f).translationX(0f).setStartDelay(i * 40L).setDuration(260).setInterpolator(DecelerateInterpolator()).start()
                }
            }
        }

        if (step !is Step.Machine) machineHint = null
        val panel = when (step) { is Step.Machine -> machinePanel; is Step.Weigh -> weighPanel; else -> infoPanel }
        machinePanel.visibility = if (panel === machinePanel) View.VISIBLE else View.GONE
        weighPanel.visibility = if (panel === weighPanel) View.VISIBLE else View.GONE
        infoPanel.visibility = if (panel === infoPanel) View.VISIBLE else View.GONE
        if (panel !== lastPanel) {
            if (lastPanel != null) { panel.alpha = 0f; panel.scaleX = 0.96f; panel.scaleY = 0.96f; panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start() }
            if (panel === infoPanel) Anim.pop(infoIcon)
            lastPanel = panel
        }

        when (step) {
            is Step.Machine -> renderMachine(step, st)
            // a measuring step has no amount to reach: the gauge shows what is in, against the most it takes
            is Step.Weigh -> { gauge.ofText = if (step.measure) { g -> S.upTo(g) } else { g -> "/ $g g" }; gauge.set(st.weighedGrams, step.grams) }
            else -> infoText.put(if (r.steps.getOrNull(st.stepIndex + 1) is Step.Machine) S.tapNextMachine else S.tapNextDone)
        }

        val running = st.phase == RecipeRunner.Phase.RUNNING
        nextBtn.isEnabled = !running; backBtn.isEnabled = !running && st.stepIndex > 0
        val machineReady = step is Step.Machine && (st.phase == RecipeRunner.Phase.READY || st.phase == RecipeRunner.Phase.PAUSED)
        nextBtn.label = when { st.stepIndex + 1 >= r.steps.size -> S.finish; machineReady -> S.skip; else -> S.next }
        // on machine steps the Start button is the hero; Skip becomes a quiet ghost button
        if (machineReady) nextBtn.style(T.SURFACE_3, T.SURFACE_3) else nextBtn.style(T.AMBER, T.EMBER)
        val n = notice?.takeIf { System.currentTimeMillis() < noticeUntil }
        message.put(n ?: machineHint ?: S.event(st.event) ?: "")
        message.setTextColor(if (n == null && machineHint == null && st.event == RecipeRunner.Event.StepDone) T.OK else T.AMBER)
    }

    private lateinit var ingredientsBtn: HoldButton
    private lateinit var doneTitle: GradientText
    private lateinit var noteBtn: HoldButton
    /** The recipe the note button's label was worked out for (null: work it out again). */
    private var noteFor: Recipe? = null
    private lateinit var remoteBtn: HoldButton
    private lateinit var stepper: LinearLayout
    private lateinit var minusBtn: NudgeButton
    private lateinit var plusBtn: NudgeButton
    private lateinit var timeInfo: HoldButton
    /** While set, the dial's label shows what was just added or taken off, in its colour, until [changeUntil]. */
    private var changeLabel: String? = null
    private var changeUntil = 0L

    private fun toggleRemote() {
        val s = app.service ?: return
        if (MachineService.remotePermit != null) { s.cancelRemote("cancelled at the machine"); app.notify(S.remoteCancelled); return }
        if (!MachineService.armed) { app.requestUnlock(); return }
        val st = MachineService.runnerState ?: return
        val step = st.step as? Step.Machine ?: return
        val what = (recipe?.title ?: "") + " · " + S.stepShort(step)
        mixerOut { app.confirm(S.remoteTitle, S.remoteBody(what, app.prefs.remoteMinutes), S.remoteAllow) {
            val e = s.allowRemote(null, what)
            app.notify(e ?: S.remoteArmed(app.prefs.remoteMinutes), if (e == null) Notice.OK else Notice.WARN)
        } }
    }

    private fun planOf(r: Recipe): mcc.recipe.AccessoryPlan =
        plan?.takeIf { planFor === r } ?: mcc.recipe.AccessoryPlan.of(r).also { plan = it; planFor = r }

    /**
     * Before a step the mixer attachment can't do (above speed 4, Turbo, kneading) that follows one it was put in for,
     * asks whether it is out: the recipe text doesn't always say so. A paused step that already ran is not asked again.
     */
    private fun mixerOut(go: () -> Unit) {
        val r = recipe; val st = MachineService.runnerState
        if (r == null || st == null || st.phase == RecipeRunner.Phase.PAUSED || !planOf(r).at(st.stepIndex).mustRemoveMixer) { go(); return }
        app.confirm(S.removeMixerTitle, S.removeMixerBody, S.removeMixerGo) { go() }
    }

    /** Chips for the step: accessories to put in (teal) or take out (amber), and the mixer attachment's limit while it is in. */
    private fun fillAccessories(r: Recipe, i: Int) {
        accRow.removeAllViews()
        val a = planOf(r).at(i)
        fun chip(icon: Icon, text: String, col: Int) {
            val v = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = T.round(T.withAlpha(col, 0x22), 15, T.withAlpha(col, 0x66), 1); setPadding(T.dp(10), 0, T.dp(12), 0)
                addView(IconView(c, icon, col, 1.8f), LinearLayout.LayoutParams(T.dp(18), T.dp(18)))
                addView(T.text(c, text, 14f, col, T.bold).apply { setPadding(T.dp(7), 0, 0, 0); maxLines = 1 })
            }
            accRow.addView(v, LinearLayout.LayoutParams(-2, T.dp(32)).apply { rightMargin = T.dp(8) })
        }
        for (ch in a.changes) {
            val name = ch.accessory.label(r.language)
            if (ch.put) chip(ch.accessory.icon(), S.accPut(name), T.TEAL) else chip(ch.accessory.icon(), S.accRemove(name), T.AMBER)
        }
        if (r.steps.getOrNull(i) is Step.Machine && mcc.recipe.Accessory.MIXER in a.fitted) chip(Icon.WHISK, S.mixerIn, T.TEAL)
        accRow.visibility = if (accRow.childCount > 0) View.VISIBLE else View.GONE
    }

    private fun renderMachine(step: Step.Machine, st: RecipeRunner.State) {
        val pm = MachineService.remotePermit
        val idle = st.phase == RecipeRunner.Phase.READY || st.phase == RecipeRunner.Phase.PAUSED
        remoteBtn.visibility = if ((app.prefs.remoteStart && idle) || (pm != null && pm.recipeStep != null)) View.VISIBLE else View.GONE
        remoteBtn.label = if (pm?.recipeStep != null) S.remoteLeft(((pm.untilElapsed - android.os.SystemClock.elapsedRealtime()) / 60_000 + 1).toInt()) else S.remote
        if (pm?.recipeStep != null) remoteBtn.style(T.TEAL, T.TEAL_DEEP) else remoteBtn.style(T.SURFACE_3, T.SURFACE_3)
        val heat = step.segments.maxOf { it.tempC }.let { if (step.mode == Mode.ROAST && it == 0) 130 else it }
        val hot = heat > 0 || step.mode == Mode.STEAM
        ring.colorA = if (hot) T.AMBER else T.TEAL
        ring.colorB = if (hot) T.EMBER_HOT else T.TEAL_DEEP
        val total = st.totalMillis ?: MachinePlan.expand(step).sumOf { it.durationMillis }
        val left = st.remainingMillis ?: total
        // kept in place (invisible) while it heats on after its time, so the dial doesn't jump
        stepper.visibility = if (st.heatingTo == null) View.VISIBLE else View.INVISIBLE
        minusBtn.isEnabled = left > RecipeRunner.MIN_STEP_MILLIS
        if (st.addedMillis != 0L) {
            // changed: the middle says what the recipe asked for, and a tap goes back to it
            timeInfo.label = S.stepTimeReset(fmtClock(step.segments.sumOf { it.seconds } * 1000L))
            timeInfo.icon = Icon.REFRESH; timeInfo.isEnabled = true
        } else {
            timeInfo.label = S.stepTimeHint(S.timeDelta((timeStepMillis(left) / 1000).toInt()).drop(1))
            timeInfo.icon = Icon.CLOCK; timeInfo.isEnabled = false
        }
        // while it runs the knob changes the time: the dial shows the knob focus ring
        ring.active = st.phase == RecipeRunner.Phase.RUNNING
        val name = S.modeName(step.mode, heat, step.segments[0].speed, step.segments.size > 1)
        ring.label = changeLabel?.takeIf { android.os.SystemClock.elapsedRealtime() < changeUntil } ?: name
        ring.value = fmtClock(left)
        val s0 = step.segments[0]
        ring.unit = when (step.mode) {
            Mode.RUN -> buildString {
                append(if (step.segments.size > 1) "${S.speed.lowercase(S.locale)} ${step.segments.first().speed}→${step.segments.last().speed}" else "${S.speed.lowercase(S.locale)} ${s0.speed}")
                if (heat > 0) append(" · $heat°C")
                if (s0.reverse) append(" · ${S.revShort}")
            }
            Mode.ROAST -> "$heat°C"
            else -> S.modeUnit(step.mode)
        }
        // heavy dough: tell once, as an info dialog; Start/Stop and everything else keep working under it
        if (!st.gentleKnead) heavyNoticeStep = -1
        else if (heavyNoticeStep != st.stepIndex) {
            heavyNoticeStep = st.stepIndex
            app.confirm(S.heavyDoughTitle, S.heavyDoughBody, S.heavyDoughOk) {}
        }
        val f = MachineService.snapshot?.lastFrame
        val bowl = if (f != null && f.temperatureStepC > 0) S.bowlTemp(f.temperatureStepC) else ""
        // the time ran out before the bowl got hot: it keeps heating, and says so
        ring.sub = st.heatingTo?.let { S.waitingForHeat(it) + (if (bowl.isNotEmpty()) " · $bowl" else "") }
            ?: if (st.gentleKnead) S.gentleKnead else bowl
        if (st.heatingTo != null) ring.value = "${f?.temperatureStepC?.takeIf { it > 0 } ?: "<37"}°"
        val done = if (st.heatingTo != null) 1f else if (total > 0) (total - left) / total.toFloat() else 0f
        ring.setFraction(done)
        ring.progress = if (st.phase == RecipeRunner.Phase.RUNNING || st.phase == RecipeRunner.Phase.PAUSED) done else null
        val enabled = MachinePlan.expand(step).all { app.service?.modeEnabled(it.mode) ?: (it.mode in mcc.machine.SafetyLimits().enabledModes) }

        val armed = MachineService.armed
        when {
            st.phase == RecipeRunner.Phase.RUNNING -> { action.label = S.pause; action.icon = Icon.PAUSE; action.holdMillis = 0; action.style(T.SURFACE_3, T.SURFACE_3); action.isEnabled = true }
            !enabled -> { action.label = S.notEnabled(name); action.icon = Icon.LOCK; action.holdMillis = 0; action.style(T.SURFACE_3, T.SURFACE_3); action.isEnabled = false }
            !armed -> { action.label = S.unlock; action.icon = Icon.LOCK; action.holdMillis = 0; action.style(T.SURFACE_3, T.SURFACE_3); action.isEnabled = true }
            else -> {
                action.label = if (st.phase == RecipeRunner.Phase.PAUSED) S.holdToResume else S.holdToStart
                action.icon = Icon.PLAY; action.holdMillis = 900; action.style(ring.colorA, ring.colorB); action.isEnabled = true
            }
        }
        machineHint = if (!enabled && st.phase == RecipeRunner.Phase.READY) S.notEnabledHint(name) else null
    }
}
