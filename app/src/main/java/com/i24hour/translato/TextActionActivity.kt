package com.i24hour.translato

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings

/** Receives text from the selection menu or share sheet and hands it to the bubble. */
class TextActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = (intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT))
            ?.take(10_000)?.toString() // Longer text is not translated, and huge extras crash the call.
        val watcher = CopyWatcherService.instance
        if (watcher != null) {
            if (!text.isNullOrBlank()) watcher.translate(text)
        } else if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else if (!text.isNullOrBlank()) {
            BubbleService.start(this, text)
        }
        finish()
    }
}
