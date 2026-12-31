package dev.voidfemme.hone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder

/** Keeps the wiki's door open while Hone is behind something else. It says so in a notification, which can also close it. */
class WikiService : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == STOP) { Wiki.of(this).prefs.wikiOn = false; close(); return START_NOT_STICKY }
        val m = getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(CHANNEL, "Wiki sync", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        fun go(to: Intent, service: Boolean) = if (service) PendingIntent.getService(this, 1, to, PendingIntent.FLAG_IMMUTABLE) else PendingIntent.getActivity(this, 0, to, PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome).setContentTitle("Your computer can sync with Hone")
            .setContentText("Only computers you paired.").setOngoing(true).setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(go(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), false))
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_launcher_monochrome), "Stop", go(Intent(this, WikiService::class.java).setAction(STOP), true)).build()).build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        // making the key the first time takes a moment, and opening a port isn't for the screen's thread
        val w = Wiki.of(this)
        Thread({ runCatching { w.start() }.onFailure { android.util.Log.w("Hone", "wiki", it) }; android.os.Handler(mainLooper).post { w.changed() } }, "hone-link-start").start()
        // brought back without Hone in front it may not call itself a foreground service, so it isn't: Hone starts it when it opens
        return START_NOT_STICKY
    }

    private fun close() { Wiki.now?.stop(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onDestroy() { Wiki.now?.stop(); super.onDestroy() }

    companion object {
        private const val CHANNEL = "wiki"; private const val STOP = "stop"
        /** From a page that is in front: Android lets no other start it. */
        fun start(c: Context) { runCatching { c.startForegroundService(Intent(c, WikiService::class.java)) }.onFailure { android.util.Log.w("Hone", "wiki", it) } }
        fun stop(c: Context) { c.stopService(Intent(c, WikiService::class.java)) }
    }
}
