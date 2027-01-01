package com.i24hour.translato

import android.accessibilityservice.AccessibilityService
import android.content.ClipboardManager
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent

/**
 * Shows the bubble only after Chinese text is copied.
 *
 * Android does not tell apps about copies made elsewhere. This service notices the
 * clipboard preview that Android 13+ shows after every copy or, on other phones, the Copy
 * button or a "Copied" message. It then opens an invisible window for an instant, because
 * only a focused window may read the clipboard. It cannot read screen contents: that
 * capability is not requested in res/xml/copy_watcher.xml.
 */
class CopyWatcherService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val checkClipboard = Runnable { openProbe() }
    private val hideBubble = Runnable { if (!bubble.isPanelOpen) bubble.hide() }
    private val closeProbe = Runnable { removeProbe() }

    private lateinit var windowManager: WindowManager
    private lateinit var clipboard: ClipboardManager
    private lateinit var engine: TranslationEngine
    private lateinit var bubble: Bubble
    private var probe: View? = null

    /** Text of the system popup that caused the pending check, if that was the cause. */
    private var preview: List<String>? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
        clipboard = getSystemService(ClipboardManager::class.java)
        engine = BubbleService.engineFactory(this)
        bubble = Bubble(this, engine, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) { bubble.hide() }
    }

    public override fun onServiceConnected() {
        instance = this
        // The always-visible bubble would defeat the purpose.
        BubbleService.stop(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName == packageName) return
        val labels = event.text + listOfNotNull(event.contentDescription)
        // "Translato pasted from your clipboard": Android announcing our own check.
        if (labels.any { getString(R.string.app_name) in it }) return
        val fromSystemUi = event.packageName == SYSTEM_UI &&
            event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val chinese = labels.map { it.toString() }.filter { Script.languageOf(it) == "zh" }
        when {
            event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ->
                if (CopySignal.isCopyButton(labels, getString(android.R.string.copy))) check(null)
            CopySignal.isCopyNotice(labels) -> check(null)
            // Probably the clipboard preview, but the notification shade reports its text too.
            fromSystemUi && chinese.isNotEmpty() -> check(chinese)
            // Perhaps a preview of something that is not Chinese.
            fromSystemUi && bubble.isShown -> check(null)
        }
    }

    private fun check(preview: List<String>?) {
        if (bubble.isPanelOpen) return
        this.preview = preview
        // Several signals can follow one copy, and the click comes before the copy itself.
        handler.removeCallbacks(checkClipboard)
        handler.postDelayed(checkClipboard, 250)
    }

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bubble.refresh()
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        removeProbe()
        bubble.dismiss()
        engine.close()
        super.onDestroy()
    }

    fun translate(text: String) = bubble.openPanel(text)

    private fun openProbe() {
        if (probe != null || bubble.isPanelOpen) return
        val view = object : View(this) {
            private var asked = false
            override fun onWindowFocusChanged(hasFocus: Boolean) {
                super.onWindowFocusChanged(hasFocus)
                if (!hasFocus || asked) return
                asked = true
                clipboard.readText(this) { text ->
                    removeProbe()
                    onClipboard(text)
                }
            }
        }
        val params = LayoutParams(
            1, 1, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // ALT_FOCUSABLE_IM keeps an open keyboard in place.
            LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or
                LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        windowManager.addView(view, params)
        probe = view
        // Never hold on to focus if something goes wrong.
        handler.postDelayed(closeProbe, 1500)
    }

    private fun removeProbe() {
        handler.removeCallbacks(closeProbe)
        probe?.let(windowManager::removeView)
        probe = null
    }

    private fun onClipboard(text: String?) {
        // Some other system popup in Chinese: the clipboard is old news.
        if (preview?.none { CopySignal.isPreviewOf(it, text.orEmpty()) } == true) return
        handler.removeCallbacks(hideBubble)
        if (text != null && Script.languageOf(text) == "zh") {
            bubble.show(text)
            handler.postDelayed(hideBubble, VISIBLE_MS)
        } else {
            bubble.hide()
        }
    }

    companion object {
        const val VISIBLE_MS = 15_000L
        private const val SYSTEM_UI = "com.android.systemui"

        /** Set while the service is switched on. */
        var instance: CopyWatcherService? = null
            private set
    }
}
