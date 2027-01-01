package com.i24hour.translato

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var toggle: Button
    private lateinit var status: TextView
    private lateinit var pack: TextView
    private lateinit var auto: Button
    private lateinit var autoStatus: TextView
    private lateinit var alwaysSection: View
    private lateinit var engine: TranslationEngine
    private lateinit var keys: KeyStore
    private lateinit var keyInput: EditText
    private lateinit var keyStatus: TextView
    private lateinit var keySave: Button
    private lateinit var keyGet: Button
    private var packReady = false
    private var packLoading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        toggle = findViewById(R.id.toggle)
        status = findViewById(R.id.status)
        pack = findViewById(R.id.pack)
        auto = findViewById(R.id.auto)
        autoStatus = findViewById(R.id.auto_status)
        alwaysSection = findViewById(R.id.always_section)
        engine = BubbleService.engineFactory(this)
        keys = KeyStore(this)
        keyInput = findViewById(R.id.key_input)
        keyStatus = findViewById(R.id.key_status)
        keySave = findViewById(R.id.key_save)
        keyGet = findViewById(R.id.key_get)

        toggle.setOnClickListener { onToggle() }
        auto.setOnClickListener { onAutoToggle() }
        pack.setOnClickListener { downloadPack() }
        keySave.setOnClickListener { if (keys.key == null) saveKey() else removeKey() }
        keyGet.setOnClickListener { openKeyPage() }
        renderKey()
        downloadPack()

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    override fun onResume() {
        super.onResume()
        render(BubbleService.isRunning)
    }

    override fun onDestroy() {
        engine.close()
        super.onDestroy()
    }

    private fun onToggle() {
        when {
            !Settings.canDrawOverlays(this) -> startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            BubbleService.isRunning -> {
                BubbleService.stop(this)
                render(running = false)
            }
            else -> {
                BubbleService.start(this)
                render(running = true)
            }
        }
    }

    private fun onAutoToggle() {
        val watcher = CopyWatcherService.instance
        if (watcher == null) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } else {
            watcher.disableSelf()
            render(running = false, watching = false)
        }
    }

    private fun render(running: Boolean, watching: Boolean = CopyWatcherService.instance != null) {
        auto.setText(if (watching) R.string.turn_off else R.string.auto_turn_on)
        autoStatus.setText(if (watching) R.string.auto_on else R.string.auto_off)
        alwaysSection.visibility = if (watching) View.GONE else View.VISIBLE

        val allowed = Settings.canDrawOverlays(this)
        toggle.setText(
            when {
                !allowed -> R.string.allow_overlay
                running -> R.string.turn_off
                else -> R.string.turn_on
            }
        )
        status.setText(
            when {
                !allowed -> R.string.status_permission
                running -> R.string.status_on
                else -> R.string.status_off
            }
        )
    }

    private fun renderKey() {
        val saved = keys.key != null
        keyStatus.setText(if (saved) R.string.key_on else R.string.key_off)
        keySave.setText(if (saved) R.string.key_remove else R.string.key_save)
        keyInput.visibility = if (saved) View.GONE else View.VISIBLE
        keyGet.visibility = if (saved) View.GONE else View.VISIBLE
    }

    /** Tries the key before keeping it, so a typo shows up here and not in the bubble. */
    private fun saveKey() {
        val key = keyInput.text.toString().trim()
        if (key.isEmpty() || key.any { it !in '!'..'~' }) {
            keyStatus.setText(R.string.key_bad)
            return
        }
        keySave.isEnabled = false
        keyStatus.setText(R.string.key_checking)
        thread {
            val problem = runCatching { deepSeekFactory().translate(key, "你好") }.exceptionOrNull()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                keySave.isEnabled = true
                if (problem == null) {
                    keys.key = key
                    keyInput.text.clear()
                    renderKey()
                } else {
                    keyStatus.setText(
                        when ((problem as? DeepSeekException)?.reason) {
                            DeepSeekException.Reason.BAD_KEY -> R.string.key_bad
                            DeepSeekException.Reason.NO_BALANCE -> R.string.key_no_balance
                            DeepSeekException.Reason.BUSY -> R.string.key_busy
                            else -> R.string.key_unreachable
                        }
                    )
                }
            }
        }
    }

    private fun removeKey() {
        keys.key = null
        renderKey()
    }

    private fun openKeyPage() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://dashboard.sarvam.ai")))
        } catch (_: ActivityNotFoundException) {
            keyStatus.setText(R.string.key_no_browser)
        }
    }

    private fun downloadPack() {
        if (packReady || packLoading) return
        packLoading = true
        pack.setText(R.string.pack_loading)
        engine.prepareChinese { ok ->
            packLoading = false
            packReady = ok
            pack.setText(if (ok) R.string.pack_ready else R.string.pack_failed)
        }
    }

    companion object {
        /** Replaced in tests. */
        internal var deepSeekFactory: () -> DeepSeek = { DeepSeek() }
    }
}
