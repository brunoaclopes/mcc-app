package mcc.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import android.util.Log
import mcc.machine.SimulatedBoard

/**
 * The power board simulated in the app, for development on an emulator (docs/EMULATOR.md). Only an emulator build
 * (`-PmccEmulator`, never a release) running on an emulator uses it; on the machine the serial port is always used.
 */
class SimulatedPort(private val board: SimulatedBoard) : BoardPort {
    @Volatile private var closed = false

    override fun read(buf: ByteArray): Int {
        val until = SystemClock.elapsedRealtime() + 200
        while (!closed) {
            val f = board.poll(SystemClock.elapsedRealtime())
            if (f != null) { f.copyInto(buf, 0, 0, minOf(f.size, buf.size)); return minOf(f.size, buf.size) }
            if (SystemClock.elapsedRealtime() >= until) return 0
            try { Thread.sleep(20) } catch (_: InterruptedException) { return -1 }
        }
        return -1
    }

    override fun write(frame: ByteArray) = board.onCommand(frame)

    override fun close() { closed = true }

    companion object {
        const val ACTION = "mcc.app.SIM"
        private const val TAG = "mcc.sim"

        /** One board for the app's life, so the bowl stays hot and the scale keeps its content across reconnects. */
        val board by lazy { SimulatedBoard(SystemClock.elapsedRealtime()) }

        val enabled: Boolean get() = BuildConfig.SIMULATED_BOARD && isEmulator

        private val isEmulator get() = Build.HARDWARE in setOf("ranchu", "goldfish") || Build.FINGERPRINT.startsWith("generic")

        /**
         * Lets the person testing play the kitchen:
         * `adb shell am broadcast -a mcc.app.SIM --ez lid true --ei grams 800 --ei error 0 --ef speedUp 10`.
         */
        fun register(context: Context): BroadcastReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.hasExtra("lid")) board.lidOpen = i.getBooleanExtra("lid", false)
                if (i.hasExtra("grams")) board.contentGrams = i.getIntExtra("grams", 0)
                if (i.hasExtra("error")) board.errorCode = i.getIntExtra("error", 0)
                if (i.hasExtra("speedUp")) board.speedUp = i.getFloatExtra("speedUp", 1f).toDouble().coerceIn(0.1, 100.0)
                Log.i(TAG, "lid open ${board.lidOpen}, ${board.contentGrams} g, error ${board.errorCode}, ×${board.speedUp}, bowl ${board.bowlCelsius.toInt()} °C")
            }
        }.also { context.registerReceiver(it, IntentFilter(ACTION)) }
    }
}
