package com.i24hour.translato

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.concurrent.Executors

sealed interface Result {
    /** [fallback] says why DeepSeek was not used although the user set it up. */
    data class Translated(
        val language: String,
        val text: String,
        val fallback: DeepSeekException.Reason? = null,
    ) : Result
    data object AlreadyEnglish : Result
    data object UnknownLanguage : Result
    data object Failed : Result
}

interface TranslationEngine {
    /** [onResult] is called on the main thread. */
    fun translate(text: String, onResult: (Result) -> Unit)

    /** Downloads the Chinese pack if it is missing. [onDone] is called on the main thread. */
    fun prepareChinese(onDone: (Boolean) -> Unit)

    fun close()
}

/**
 * Uses DeepSeek when the user has added a key. Without one, or when DeepSeek cannot be
 * reached, uses ML Kit's much smaller model on the phone.
 */
class DefaultEngine(
    context: Context,
    private val deepSeek: DeepSeek = DeepSeek(),
) : TranslationEngine {
    private val keys = KeyStore(context)

    // A slow request must not hold up the next one.
    private val requests = Executors.newCachedThreadPool()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    // Touched only on [worker].
    private val translators = mutableMapOf<String, Translator>()
    private val identifier by lazy { LanguageIdentification.getClient() }

    override fun translate(text: String, onResult: (Result) -> Unit) = requests.execute {
        val result = runCatching { translateBlocking(text) }.getOrDefault(Result.Failed)
        main.post { onResult(result) }
    }

    override fun prepareChinese(onDone: (Boolean) -> Unit) = worker.execute {
        val ok = runCatching { readyTranslator(TranslateLanguage.CHINESE) }.isSuccess
        main.post { onDone(ok) }
    }

    override fun close() {
        requests.shutdown()
        worker.execute { translators.values.forEach { it.close() } }
        worker.shutdown()
    }

    private fun translateBlocking(text: String): Result {
        val tag = Script.languageOf(text) ?: Tasks.await(identifier.identifyLanguage(text))
        if (tag == TranslateLanguage.ENGLISH) return Result.AlreadyEnglish

        val key = keys.key ?: return translateOnPhone(text, tag, null)
        return try {
            Result.Translated(tag, deepSeek.translate(key, text))
        } catch (e: DeepSeekException) {
            translateOnPhone(text, tag, e.reason)
        }
    }

    private fun translateOnPhone(text: String, tag: String, fallback: DeepSeekException.Reason?): Result {
        val language = TranslateLanguage.fromLanguageTag(tag) ?: return Result.UnknownLanguage
        return worker.submit<Result> { translateWithMlKit(text, language, fallback) }.get()
    }

    private fun translateWithMlKit(text: String, language: String, fallback: DeepSeekException.Reason?): Result {
        val translator = readyTranslator(language)
        // Line by line, so paragraphs and lists keep their shape.
        val translated = text.lines().joinToString("\n") { line ->
            if (line.isBlank()) "" else Tasks.await(translator.translate(line))
        }
        return Result.Translated(language, translated, fallback)
    }

    private fun readyTranslator(language: String): Translator {
        val translator = translators.getOrPut(language) {
            Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(language)
                    .setTargetLanguage(TranslateLanguage.ENGLISH)
                    .build()
            )
        }
        Tasks.await(translator.downloadModelIfNeeded())
        return translator
    }
}
