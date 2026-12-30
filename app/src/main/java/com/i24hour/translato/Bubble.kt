package com.i24hour.translato

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.ImageView
import kotlin.math.abs

/** The floating bubble and the panel it opens. [windowType] depends on the service showing it. */
class Bubble(
    private val context: Context,
    private val engine: TranslationEngine,
    private val windowType: Int,
    private val onPanelClosed: () -> Unit = {},
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private var panel: TranslationPanel? = null
    private var panelOpenAtTouchDown = false

    /** Translated on tap. When null, the panel reads the clipboard instead. */
    private var text: String? = null

    val isShown get() = view != null
    val isPanelOpen get() = panel != null

    fun show(text: String? = null) {
        this.text = text
        if (view == null) addView()
    }

    fun hide() {
        view?.let(windowManager::removeView)
        view = null
    }

    fun dismiss() {
        panel?.close()
        hide()
    }

    /** After rotation or a theme change: rebuild so the bubble cannot end up off screen. */
    fun refresh() {
        panel?.close()
        if (view != null) {
            hide()
            addView()
        }
    }

    fun openPanel(text: String?) {
        panel?.close()
        val themed = ContextThemeWrapper(context, R.style.Theme_Translato)
        panel = TranslationPanel(themed, windowManager, windowType, engine, text) { closed ->
            if (panel === closed) {
                panel = null
                onPanelClosed()
            }
        }.also { it.show() }
    }

    private fun addView() {
        val size = (52 * context.resources.displayMetrics.density).toInt()
        val bubble = ImageView(context).apply {
            setImageResource(R.drawable.ic_bubble)
            contentDescription = context.getString(R.string.bubble_description)
            alpha = 0.9f
            setOnClickListener {
                if (panelOpenAtTouchDown) panel?.close() else openPanel(text)
                panelOpenAtTouchDown = false
            }
        }
        val screen = context.resources.displayMetrics
        val params = LayoutParams(
            size, size, windowType, LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screen.widthPixels - size
            y = screen.heightPixels / 3
        }
        makeDraggable(bubble, params)
        windowManager.addView(bubble, params)
        view = bubble
    }

    @SuppressLint("ClickableViewAccessibility") // Taps go through performClick().
    private fun makeDraggable(view: View, params: LayoutParams) {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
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
                        val screen = context.resources.displayMetrics
                        params.x = (startX + dx.toInt()).within(screen.widthPixels - params.width)
                        params.y = (startY + dy.toInt()).within(screen.heightPixels - params.height)
                        update(view, params)
                    }
                }
                MotionEvent.ACTION_UP -> if (dragging) snapToEdge(view, params) else view.performClick()
                MotionEvent.ACTION_CANCEL -> if (dragging) snapToEdge(view, params)
            }
            true
        }
    }

    private fun snapToEdge(view: View, params: LayoutParams) {
        val maxX = context.resources.displayMetrics.widthPixels - params.width
        params.x = if (params.x > maxX / 2) maxX else 0
        update(view, params)
    }

    /** The bubble may have timed out in the middle of a drag. */
    private fun update(dragged: View, params: LayoutParams) {
        if (dragged === view) windowManager.updateViewLayout(dragged, params)
    }

    private fun Int.within(max: Int) = coerceIn(0, max.coerceAtLeast(0))
}
