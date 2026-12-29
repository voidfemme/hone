package dev.voidfemme.hone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler

/**
 * Tells the page when the time it shows has moved on: at each whole minute, or each whole second, by the
 * device's clock, for as long as the page is in front ([awake]) and something on it needs that ([every]).
 * Each wait is worked out from the clock again, so a late one makes nothing later. The clock being set, or
 * the tablet being taken to another time zone, counts too.
 */
class Ticker(private val context: Context, private val handler: Handler, private val now: () -> Long, private val tick: () -> Unit) {
    enum class Every(val ms: Long) { SECOND(1000), MINUTE(60_000) }

    var every: Every? = null
        set(v) { if (v != field) { field = v; set() } }
    var awake = false
        set(v) { if (v != field) { field = v; set() } }
    /** Whether it is going. */
    var going = false
        private set

    private val next = Runnable { tick(); later() }
    private val changed = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { handler.removeCallbacks(next); tick(); later() } }

    private fun later() { every?.takeIf { going }?.let { e -> handler.postDelayed(next, e.ms - Math.floorMod(now(), e.ms)) } }

    private fun set() {
        val on = awake && every != null
        handler.removeCallbacks(next)
        // only Android itself can send these, so nothing is said about who else may
        if (on && !going) context.registerReceiver(changed, IntentFilter(Intent.ACTION_TIME_CHANGED).apply { addAction(Intent.ACTION_TIMEZONE_CHANGED) })
        if (!on && going) context.unregisterReceiver(changed)
        going = on
        later()
    }
}
