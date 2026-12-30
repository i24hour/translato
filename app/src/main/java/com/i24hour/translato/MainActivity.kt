package com.i24hour.translato

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var toggle: Button
    private lateinit var status: TextView
    private lateinit var pack: TextView
    private lateinit var engine: TranslationEngine
    private var packReady = false
    private var packLoading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        toggle = findViewById(R.id.toggle)
        status = findViewById(R.id.status)
        pack = findViewById(R.id.pack)
        engine = BubbleService.engineFactory()

        toggle.setOnClickListener { onToggle() }
        pack.setOnClickListener { downloadPack() }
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

    private fun render(running: Boolean) {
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
}
