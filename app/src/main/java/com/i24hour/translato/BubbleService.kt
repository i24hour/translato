package com.i24hour.translato

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager.LayoutParams

/** Keeps the bubble on screen all the time. [CopyWatcherService] is the on-demand alternative. */
class BubbleService : Service() {

    private lateinit var engine: TranslationEngine
    private lateinit var bubble: Bubble

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        engine = engineFactory(this)
        bubble = Bubble(this, engine, LayoutParams.TYPE_APPLICATION_OVERLAY)
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val started = runCatching { goForeground() }.isSuccess
        if (!started || intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        bubble.show()
        intent?.getStringExtra(EXTRA_TEXT)?.let(bubble::openPanel)
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bubble.refresh()
    }

    override fun onDestroy() {
        isRunning = false
        bubble.dismiss()
        engine.close()
        super.onDestroy()
    }

    private fun goForeground() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, BubbleService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, getString(R.string.turn_off), stop).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
    }

    companion object {
        private const val CHANNEL = "bubble"
        private const val ACTION_STOP = "com.i24hour.translato.STOP"
        private const val EXTRA_TEXT = "text"

        var isRunning = false
            private set

        /** Replaced in tests. */
        internal var engineFactory: (Context) -> TranslationEngine = { DefaultEngine(it) }

        fun start(context: Context, text: String? = null) {
            context.startForegroundService(
                Intent(context, BubbleService::class.java).putExtra(EXTRA_TEXT, text)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BubbleService::class.java))
        }
    }
}
