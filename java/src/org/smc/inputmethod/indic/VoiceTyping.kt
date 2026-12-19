package org.smc.inputmethod.indic

import android.content.Context
import androidx.annotation.StringRes
import com.android.inputmethod.latin.BuildConfig
import com.android.inputmethod.latin.R

/** Supported voice pack formats and their display metadata. */
enum class VoiceTyping(@param:StringRes private val model: Int, val sizeMb: Int, val format: String) {
    ENGLISH(R.string.voice_moonshine, 142, "moonshine-streaming-ort"),
    INDIC(R.string.voice_koyal, 201, "koyal-tdt-int8-onnx");

    fun summary(context: Context): String =
        context.getString(R.string.voice_model_summary, context.getString(model), sizeMb)

    companion object {
        val PREVIEW = android.os.Build.VERSION.SDK_INT >= 24 && (BuildConfig.DEBUG || BuildConfig.VOICE_PACK_PREVIEW) && !BuildConfig.BUNDLED_LANGUAGE_PACKS
        val languages = listOf("en", "hi", "kn", "ml", "te")

        @JvmStatic
        fun forLanguage(code: String?): VoiceTyping? = if (!PREVIEW) null else when (code) {
            "en" -> ENGLISH
            "hi", "kn", "ml", "te" -> INDIC
            else -> null
        }
    }
}
