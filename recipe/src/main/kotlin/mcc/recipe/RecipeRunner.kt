package mcc.recipe

import mcc.machine.MachineApi
import mcc.machine.RunMode
import mcc.machine.RunRequest
import mcc.machine.RxFrame
import mcc.machine.StartResult
import mcc.machine.StopReason

/**
 * Walks through a recipe. Never starts the machine by itself: a machine step only runs after [start]
 * (the user pressing Start). Ramp/preset segments then follow each other automatically, and any stop
 * that is not a normal completion pauses the step so the user can resume the remaining time.
 *
 * A heated step whose time runs out before the bowl reaches its temperature (a big or cold bowl) keeps heating, in
 * short extensions, until it gets there, at most [heatWaitCap] longer. Each extension is an ordinary start, so the
 * machine layer checks every limit again.
 *
 * Not thread-safe: call everything from the thread that also ticks the machine controller.
 */
class RecipeRunner(recipe: Recipe, private val machine: MachineApi) {
    /** The recipe being cooked. A measuring weigh step may replace it with one worked out for the weighed amount. */
    var recipe: Recipe = recipe
        private set
    enum class Phase { READY, RUNNING, PAUSED, DONE }

    /** Structured version of [State.message] for translated UIs. */
    sealed class Event {
        object Finished : Event()
        object StepDone : Event()
        object Paused : Event()
        data class Stopped(val reason: StopReason?, val detail: String?) : Event()
        data class CannotStart(val rejected: StartResult.Rejected) : Event()
        /** A measuring weigh step can't go on with [grams] in the bowl (null: the scale isn't steady yet). */
        data class WrongAmount(val grams: Int?, val min: Int, val max: Int) : Event()
    }

    data class State(
        val stepIndex: Int,
        val step: Step?,
        val phase: Phase,
        /** Index in the expanded run list of the current machine step. */
        val segmentIndex: Int,
        val segmentCount: Int,
        /** Remaining time of the whole machine step, or null if not a machine step. */
        val remainingMillis: Long?,
        /** For weigh steps: grams on the scale since the step's tare (null while unknown). */
        val weighedGrams: Int?,
        val message: String?,
        val event: Event? = null,
        /** °C the step is still heating towards after its time ran out, or null. */
        val heatingTo: Int? = null,
        /** Whole time of the machine step, with what the user added or took off ([adjustTime]); null if not a machine step. */
        val totalMillis: Long? = null,
        /** What the user added to the machine step (negative: took off); 0 when it runs as the recipe says. */
        val addedMillis: Long = 0,
        /** The kneading step runs in gentle bursts with pauses: the bowl holds more dough than the stock preset takes. */
        val gentleKnead: Boolean = false,
    )

    /** What [adjustTime] did. */
    enum class Retime {
        CHANGED,
        /** Changed up to the step's longest allowed time, or already there. */
        AT_MAX,
        /** Changed down to [MIN_STEP_MILLIS], or already there. */
        AT_MIN,
        /** Not a machine step, finished, or still heating up after its time ran out. */
        NOT_ALLOWED,
    }

    companion object {
        /** Length of one heat extension. */
        const val HEAT_WAIT_CHUNK_MILLIS = 30_000L

        /** How much longer a heated segment may run to reach its temperature: half its time, 2 to 10 minutes. */
        fun heatWaitCap(segment: RunRequest): Long = (segment.durationMillis / 2).coerceIn(120_000L, 600_000L)

        /**
         * The bowl is at temperature: the board's "near target" flag, or its reading at the target. Food with water
         * boils at about 100 °C whatever the setting, so targets above 95 °C count as reached at 95 °C.
         */
        /** What a preparation or weigh step is counted as in [remainingRecipeMillis]. */
        const val PREP_STEP_MILLIS = 60_000L

        /** How long the weight must sit at the amount before a hands-free weigh step moves on. */
        const val AUTO_WEIGH_MILLIS = 2_500L

        /** The shortest time left that taking time off a machine step goes down to. */
        const val MIN_STEP_MILLIS = 10_000L

        fun reached(targetC: Int, f: RxFrame?): Boolean = f != null && (f.aboveTarget || f.temperatureStepC >= minOf(targetC, 95))
    }

    var stepIndex = 0
        private set
    var phase = Phase.READY
        private set
    private var plan: List<RunRequest> = emptyList()
    private var segmentIndex = 0
    /** Remaining time of the current segment when it was paused (null = start it fresh). */
    private var resumeMillis: Long? = null
    private var lastSegmentRemaining: Long = 0
    private var tareWanted = false
    /**
     * Hands-free weighing: a weigh step moves on by itself once the scale has been steady at (or just under) its
     * amount for [AUTO_WEIGH_MILLIS]. It never starts the machine: a machine step still waits for Start.
     */
    var autoAdvanceWeigh = false
    private var weighHeldSince: Long? = null
    /** Extending the current segment because the bowl is not at temperature yet. */
    private var heatWaiting = false
    private var heatWaited = 0L
    private var message: String? = null
    private var event: Event? = null
    /** Net time the user added to (or took off) the current machine step. */
    private var addedMillis = 0L
    /** The current kneading step runs as gentle bursts with pauses, because the bowl holds more than the stock preset takes. */
    private var heavyKnead = false

    private fun planFor(step: Step.Machine): List<RunRequest> =
        MachinePlan.expand(step, heavyKnead && step.mode == Mode.KNEAD, machine.heavyKneadSpeed)

    init { enterStep(0, nowMillis = 0) }

    val currentStep: Step? get() = recipe.steps.getOrNull(stepIndex)

    fun next(nowMillis: Long): Boolean {
        if (phase == Phase.RUNNING || phase == Phase.DONE) return false
        val step = currentStep
        if (step is Step.Weigh && step.measure && !measured(nowMillis, step)) return false
        if (stepIndex + 1 >= recipe.steps.size) {
            phase = Phase.DONE
            message = "recipe finished"; event = Event.Finished
            return true
        }
        enterStep(stepIndex + 1, nowMillis)
        return true
    }

    fun back(nowMillis: Long): Boolean {
        if (phase == Phase.RUNNING || stepIndex == 0) return false
        enterStep(stepIndex - 1, nowMillis)
        return true
    }

    /** User pressed Start (or Resume) on a machine step. */
    fun start(nowMillis: Long): Boolean {
        val step = currentStep as? Step.Machine ?: return false
        if (phase != Phase.READY && phase != Phase.PAUSED) return false
        // a kneading step that has not started yet looks at the bowl again each time: more dough than the stock preset
        // takes is kneaded in gentle bursts with pauses, the same total time
        val fresh = plan.isEmpty() ||
            (step.mode == Mode.KNEAD && phase == Phase.READY && segmentIndex == 0 && resumeMillis == null && addedMillis == 0L)
        if (fresh) {
            if (step.mode == Mode.KNEAD) {
                heavyKnead = machine.snapshot(nowMillis).contentGrams?.let { it > machine.kneadContentLimitGrams } ?: false
                heavyKnead = heavyKnead && machine.heavyDoughEnabled
            }
            plan = planFor(step)
        }
        return startSegment(nowMillis)
    }

    /** User pressed Pause/Stop. The remaining time of the step is kept. */
    fun pause(nowMillis: Long) {
        if (phase != Phase.RUNNING) return
        val snap = machine.snapshot(nowMillis)
        if (snap.running) resumeMillis = snap.remainingMillis
        machine.stop(nowMillis)
        phase = Phase.PAUSED
        message = "paused"; event = Event.Paused
    }

    /**
     * Adds time to the current machine step, or takes it off ([deltaMillis] < 0), before it starts, while it runs (the
     * machine keeps going) or while paused. Time is added at the end of the step and taken off from the end, never
     * below [MIN_STEP_MILLIS] left, and never past what the machine allows for a run. Going to another step drops it.
     */
    fun adjustTime(deltaMillis: Long, nowMillis: Long): Retime {
        val step = currentStep as? Step.Machine ?: return Retime.NOT_ALLOWED
        if (phase == Phase.DONE || heatWaiting || deltaMillis == 0L) return Retime.NOT_ALLOWED
        val snap = machine.snapshot(nowMillis)
        val running = phase == Phase.RUNNING
        if (running && !snap.running) return Retime.NOT_ALLOWED // it just stopped: the next tick deals with it
        if (plan.isEmpty()) plan = planFor(step)
        val current = plan[segmentIndex]
        val currentLeft = currentLeft(snap)
        // what is left of the step, segment by segment, from the current one on
        val rest = (listOf(current.copy(durationMillis = currentLeft)) + plan.drop(segmentIndex + 1)).toMutableList()
        val total = rest.sumOf { it.durationMillis }
        var result = Retime.CHANGED
        if (deltaMillis > 0) {
            if (step.mode == Mode.ROAST) {
                // more of the stock stir/heat cycle, within the limit of one roasting run
                val temp = rest.last().temperatureC
                val room = machine.maxDurationFor(RunRequest(1, temp, 1, mode = RunMode.ROAST)) - total
                val add = minOf(deltaMillis, room)
                if (add < deltaMillis) result = Retime.AT_MAX
                if (add <= 0) return Retime.AT_MAX
                rest += MachinePlan.roast(add, temp)
            } else {
                val last = rest.lastIndex
                // a running segment counts the time it has already run
                val used = if (last == 0 && running) snap.elapsedMillis else 0L
                val room = machine.maxDurationFor(rest[last]) - used - rest[last].durationMillis
                val add = minOf(deltaMillis, room)
                if (add < deltaMillis) result = Retime.AT_MAX
                if (add <= 0) return Retime.AT_MAX
                rest[last] = rest[last].copy(durationMillis = rest[last].durationMillis + add)
            }
        } else {
            val target = maxOf(total + deltaMillis, MIN_STEP_MILLIS)
            if (target > total + deltaMillis) result = Retime.AT_MIN
            if (target >= total) return Retime.AT_MIN
            var cut = total - target
            for (i in rest.lastIndex downTo 0) {
                val d = rest[i].durationMillis
                if (i > 0 && d <= cut) { rest.removeAt(i); cut -= d } else { rest[i] = rest[i].copy(durationMillis = d - cut); cut = 0 }
                if (cut == 0L) break
            }
        }
        val newLeft = rest[0].durationMillis
        if (!applyCurrentLeft(currentLeft, newLeft, running, nowMillis)) return Retime.AT_MAX
        // the plan keeps each segment's whole length, with the change
        plan = plan.take(segmentIndex) + current.copy(durationMillis = current.durationMillis + newLeft - currentLeft) + rest.drop(1)
        addedMillis += rest.sumOf { it.durationMillis } - total
        return result
    }

    /** What is left of the current segment: the running request, the paused remainder, or its whole length. */
    private fun currentLeft(snap: mcc.machine.MachineSnapshot): Long = when {
        phase == Phase.RUNNING -> snap.remainingMillis
        resumeMillis != null -> resumeMillis!!
        else -> plan[segmentIndex].durationMillis
    }

    /** Gives the current segment [newLeft] to go: the machine changes the running request in place. */
    private fun applyCurrentLeft(currentLeft: Long, newLeft: Long, running: Boolean, nowMillis: Long): Boolean {
        if (newLeft == currentLeft) return true
        when {
            running -> { if (machine.retime(newLeft, nowMillis) !is StartResult.Started) return false; lastSegmentRemaining = newLeft }
            resumeMillis != null -> resumeMillis = newLeft
        }
        return true
    }

    /**
     * Puts the current machine step back to the recipe's time: the recipe's segments after the current one, and the
     * current one without the time added to or taken off it (at least a second left once it has run a while).
     */
    fun resetTime(nowMillis: Long): Retime {
        val step = currentStep as? Step.Machine ?: return Retime.NOT_ALLOWED
        if (addedMillis == 0L || phase == Phase.DONE || heatWaiting) return Retime.NOT_ALLOWED
        val snap = machine.snapshot(nowMillis)
        val running = phase == Phase.RUNNING
        if (running && !snap.running) return Retime.NOT_ALLOWED
        val orig = planFor(step)
        if (plan.isEmpty()) plan = orig
        val k = segmentIndex
        val left = currentLeft(snap)
        val own = orig.getOrNull(k) ?: plan[k] // an extra roast cycle: let it finish, nothing after it
        val newLeft = (left - (plan[k].durationMillis - own.durationMillis)).coerceAtLeast(1_000)
        if (!applyCurrentLeft(left, newLeft, running, nowMillis)) return Retime.AT_MAX
        plan = plan.take(k) + own + orig.drop(k + 1)
        addedMillis = 0
        return Retime.CHANGED
    }

    /** Call after every machine controller tick. */
    fun tick(nowMillis: Long) {
        if (tareWanted && machine.requestTare(nowMillis)) tareWanted = false
        if (phase == Phase.READY) autoWeigh(nowMillis)
        if (phase != Phase.RUNNING) return
        val snap = machine.snapshot(nowMillis)
        if (snap.running) {
            lastSegmentRemaining = snap.remainingMillis
            // an extension ends as soon as the bowl is hot enough
            if (heatWaiting && reached(plan[segmentIndex].temperatureC, snap.lastFrame)) {
                machine.stop(nowMillis)
                segmentCompleted(nowMillis, snap.lastFrame)
            }
            return
        }
        when (snap.lastStop) {
            StopReason.COMPLETED -> segmentCompleted(nowMillis, snap.lastFrame)
            else -> {
                phase = Phase.PAUSED
                resumeMillis = lastSegmentRemaining.takeIf { it > 0 }
                message = "stopped: ${describe(snap.lastStop, snap.lastStopDetail)}"
                event = Event.Stopped(snap.lastStop, snap.lastStopDetail)
            }
        }
    }

    /**
     * Estimated time until the recipe is done: what is left of the current step (its real remaining time for a machine
     * step), the machine time of the steps after it, and [PREP_STEP_MILLIS] for every preparation or weigh step.
     * Null when finished. For a recipe-level "ready at".
     */
    fun remainingRecipeMillis(nowMillis: Long): Long? {
        if (phase == Phase.DONE) return null
        val current = when (currentStep) {
            is Step.Machine -> state(nowMillis).remainingMillis ?: 0
            null -> 0
            else -> PREP_STEP_MILLIS
        }
        return current + recipe.steps.drop(stepIndex + 1).sumOf { st ->
            if (st is Step.Machine) MachinePlan.expand(st).sumOf { it.durationMillis } else PREP_STEP_MILLIS
        }
    }

    /**
     * Leaving a measuring weigh step: what is on the scale decides the rest of a generated recipe ([Generated]).
     * False (with a [Event.WrongAmount]) when the amount is unknown or out of range.
     */
    private fun measured(nowMillis: Long, step: Step.Weigh): Boolean {
        val snap = machine.snapshot(nowMillis)
        val g = snap.scaleGrams?.takeIf { !tareWanted && snap.lastFrame?.scaleStable == true }
        val range = Generated.range(recipe) ?: return true // nothing to work out
        if (g == null || g !in range) {
            message = "amount out of range"; event = Event.WrongAmount(g, range.first, range.last)
            return false
        }
        val adapted = Generated.measured(recipe, g) ?: return true
        require(adapted.steps.size == recipe.steps.size) { "a measured recipe keeps its steps" }
        recipe = adapted
        return true
    }

    private fun autoWeigh(nowMillis: Long) {
        val step = currentStep as? Step.Weigh
        if (!autoAdvanceWeigh || step == null || step.measure || tareWanted || step.grams <= 0) { weighHeldSince = null; return }
        val snap = machine.snapshot(nowMillis)
        val g = snap.scaleGrams
        // 97 %: the scale moves in 5 g steps, and a spoonful short is close enough to move on
        if (g == null || snap.lastFrame?.scaleStable != true || g < step.grams * 0.97) { weighHeldSince = null; return }
        val since = weighHeldSince ?: nowMillis.also { weighHeldSince = it }
        if (nowMillis - since >= AUTO_WEIGH_MILLIS) { weighHeldSince = null; next(nowMillis) }
    }

    private fun segmentCompleted(nowMillis: Long, f: RxFrame?) {
        val seg = plan[segmentIndex]
        if (needsHeat(seg, f)) {
            // not at temperature yet: heat on for another short while
            heatWaiting = true
            val chunk = minOf(HEAT_WAIT_CHUNK_MILLIS, heatWaitCap(seg) - heatWaited)
            heatWaited += chunk
            resumeMillis = chunk
            startSegment(nowMillis)
            return
        }
        heatWaiting = false; heatWaited = 0
        segmentIndex++
        resumeMillis = null
        if (segmentIndex < plan.size) {
            startSegment(nowMillis)
        } else {
            message = "step done"; event = Event.StepDone
            if (stepIndex + 1 < recipe.steps.size) enterStep(stepIndex + 1, nowMillis, keepMessage = true)
            else { phase = Phase.DONE; message = "recipe finished"; event = Event.Finished }
        }
    }

    /**
     * Whether [seg] should be extended: a heated normal run that ended below its temperature, with extension time left,
     * and not followed by a segment that keeps heating at least as hot (that one carries on heating anyway).
     */
    private fun needsHeat(seg: RunRequest, f: RxFrame?): Boolean {
        if (seg.mode != RunMode.NORMAL || seg.temperatureC <= 0 || f == null) return false
        val next = plan.getOrNull(segmentIndex + 1)
        if (next != null && next.mode == RunMode.NORMAL && next.temperatureC >= seg.temperatureC) return false
        return !reached(seg.temperatureC, f) && heatWaited < heatWaitCap(seg)
    }

    fun state(nowMillis: Long): State {
        val step = currentStep
        val snap = machine.snapshot(nowMillis)
        val remaining = if (step is Step.Machine) {
            val p = if (plan.isEmpty()) planFor(step) else plan
            val current = when {
                phase == Phase.RUNNING && snap.running -> snap.remainingMillis
                resumeMillis != null -> resumeMillis!!
                else -> p.getOrNull(segmentIndex)?.durationMillis ?: 0
            }
            current + p.drop(segmentIndex + 1).sumOf { it.durationMillis }
        } else null
        return State(
            stepIndex = stepIndex,
            step = step,
            phase = phase,
            segmentIndex = segmentIndex,
            segmentCount = if (step is Step.Machine) (if (plan.isEmpty()) planFor(step) else plan).size else 0,
            remainingMillis = remaining,
            weighedGrams = if (step is Step.Weigh && !tareWanted) snap.scaleGrams else null,
            message = message,
            event = event,
            heatingTo = if (heatWaiting) plan.getOrNull(segmentIndex)?.temperatureC else null,
            totalMillis = if (step is Step.Machine) step.segments.sumOf { it.seconds } * 1000L + addedMillis else null,
            addedMillis = addedMillis,
            gentleKnead = heavyKnead && step is Step.Machine && step.mode == Mode.KNEAD,
        )
    }

    private fun startSegment(nowMillis: Long): Boolean {
        val base = plan[segmentIndex]
        val req = resumeMillis?.let { base.copy(durationMillis = it) } ?: base
        return when (val r = machine.start(req, nowMillis)) {
            is StartResult.Started -> {
                phase = Phase.RUNNING
                lastSegmentRemaining = req.durationMillis
                message = null; event = null
                true
            }
            is StartResult.Rejected -> {
                phase = if (segmentIndex == 0 && resumeMillis == null) Phase.READY else Phase.PAUSED
                if (phase == Phase.PAUSED && resumeMillis == null) resumeMillis = base.durationMillis
                message = "cannot start: ${r.reason}"; event = Event.CannotStart(r)
                false
            }
        }
    }

    private fun enterStep(index: Int, nowMillis: Long, keepMessage: Boolean = false) {
        stepIndex = index
        phase = Phase.READY
        plan = emptyList()
        segmentIndex = 0
        resumeMillis = null
        heatWaiting = false; heatWaited = 0; weighHeldSince = null
        addedMillis = 0
        heavyKnead = false
        if (!keepMessage) { message = null; event = null }
        tareWanted = currentStep is Step.Weigh
        if (tareWanted && machine.requestTare(nowMillis)) tareWanted = false
    }

    private fun describe(r: StopReason?, detail: String?): String = when (r) {
        StopReason.USER -> "stopped by user"
        StopReason.COMM_LOST -> "lost contact with the power board"
        StopReason.LID_OPENED -> "lid opened"
        StopReason.BOARD_ERROR -> "board error ${detail ?: ""}".trim()
        StopReason.MAX_RUNTIME -> "maximum run time reached"
        StopReason.COMPLETED, null -> "unknown"
    }
}
