package com.i24hour.translato

/**
 * Recognises Chinese, Japanese and Korean by their characters. This is instant and,
 * unlike statistical detection, reliable on a word or two.
 *
 * Text written only in kanji is reported as Chinese.
 */
object Script {
    fun languageOf(text: String): String? {
        var han = false
        var kana = false
        var hangul = false
        text.codePoints().forEach {
            when (Character.UnicodeScript.of(it)) {
                Character.UnicodeScript.HAN -> han = true
                Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> kana = true
                Character.UnicodeScript.HANGUL -> hangul = true
                else -> Unit
            }
        }
        return when {
            kana -> "ja"
            hangul -> "ko"
            han -> "zh"
            else -> null
        }
    }
}
