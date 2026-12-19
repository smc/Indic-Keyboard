package org.smc.inputmethod.indic

import android.content.Context
import androidx.annotation.StringRes
import com.android.inputmethod.latin.BuildConfig
import com.android.inputmethod.latin.R

/** Presentation metadata only. No voice assets are installed by the preview. */
enum class VoiceTyping(@param:StringRes private val model: Int, val sizeMb: Int) {
    ENGLISH(R.string.voice_moonshine, 142),
    INDIC(R.string.voice_koyal, 201);

    fun summary(context: Context): String =
        context.getString(R.string.voice_model_summary, context.getString(model), sizeMb)

    companion object {
        val PREVIEW = BuildConfig.DEBUG && !BuildConfig.BUNDLED_LANGUAGE_PACKS

        @JvmStatic
        fun forLanguage(code: String?): VoiceTyping? = if (!PREVIEW) null else when (code) {
            "en" -> ENGLISH
            "hi", "kn", "ml", "te" -> INDIC
            else -> null
        }
    }
}
