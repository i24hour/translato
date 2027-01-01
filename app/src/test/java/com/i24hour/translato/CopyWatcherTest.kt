package com.i24hour.translato

import android.content.ClipData
import android.content.ClipboardManager
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowWindowManagerImpl

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CopyWatcherTest {
    private val engine = object : TranslationEngine {
        override fun translate(text: String, onResult: (Result) -> Unit) =
            onResult(Result.Translated("zh", "EN:$text"))
        override fun prepareChinese(onDone: (Boolean) -> Unit) = onDone(true)
        override fun close() = Unit
    }
    private val controller by lazy { Robolectric.buildService(CopyWatcherService::class.java) }
    private val service get() = controller.get()
    private val windows: List<View>
        get() = Shadow.extract<ShadowWindowManagerImpl>(
            service.getSystemService(WindowManager::class.java)
        ).views
    private val bubble get() = windows.firstOrNull { it.contentDescription == "Translate copied text" }

    @Before fun start() {
        BubbleService.engineFactory = { engine }
        controller.create()
        service.onServiceConnected()
    }

    @After fun stop() {
        controller.destroy()
        BubbleService.engineFactory = { DefaultEngine(it) }
    }

    private fun copy(text: String) {
        service.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("", text))
        event(AccessibilityEvent.TYPE_VIEW_CLICKED, "Copy")
    }

    private fun event(type: Int, label: String, from: String = "com.other.app") {
        val event = AccessibilityEvent.obtain(type)
        event.packageName = from
        event.text.add(label)
        service.onAccessibilityEvent(event)
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS)
        windows.lastOrNull()?.onWindowFocusChanged(true)
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
    }

    @Test fun chineseShowsBubbleAndTapTranslatesIt() {
        assertNull(bubble)
        copy("你好")
        assertEquals("only the bubble stays", 1, windows.size)
        bubble!!.performClick()
        val panel = windows.first { it.findViewById<View>(R.id.translation) != null }
        assertEquals("EN:你好", panel.findViewById<TextView>(R.id.translation).text.toString())
        panel.findViewById<View>(R.id.close).performClick()
        assertTrue("bubble leaves with the panel", windows.isEmpty())
    }

    @Test fun otherTextShowsNothing() {
        copy("Hello")
        assertTrue(windows.isEmpty())
    }

    @Test fun copyingEnglishAfterwardsHidesBubble() {
        copy("你好")
        copy("Hello")
        assertTrue(windows.isEmpty())
    }

    @Test fun bubbleLeavesByItself() {
        copy("你好")
        assertNotNull(bubble)
        ShadowLooper.idleMainLooper(CopyWatcherService.VISIBLE_MS, TimeUnit.MILLISECONDS)
        assertNull(bubble)
    }

    @Test fun unrelatedClicksDoNotTouchTheClipboard() {
        event(AccessibilityEvent.TYPE_VIEW_CLICKED, "Send")
        assertTrue(windows.isEmpty())
    }

    private fun clip(text: String) = service.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("", text))

    private fun systemPopup(text: String) =
        event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, text, "com.android.systemui")

    @Test fun systemClipboardPreviewShowsBubble() {
        clip("你好，明天十点见")
        systemPopup("你好，明天…")
        assertNotNull(bubble)
    }

    @Test fun otherChineseSystemPopupIsIgnored() {
        clip("你好")
        systemPopup("通知")
        assertTrue(windows.isEmpty())
    }

    @Test fun previewOfEnglishHidesBubble() {
        copy("你好")
        clip("Hello")
        systemPopup("Hello")
        assertTrue(windows.isEmpty())
    }

    @Test fun noticeAboutOurOwnClipboardCheckIsIgnored() {
        clip("你好")
        event(
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED,
            "Translato pasted from your clipboard", "android"
        )
        assertTrue(windows.isEmpty())
    }
}
