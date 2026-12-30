package com.i24hour.translato

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScriptTest {
    @Test fun chinese() {
        assertEquals("zh", Script.languageOf("你好"))
        assertEquals("zh", Script.languageOf("謝謝"))
        assertEquals("zh", Script.languageOf("OK, 明天 10:00 见"))
    }

    @Test fun japaneseWithKanjiIsNotChinese() = assertEquals("ja", Script.languageOf("日本語を話します"))

    @Test fun korean() = assertEquals("ko", Script.languageOf("안녕하세요"))

    @Test fun otherScriptsAreLeftToDetection() {
        assertNull(Script.languageOf("Hello"))
        assertNull(Script.languageOf("123 😀"))
    }
}
