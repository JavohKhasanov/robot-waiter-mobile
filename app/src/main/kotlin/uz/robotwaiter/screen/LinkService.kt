package uz.robotwaiter.screen

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Keeps the robot link open in the background: CarPad or the system may
 * take the screen, the link must stay. Reconnects after 1, 2, 5, 10 and
 * then every 30 s; a refused key stops it until the robot is paired again.
 */
class LinkService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var client: LinkClient? = null
    private var failures = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.link_channel), NotificationManager.IMPORTANCE_LOW))
        }
        val n = notification()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(NOTE_ID, n)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        connect()
        return START_STICKY
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        client?.stop()
        client = null
        LinkState.set(LinkState.Phase.OFF)
        super.onDestroy()
    }

    private fun connect() {
        main.removeCallbacksAndMessages(null)
        client?.stop()
        val shell = Shell(this)
        val address = shell.address
        val key = shell.linkKey
        if (address == null || key == null) {
            LinkState.set(LinkState.Phase.OFF)
            stopSelf()
            return
        }
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val c = LinkClient(address.link, key, shell.robotApi, version) { refused ->
            main.post { closed(refused) }
        }
        client = c
        c.start()
        // A link that stays up a while resets the backoff.
        main.postDelayed({ if (LinkState.phase == LinkState.Phase.CONNECTED) failures = 0 }, 60_000)
    }

    private fun closed(refused: Boolean) {
        client = null
        if (refused) {
            stopSelf() // the key was revoked or replaced: pair again
            return
        }
        val delay = BACKOFF_MS[minOf(failures, BACKOFF_MS.size - 1)]
        failures++
        main.postDelayed({ connect() }, delay)
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, ScreenActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.link_notification))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "link"
        private const val NOTE_ID = 1
        private val BACKOFF_MS = longArrayOf(1_000, 2_000, 5_000, 10_000, 30_000)

        /** Starts the link if this robot is paired; harmless to call again. */
        fun start(context: Context) {
            val shell = Shell(context)
            if (shell.address == null || shell.linkKey == null) return
            val i = Intent(context, LinkService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        }

        // Lint takes the Intent for a lambda; stopService matches it by component.
        @SuppressLint("ImplicitSamInstance")
        fun stop(context: Context) {
            context.stopService(Intent(context, LinkService::class.java))
        }
    }
}
