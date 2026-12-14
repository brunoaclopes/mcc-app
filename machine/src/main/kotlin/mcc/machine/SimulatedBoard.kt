package mcc.machine

/**
 * A stand-in for the power board, so the machine app runs on an emulator (development, screenshots, demos). It reads
 * the command frames the app writes every 100 ms and answers with status frames every 500 ms, as the real board
 * does: motor state, reverse, a bowl that heats towards the set level and cools when off, the scale (0 while the
 * motor runs, like the real one), the lid and tare.
 *
 * Never used on the machine: MachineService only picks it in a debug build running on an emulator. The person
 * testing plays the kitchen with [lidOpen] and [contentGrams] (an adb broadcast, see docs/EMULATOR.md).
 */
class SimulatedBoard(startMillis: Long = 0L) {
    @Volatile var lidOpen = false
    /** Everything on the scale above the empty bowl, in grams. */
    @Volatile var contentGrams = 0
    /** A board error to report (0: none); see [BoardError]. */
    @Volatile var errorCode = 0
    /** Heating and cooling this many times faster than the real bowl, to try long recipes quickly. */
    @Volatile var speedUp = 1.0

    private var cmd = TxCommand.STOP
    private var tareOffset = 0
    private var bowlC = AMBIENT_C
    private var lastStep = startMillis
    private var lastFrame = Long.MIN_VALUE
    private var lastGrams = Int.MIN_VALUE
    private var gramsSince = startMillis

    /** A command frame from the app; anything that doesn't decode is ignored, as the board does. */
    @Synchronized fun onCommand(frame: ByteArray) {
        val c = TxCommand.decode(frame) ?: return
        if (c.tare) tareOffset = contentGrams
        cmd = c
    }

    /** The next status frame when one is due (every [FRAME_MILLIS]), else null. */
    @Synchronized fun poll(nowMillis: Long): ByteArray? {
        step(nowMillis)
        if (lastFrame != Long.MIN_VALUE && nowMillis - lastFrame < FRAME_MILLIS) return null
        lastFrame = nowMillis
        return frame(nowMillis)
    }

    private val running get() = cmd.command != WorkCommand.OFF && cmd.command != WorkCommand.SLEEP && !lidOpen && errorCode == 0
    private val targetC get() = if (running) TemperatureTable.celsius(cmd.temperatureLevel) else 0

    private fun step(now: Long) {
        val dt = (now - lastStep).coerceAtLeast(0) / 1000.0 * speedUp
        lastStep = now
        // the heater holds the set temperature; above it (or off) the bowl cools towards the room
        bowlC = if (targetC > 0 && bowlC <= targetC) minOf(targetC.toDouble(), bowlC + HEAT_C_PER_S * dt)
        else maxOf(maxOf(AMBIENT_C, targetC.toDouble()), bowlC - COOL_C_PER_S * dt)
    }

    private fun frame(now: Long): ByteArray {
        val f = ByteArray(Protocol.RX_LEN)
        val motor = running && (cmd.speedLevel > 0 || cmd.command == WorkCommand.TURBO || cmd.command == WorkCommand.KNEAD)
        val heat = running && cmd.temperatureLevel > 0
        val state = when {
            !running -> 0
            cmd.command == WorkCommand.TURBO -> 3
            motor -> 1
            heat -> 2
            else -> 1
        }
        val grams = if (running) 0 else contentGrams - tareOffset
        if (grams != lastGrams) { lastGrams = grams; gramsSince = now }
        val stable = now - gramsSince >= STABLE_MILLIS
        var b3 = state
        if (stable) b3 = b3 or 0x04
        if (running && cmd.reverse) b3 = b3 or 0x08
        if (errorCode != 0) b3 = b3 or 0x10
        if (heat && bowlC >= targetC - 2) b3 = b3 or 0x20
        if (lidOpen) b3 = b3 or 0x80
        val step = TemperatureTable.CELSIUS.lastOrNull { it in 1..bowlC.toInt() } ?: 0
        f[0] = Protocol.START.toByte(); f[1] = Protocol.RX_LEN.toByte(); f[2] = Protocol.RX_CODE.toByte()
        f[3] = b3.toByte()
        f[4] = (if (running) when (cmd.command) { WorkCommand.STEAM -> 3; WorkCommand.TOAST -> 4; WorkCommand.KNEAD -> 5; else -> 0 } else 0).toByte()
        f[5] = errorCode.toByte()
        f[6] = (if (running) cmd.speedLevel else 0).toByte()
        val rpm = if (motor) cmd.speedLevel * 1000 else 0
        f[7] = (rpm shr 8).toByte(); f[8] = rpm.toByte()
        f[11] = (if (running) cmd.temperatureLevel else 0).toByte()
        f[14] = (step shr 8).toByte(); f[15] = step.toByte()
        f[16] = (grams shr 24).toByte(); f[17] = (grams shr 16).toByte(); f[18] = (grams shr 8).toByte(); f[19] = grams.toByte()
        f[20] = (FIRMWARE shr 8).toByte(); f[21] = FIRMWARE.toByte()
        f[25] = Protocol.checksum(f, 25).toByte()
        f[26] = Protocol.END.toByte()
        return f
    }

    /** The bowl's simulated temperature, for tests. */
    val bowlCelsius: Double @Synchronized get() = bowlC

    companion object {
        const val FRAME_MILLIS = 500L
        const val STABLE_MILLIS = 1_000L
        const val FIRMWARE = 4921
        const val AMBIENT_C = 22.0
        /** About what the real bowl does with a litre of water: 4 minutes from cold to 100 °C. */
        const val HEAT_C_PER_S = 0.35
        const val COOL_C_PER_S = 0.05
    }
}
