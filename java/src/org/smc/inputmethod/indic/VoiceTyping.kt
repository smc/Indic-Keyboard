package org.smc.inputmethod.indic

import android.content.Context
import androidx.annotation.StringRes
import com.android.inputmethod.latin.BuildConfig
import com.android.inputmethod.latin.R
import java.util.Locale

/** The first language in each multilingual pack identifies its single download. */
enum class VoiceTyping(@param:StringRes val model: Int, val sizeMb: Int, vararg codes: String) {
    ENGLISH(R.string.voice_tinyasr, 35, "en"),
    MARATHI(R.string.voice_tinyasr, 34, "mr", "ur"),
    BENGALI(R.string.voice_tinyasr, 38, "bn"),
    GUJARATI(R.string.voice_tinyasr, 40, "gu", "pa", "or", "as"),
    HINDI(R.string.voice_koyal, 201, "hi"),
    TAMIL(R.string.voice_koyal, 201, "ta"),
    KANNADA(R.string.voice_koyal, 201, "kn"),
    MALAYALAM(R.string.voice_koyal, 201, "ml"),
    TELUGU(R.string.voice_koyal, 201, "te");

    val languages = codes.toList()
    val packCode = languages.first()
    val streaming = model == R.string.voice_tinyasr
    val format = if (streaming) "tinyasr-tzf" else "koyal-tdt-int8-onnx"
    val packId = if (streaming) "tiny-$packCode" else packCode

    fun languageNames() = languages.joinToString(", ") { Locale.forLanguageTag(it).displayLanguage }

    fun summary(context: Context): String {
        val title = context.getString(R.string.voice_model_summary, context.getString(model), sizeMb)
        return if (languages.size > 1) "$title\n${languageNames()}" else title
    }

    companion object {
        val PREVIEW = android.os.Build.VERSION.SDK_INT >= 24 && (BuildConfig.DEBUG || BuildConfig.VOICE_PACK_PREVIEW) && !BuildConfig.BUNDLED_LANGUAGE_PACKS
        private val byCode = entries.flatMap { pack -> pack.languages.map { it to pack } }.toMap()
        val languages = byCode.keys

        @JvmStatic
        fun forLanguage(code: String?): VoiceTyping? = if (PREVIEW) byCode[code] else null
    }
}
