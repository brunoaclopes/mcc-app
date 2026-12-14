package mcc.machine

/**
 * Two light-ring cues the app adds on top of its base states, decided here (no Android) so they can be tested:
 * the last seconds of a timed run, and a bowl that is still hot after a run. Call [update] on every loop tick.
 */
class LedCues(
    private val countdownMillis: Long = 10_000,
    private val hotC: Int = 50,
) {
    enum class Cue { NONE, COUNTDOWN, HOT_BOWL }

    private var wasRunning = false
    /**
     * Set when a run ends with the bowl at [hotC] or more; cleared once it cools below that, the lid opens (someone
     * is dealing with it) or another run starts. Only a run sets it: a bowl warmed by the last run, not by a sensor
     * reading after a restart, and once cleared it stays clear, so a reading hovering at the threshold never flickers.
     */
    private var hot = false

    fun update(s: MachineSnapshot): Cue =
        update(s.running, s.request, s.remainingMillis, s.lastFrame?.temperatureStepC, s.lastFrame?.lidOpen == true)

    fun update(running: Boolean, request: RunRequest?, remainingMillis: Long, bowlC: Int?, lidOpen: Boolean): Cue {
        if (running) hot = false
        else if (wasRunning && bowlC != null && bowlC >= hotC) hot = true
        else if (hot && (lidOpen || bowlC != null && bowlC < hotC)) hot = false
        wasRunning = running
        return when {
            running && countingDown(request, remainingMillis) -> Cue.COUNTDOWN
            hot -> Cue.HOT_BOWL
            else -> Cue.NONE
        }
    }

    /**
     * Only a timed run long enough for the end to be news: not an open (stopwatch) run, whose "remaining" is the
     * safety limit, not turbo (it has its own strobe and lasts 10 s at most) and not a short pulse.
     */
    private fun countingDown(r: RunRequest?, remainingMillis: Long) =
        r != null && !r.open && r.mode != RunMode.TURBO && r.durationMillis > 2 * countdownMillis &&
            remainingMillis in 1..countdownMillis
}
