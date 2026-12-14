package mcc.machine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The controller driven against [SimulatedBoard] the way MachineService wires them: TX every 100 ms, RX as it comes. */
class SimulatedBoardTest {
    private val stops = ArrayList<StopReason>()
    private val board = SimulatedBoard()
    private val c = MachineController(SafetyLimits()) { r, _ -> stops.add(r) }
    private var now = 0L

    private fun run(millis: Long) {
        val end = now + millis
        while (now < end) {
            board.onCommand(c.tick(now))
            board.poll(now)?.let { c.onBytes(it, it.size, now) }
            now += 100
        }
    }

    @Test fun framesParseAndReportFirmware() {
        run(1_000)
        val f = assertNotNull(c.snapshot(now).lastFrame)
        assertEquals(SimulatedBoard.FIRMWARE, f.firmwareVersion)
        assertTrue(c.snapshot(now).connected)
    }

    @Test fun scaleTareAndHeating() {
        run(2_000)
        assertTrue(c.setEmptyBowlReference(now))
        board.contentGrams = 800
        run(2_000)
        assertEquals(800, c.snapshot(now).contentGrams)
        assertIs<StartResult.Started>(c.start(RunRequest(2, 100, 10 * 60_000), now))
        board.speedUp = 10.0
        run(60_000)
        val f = c.snapshot(now).lastFrame!!
        assertTrue(f.running)
        assertEquals(0, f.weightGrams, "the scale reads 0 while the motor runs")
        assertTrue(f.temperatureStepC >= 100, "bowl at ${board.bowlCelsius} °C")
        c.stop(now)
        run(3_000)
        assertTrue(c.requestTare(now))
        run(3_000)
        assertEquals(0, c.snapshot(now).scaleGrams)
        assertEquals(800, c.snapshot(now).contentGrams, "the content survives a tare")
    }

    @Test fun openingTheLidStops() {
        run(1_000)
        assertIs<StartResult.Started>(c.start(RunRequest(4, 0, 60_000), now))
        run(2_000)
        board.lidOpen = true
        run(1_000)
        assertEquals(listOf(StopReason.LID_OPENED), stops)
        assertIs<StartResult.Rejected>(c.start(RunRequest(4, 0, 60_000), now))
    }

    @Test fun runCompletesAndCools() {
        run(1_000)
        assertIs<StartResult.Started>(c.start(RunRequest(1, 0, 5_000), now))
        run(7_000)
        assertEquals(listOf(StopReason.COMPLETED), stops)
        assertTrue(!c.snapshot(now).lastFrame!!.running)
    }
}
