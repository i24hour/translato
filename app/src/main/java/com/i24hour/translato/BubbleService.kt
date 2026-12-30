package com.i24hour.translato

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.ImageView
import kotlin.math.abs

/** Keeps the floating bubble on screen and opens the translation panel. */
class BubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var engine: TranslationEngine
    private var bubble: View? = null
    private var panel: TranslationPanel? = null
    private var panelOpenAtTouchDown = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
        engine = engineFactory()
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val started = runCatching { goForeground() }.isSuccess
        if (!started || intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (bubble == null) addBubble()
        intent?.getStringExtra(EXTRA_TEXT)?.let(::openPanel)
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Rotation or a theme change: rebuild so the bubble cannot end up off screen.
        if (bubble != null) {
            panel?.close()
            removeBubble()
            addBubble()
        }
    }

    override fun onDestroy() {
        isRunning = false
        panel?.close()
        removeBubble()
        engine.close()
        super.onDestroy()
    }

    /** With no [text], the panel translates whatever is on the clipboard. */
    private fun openPanel(text: String?) {
        panel?.close()
        val context = ContextThemeWrapper(this, R.style.Theme_Translato)
        panel = TranslationPanel(context, windowManager, engine, text) { closed ->
            if (panel === closed) panel = null
        }.also { it.show() }
    }

    private fun addBubble() {
        val size = dp(52)
        val view = ImageView(this).apply {
            setImageResource(R.drawable.ic_bubble)
            contentDescription = getString(R.string.bubble_description)
            alpha = 0.9f
            setOnClickListener {
                if (panelOpenAtTouchDown) panel?.close() else openPanel(null)
                panelOpenAtTouchDown = false
            }
        }
        val params = LayoutParams(
            size, size,
            LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - size
            y = resources.displayMetrics.heightPixels / 3
        }
        makeDraggable(view, params)
        windowManager.addView(view, params)
        bubble = view
    }

    private fun removeBubble() {
        bubble?.let(windowManager::removeView)
        bubble = null
    }

    @SuppressLint("ClickableViewAccessibility") // Taps go through performClick().
    private fun makeDraggable(view: View, params: LayoutParams) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    panelOpenAtTouchDown = panel != null
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) dragging = true
                    if (dragging) {
                        val screen = resources.displayMetrics
                        params.x = (startX + dx.toInt()).within(screen.widthPixels - params.width)
                        params.y = (startY + dy.toInt()).within(screen.heightPixels - params.height)
                        windowManager.updateViewLayout(view, params)
                    }
                }
                MotionEvent.ACTION_UP -> if (dragging) snapToEdge(view, params) else view.performClick()
                MotionEvent.ACTION_CANCEL -> if (dragging) snapToEdge(view, params)
            }
            true
        }
    }

    private fun snapToEdge(view: View, params: LayoutParams) {
        val maxX = resources.displayMetrics.widthPixels - params.width
        params.x = if (params.x > maxX / 2) maxX else 0
        windowManager.updateViewLayout(view, params)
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

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun Int.within(max: Int) = coerceIn(0, max.coerceAtLeast(0))

    companion object {
        private const val CHANNEL = "bubble"
        private const val ACTION_STOP = "com.i24hour.translato.STOP"
        private const val EXTRA_TEXT = "text"

        var isRunning = false
            private set

        /** Replaced in tests. */
        internal var engineFactory: () -> TranslationEngine = ::MlKitEngine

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
