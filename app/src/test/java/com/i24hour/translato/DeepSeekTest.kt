package com.i24hour.translato

import android.view.View
import android.widget.EditText
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeepSeekTest {
    private var status = 200
    private var finish = "stop"
    private var sentKey: String? = null
    private var request = JSONObject()
    private val server = MockWebServer()
    private val deepSeek by lazy { DeepSeek("http://127.0.0.1:${server.port}") }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                sentKey = request.getHeader("api-subscription-key")
                this@DeepSeekTest.request = JSONObject(request.body.readUtf8())
                return MockResponse().setResponseCode(status).setBody(
                    """{"choices":[{"finish_reason":"$finish","message":{"role":"assistant","content":" That’s awesome! "}}]}"""
                )
            }
        }
        server.start()
    }

    @After fun stop() {
        server.shutdown()
        MainActivity.deepSeekFactory = { DeepSeek() }
    }

    private fun failure() = assertThrows(DeepSeekException::class.java) { deepSeek.translate("k", "你好") }.reason

    @Test fun sendsTextAndReadsTranslation() {
        assertEquals("That’s awesome!", deepSeek.translate("sk-1", "太牛了\n\"哈哈\""))
        assertEquals("sk-1", sentKey)
        assertEquals("none", request.getString("reasoning_effort"))
        assertEquals("太牛了\n\"哈哈\"", request.getJSONArray("messages").getJSONObject(1).getString("content"))
    }

    @Test fun explainsFailures() {
        status = 403
        assertEquals(DeepSeekException.Reason.BAD_KEY, failure())
        status = 429
        assertEquals(DeepSeekException.Reason.BUSY, failure())
        status = 402
        assertEquals(DeepSeekException.Reason.NO_BALANCE, failure())
        status = 500
        assertEquals(DeepSeekException.Reason.UNAVAILABLE, failure())
        status = 200
        finish = "length"
        assertEquals(DeepSeekException.Reason.UNAVAILABLE, failure())
        server.shutdown()
        assertEquals(DeepSeekException.Reason.UNAVAILABLE, failure())
    }

    @Test fun engineUsesDeepSeekOnceKeyIsSaved() {
        val context = RuntimeEnvironment.getApplication()
        KeyStore(context).key = "sk-1"
        val engine = DefaultEngine(context, deepSeek)
        val done = CountDownLatch(1)
        var result: Result? = null
        engine.translate("太牛了") { result = it; done.countDown() }
        waitFor { done.count == 0L }
        assertEquals(Result.Translated("zh", "That’s awesome!"), result)
    }

    @Test fun keyIsKeptOnlyIfDeepSeekAcceptsIt() {
        MainActivity.deepSeekFactory = { deepSeek }
        BubbleService.engineFactory = { NoEngine }
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val save = activity.findViewById<View>(R.id.key_save)
        val keys = KeyStore(activity)

        status = 401
        activity.findViewById<EditText>(R.id.key_input).setText(" sk-bad ")
        save.performClick()
        waitFor { save.isEnabled }
        assertNull(keys.key)

        status = 200
        activity.findViewById<EditText>(R.id.key_input).setText(" sk-good\n")
        save.performClick()
        waitFor { save.isEnabled }
        assertEquals("sk-good", keys.key)

        save.performClick()
        assertNull("the same button removes it", keys.key)
        BubbleService.engineFactory = { DefaultEngine(it) }
    }

    private object NoEngine : TranslationEngine {
        override fun translate(text: String, onResult: (Result) -> Unit) = Unit
        override fun prepareChinese(onDone: (Boolean) -> Unit) = onDone(true)
        override fun close() = Unit
    }

    private fun waitFor(condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            check(System.nanoTime() < end) { "timed out" }
            Thread.sleep(20)
            ShadowLooper.idleMainLooper()
        }
    }
}
