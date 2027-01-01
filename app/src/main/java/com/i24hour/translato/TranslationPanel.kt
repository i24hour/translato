package com.i24hour.translato

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import android.widget.TextView
import java.util.Locale

/**
 * The card showing a translation.
 *
 * Since Android 10 only the app holding input focus may read the clipboard. The bubble
 * never has focus, but this window takes it when it opens, so the clipboard is read once
 * focus arrives.
 */
class TranslationPanel(
    private val context: Context,
    private val windowManager: WindowManager,
    private val windowType: Int,
    private val engine: TranslationEngine,
    private val givenText: String?,
    private val onClosed: (TranslationPanel) -> Unit,
) {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private val root = Root(context)
    private val header: TextView
    private val original: TextView
    private val translation: TextView
    private val note: TextView
    private val copy: View
    private val retry: View
    private var open = false
    private var clipboardRequested = false

    init {
        LayoutInflater.from(context).inflate(R.layout.panel, root)
        header = root.findViewById(R.id.header)
        original = root.findViewById(R.id.original)
        translation = root.findViewById(R.id.translation)
        note = root.findViewById(R.id.note)
        copy = root.findViewById(R.id.copy)
        retry = root.findViewById(R.id.retry)
        root.findViewById<View>(R.id.close).setOnClickListener { close() }
    }

    fun show() {
        val params = LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT,
            windowType,
            LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM }
        windowManager.addView(root, params)
        open = true
        givenText?.let(::translate)
    }

    fun close() {
        if (!open) return
        open = false
        windowManager.removeView(root)
        onClosed(this)
    }

    private fun onFocused() {
        if (givenText != null || clipboardRequested) return
        clipboardRequested = true
        clipboard.readText(root) { text ->
            if (text != null) translate(text) else showMessage(R.string.nothing_copied)
        }
    }

    private fun translate(raw: String) {
        val text = raw.trim().take(MAX_LENGTH)
        original.text = text
        original.visibility = View.VISIBLE
        retry.visibility = View.GONE
        copy.visibility = View.GONE
        note.visibility = View.GONE
        showMessage(R.string.translating)
        engine.translate(text) { result -> if (open) showResult(text, result) }
    }

    private fun showResult(text: String, result: Result) {
        when (result) {
            is Result.Translated -> {
                // Empty when the language is not known.
                val language = Locale.forLanguageTag(result.language).getDisplayLanguage(Locale.ENGLISH)
                header.text =
                    if (language.isEmpty()) context.getString(R.string.to_english)
                    else context.getString(R.string.language_to_english, language)
                result.fallback?.let {
                    note.setText(it.message())
                    note.visibility = View.VISIBLE
                }
                translation.text = result.text
                copy.visibility = View.VISIBLE
                copy.setOnClickListener {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Translation", result.text))
                    close()
                }
            }
            Result.AlreadyEnglish -> showMessage(R.string.already_english)
            Result.UnknownLanguage -> showMessage(R.string.unknown_language)
            Result.Failed -> {
                showMessage(R.string.failed)
                retry.visibility = View.VISIBLE
                retry.setOnClickListener { translate(text) }
            }
        }
    }

    private fun DeepSeekException.Reason.message() = when (this) {
        DeepSeekException.Reason.BAD_KEY -> R.string.fallback_bad_key
        DeepSeekException.Reason.NO_BALANCE -> R.string.fallback_no_balance
        DeepSeekException.Reason.BUSY -> R.string.fallback_busy
        DeepSeekException.Reason.UNAVAILABLE -> R.string.fallback_unavailable
    }

    private fun showMessage(message: Int) {
        header.setText(R.string.app_name)
        translation.setText(message)
    }

    @SuppressLint("ViewConstructor")
    private inner class Root(context: Context) : FrameLayout(context) {
        override fun onWindowFocusChanged(hasFocus: Boolean) {
            super.onWindowFocusChanged(hasFocus)
            if (hasFocus) onFocused()
        }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                // Posted, so the bubble still sees the panel as open when that touch lands on it.
                postDelayed({ close() }, 150)
                return true
            }
            return super.dispatchTouchEvent(event)
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) close()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }

    private companion object {
        const val MAX_LENGTH = 5000
    }
}
