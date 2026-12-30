package com.i24hour.translato

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CopySignalTest {
    @Test fun copyButtons() {
        assertTrue(CopySignal.isCopyButton(listOf("Copy"), "Copy"))
        assertTrue(CopySignal.isCopyButton(listOf(" 复制 "), "Copy"))
        assertTrue(CopySignal.isCopyButton(listOf("Copier"), "Copier"))
        assertFalse(CopySignal.isCopyButton(listOf("Paste", "Copyright notice"), "Copy"))
    }

    @Test fun copyNotices() {
        assertTrue(CopySignal.isCopyNotice(listOf("Copied to clipboard")))
        assertTrue(CopySignal.isCopyNotice(listOf("已复制")))
        assertFalse(CopySignal.isCopyNotice(listOf("Message sent")))
    }
}
