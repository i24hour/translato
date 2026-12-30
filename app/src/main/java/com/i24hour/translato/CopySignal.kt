package com.i24hour.translato

/**
 * Guesses from on-screen events that something was just copied.
 *
 * A wrong guess is harmless: the clipboard is then checked, and the bubble only appears
 * if it holds Chinese.
 */
object CopySignal {
    private val buttons = setOf(
        "copy", "copy text", "copy message", "copy all",
        "复制", "複製", "拷贝", "复制文本", "复制文字", "コピー", "복사",
    )
    private val notices = listOf("copied", "clipboard", "已复制", "已複製", "复制成功", "已拷贝", "剪贴板", "剪貼")

    /** [systemLabel] is this phone's own word for Copy, which covers every other language. */
    fun isCopyButton(labels: List<CharSequence>, systemLabel: String): Boolean = labels.any {
        val label = it.toString().trim()
        label.lowercase() in buttons || label.equals(systemLabel, ignoreCase = true)
    }

    /** Messages such as "Copied to clipboard". */
    fun isCopyNotice(labels: List<CharSequence>): Boolean = labels.any { label ->
        label.length <= 80 && notices.any { label.contains(it, ignoreCase = true) }
    }

    /** Whether a system popup showing [shown] is previewing [copied]. Previews of long text are cut short. */
    fun isPreviewOf(shown: String, copied: String): Boolean {
        val start = shown.trim().trimEnd('…', '.')
        return start.isNotEmpty() && copied.trim().startsWith(start)
    }
}
