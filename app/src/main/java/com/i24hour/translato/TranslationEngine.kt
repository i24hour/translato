package com.i24hour.translato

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
    data class Translated(val language: String, val text: String) : Result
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

class MlKitEngine : TranslationEngine {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    // Touched only on [worker].
    private val translators = mutableMapOf<String, Translator>()
    private val identifier by lazy { LanguageIdentification.getClient() }

    override fun translate(text: String, onResult: (Result) -> Unit) = worker.execute {
        val result = runCatching { translateBlocking(text) }.getOrDefault(Result.Failed)
        main.post { onResult(result) }
    }

    override fun prepareChinese(onDone: (Boolean) -> Unit) = worker.execute {
        val ok = runCatching { readyTranslator(TranslateLanguage.CHINESE) }.isSuccess
        main.post { onDone(ok) }
    }

    override fun close() {
        worker.execute { translators.values.forEach { it.close() } }
        worker.shutdown()
    }

    private fun translateBlocking(text: String): Result {
        val tag = Script.languageOf(text) ?: Tasks.await(identifier.identifyLanguage(text))
        val language = TranslateLanguage.fromLanguageTag(tag) ?: return Result.UnknownLanguage
        if (language == TranslateLanguage.ENGLISH) return Result.AlreadyEnglish

        val translator = readyTranslator(language)
        // Line by line, so paragraphs and lists keep their shape.
        val translated = text.lines().joinToString("\n") { line ->
            if (line.isBlank()) "" else Tasks.await(translator.translate(line))
        }
        return Result.Translated(language, translated)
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
