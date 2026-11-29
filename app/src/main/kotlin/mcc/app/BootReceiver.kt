package mcc.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

/**
 * Opens the app when the tablet has started (Settings → "Open at startup", on by default), while the Home button keeps
 * opening whichever launcher the user chose. It waits a few seconds so it lands on top of apps that also open at boot.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED || !Prefs(context).openAtBoot) return
        val app = context.applicationContext
        val pending = goAsync()
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            } catch (e: Exception) {
                android.util.Log.w("mcc", "open at boot failed", e)
            } finally {
                pending.finish()
            }
        }, DELAY_MS)
    }

    companion object { const val DELAY_MS = 5_000L }
}
