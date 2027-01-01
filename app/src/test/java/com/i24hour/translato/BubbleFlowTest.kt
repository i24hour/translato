package com.i24hour.translato

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class BubbleFlowTest {
    private class FakeEngine : TranslationEngine {
        val asked = mutableListOf<String>()
        var next: Result = Result.Translated("zh", "Hello, see you tomorrow at ten.")
        override fun translate(text: String, onResult: (Result) -> Unit) {
            asked += text
            onResult(next)
        }
        override fun prepareChinese(onDone: (Boolean) -> Unit) = onDone(true)
        override fun close() = Unit
    }

    private val engine = FakeEngine()
    private lateinit var controller: ServiceController<BubbleService>
    private val clipboard
        get() = controller.get().getSystemService(ClipboardManager::class.java)
    private val windows: List<View>
        get() = Shadow.extract<ShadowWindowManagerImpl>(
            controller.get().getSystemService(android.view.WindowManager::class.java)
        ).views
    private val bubble get() = windows.first { it.contentDescription == "Translate copied text" }
    private val panel get() = windows.firstOrNull { it.findViewById<View>(R.id.translation) != null }

    @Before fun startBubble() {
        ShadowSettings.setCanDrawOverlays(true)
        BubbleService.engineFactory = { engine }
        controller = Robolectric.buildService(BubbleService::class.java).create()
        controller.get().onStartCommand(Intent(), 0, 1)
    }

    @After fun stopBubble() {
        controller.destroy()
        BubbleService.engineFactory = { DefaultEngine(it) }
    }

    private fun touch(view: View, action: Int, x: Float = 5f, y: Float = 5f) {
        val event = MotionEvent.obtain(0, 0, action, x, y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun tapBubble() {
        touch(bubble, MotionEvent.ACTION_DOWN)
        touch(bubble, MotionEvent.ACTION_UP)
    }

    private fun focusPanel() {
        ShadowLooper.idleMainLooper() // Android attaches a window before giving it focus.
        panel!!.onWindowFocusChanged(true)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
    }

    private fun text(id: Int) = panel!!.findViewById<TextView>(id).text.toString()

    @Test fun tapTranslatesCopiedTextAndCopiesResult() {
        clipboard.setPrimaryClip(ClipData.newPlainText("", " 你好，明天十点见。 "))
        tapBubble()
        assertTrue("must wait for focus", engine.asked.isEmpty())
        focusPanel()

        assertEquals(listOf("你好，明天十点见。"), engine.asked)
        assertEquals("Chinese → English", text(R.id.header))
        assertEquals("Hello, see you tomorrow at ten.", text(R.id.translation))
        capture(panel!!, "panel")

        panel!!.findViewById<View>(R.id.copy).performClick()
        assertNull(panel)
        assertEquals("Hello, see you tomorrow at ten.", clipboard.primaryClip!!.getItemAt(0).text)
    }

    @Test fun emptyClipboardExplainsWhatToDo() {
        tapBubble()
        focusPanel()
        assertTrue(text(R.id.translation).startsWith("Nothing to translate"))
    }

    @Test fun failureCanBeRetried() {
        engine.next = Result.Failed
        clipboard.setPrimaryClip(ClipData.newPlainText("", "你好"))
        tapBubble()
        focusPanel()
        engine.next = Result.Translated("zh", "Hello")
        panel!!.findViewById<View>(R.id.retry).performClick()
        assertEquals("Hello", text(R.id.translation))
    }

    @Test fun basicTranslationSaysWhyDeepSeekWasNotUsed() {
        engine.next = Result.Translated("zh", "Hello", DeepSeekException.Reason.NO_BALANCE)
        controller.get().onStartCommand(Intent().putExtra("text", "你好"), 0, 2)
        assertEquals("Hello", text(R.id.translation))
        assertEquals(View.VISIBLE, panel!!.findViewById<View>(R.id.note).visibility)
        capture(panel!!, "panel_fallback")
    }

    @Test fun slowTapOnBubbleClosesOpenPanel() {
        tapBubble()
        touch(panel!!, MotionEvent.ACTION_OUTSIDE)
        touch(bubble, MotionEvent.ACTION_DOWN)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        touch(bubble, MotionEvent.ACTION_UP)
        assertNull(panel)
    }

    @Test fun draggingDoesNotOpenPanel() {
        touch(bubble, MotionEvent.ACTION_DOWN)
        touch(bubble, MotionEvent.ACTION_MOVE, -600f, 200f)
        touch(bubble, MotionEvent.ACTION_UP, -600f, 200f)
        assertNull(panel)
        assertEquals(0, (bubble.layoutParams as android.view.WindowManager.LayoutParams).x)
    }

    @Test fun selectedTextIsTranslatedWithoutClipboard() {
        controller.get().onStartCommand(Intent().putExtra("text", "谢谢"), 0, 2)
        assertEquals(listOf("谢谢"), engine.asked)
    }

    @Test fun mainScreenTurnsBubbleOn() {
        controller.destroy()
        assertFalse(BubbleService.isRunning)
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        capture(activity.window.decorView, "main")
        activity.findViewById<View>(R.id.toggle).performClick()
        val started = shadowOf(activity).nextStartedService
        assertEquals(BubbleService::class.java.name, started.component!!.className)
        controller = Robolectric.buildService(BubbleService::class.java).create()
    }

    /** Saves what the screen looks like to build/screens, for checking the layout by eye. */
    private fun capture(view: View, name: String) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(822, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1782, View.MeasureSpec.AT_MOST)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
