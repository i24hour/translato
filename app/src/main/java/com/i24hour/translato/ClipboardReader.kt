package com.i24hour.translato

import android.content.ClipboardManager
import android.view.View

/**
 * Reads the copied text on behalf of [view], whose window must have input focus: since
 * Android 10 nobody else may read the clipboard. Access can still be refused for a moment
 * after focus arrives, so this tries a few times before reporting null.
 */
fun ClipboardManager.readText(view: View, attemptsLeft: Int = 4, onText: (String?) -> Unit) {
    if (!view.isAttachedToWindow) return
    val text = primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(view.context)
    when {
        !text.isNullOrBlank() -> onText(text.toString())
        attemptsLeft > 0 -> view.postDelayed({ readText(view, attemptsLeft - 1, onText) }, 80)
        else -> onText(null)
    }
}
