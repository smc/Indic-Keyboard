// SPDX-License-Identifier: Apache-2.0
package org.smc.inputmethod.indic.settings

import android.os.Bundle
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import org.json.JSONObject
import org.smc.inputmethod.indic.voice.LocalVoiceInput
import org.smc.inputmethod.indic.voice.VoiceSessionStats
import java.util.Locale
import androidx.preference.ListPreference
import com.android.inputmethod.latin.R
import com.android.inputmethod.latin.RichInputMethodManager
import org.smc.inputmethod.indic.VoiceTyping

class VoiceSettingsFragment : SubScreenFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        addPreferencesFromResource(R.xml.prefs_screen_voice)
        RichInputMethodManager.init(requireContext())
        if (!VoiceTyping.PREVIEW) {
            removePreference("voice_languages")
            removePreference("voice_diagnostics")
            requirePreference<ListPreference>(Settings.PREF_VOICE_PROVIDER).apply {
                isEnabled = false
                summaryProvider = null
                setSummary(R.string.voice_system_provider)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        setActionBarTitle(getString(R.string.settings_screen_voice))
        RichInputMethodManager.getInstance().refreshSubtypeCaches()
        if (VoiceTyping.PREVIEW) VoiceSessionStats.read(requireContext()) {
            if (isResumed) showSession(it)
        }
    }

    private fun showSession(data: JSONObject?) {
        val group = requirePreference<PreferenceCategory>("voice_diagnostics")
        group.removeAll()
        fun row(label: Int, value: String? = null) {
            group.addPreference(Preference(group.context).apply {
                layoutResource = R.layout.preference_voice_session_row
                isSelectable = false
                isPersistent = false
                setTitle(label)
                summary = value
            })
        }
        val code = data?.optString("language")
        val model = VoiceTyping.forLanguage(code)
        if (model == null || data == null || code == null) {
            row(R.string.voice_session_none)
            return
        }
        val failure = data.optString("error")
        val inserted = data.optBoolean("inserted")
        fun measure(key: String, format: Int): String {
            val value = data.optLong(key, -1)
            return if (value < 0) "—" else getString(format, value)
        }
        row(R.string.voice_session_status, getString(when {
            failure.isNotEmpty() -> R.string.voice_session_failed
            !data.optBoolean("completed") -> R.string.voice_session_interrupted
            inserted -> R.string.voice_session_success
            else -> R.string.voice_session_empty
        }))
        if (failure.isNotEmpty()) row(R.string.voice_session_error, failure)
        row(R.string.voice_session_ram, measure("ramMb", R.string.voice_session_mb))
        row(R.string.voice_session_model, getString(model.model))
        row(R.string.voice_session_version, data.optString("version"))
        row(R.string.voice_session_language, Locale.forLanguageTag(code).displayLanguage)
        row(R.string.voice_session_load, measure("loadMs", R.string.voice_session_ms))
        row(R.string.voice_session_speech, getString(R.string.voice_session_seconds, data.optLong("speechMs") / 1000.0))
        row(R.string.voice_session_inference, measure("inferenceMs", R.string.voice_session_ms))
        row(R.string.voice_session_pause, if (model == VoiceTyping.ENGLISH)
            getString(R.string.voice_session_automatic)
        else getString(R.string.voice_session_windows, LocalVoiceInput.PREVIEW_PAUSE_MS, LocalVoiceInput.FINAL_PAUSE_MS))
        row(R.string.voice_session_insert, getString(when {
            failure == VoiceSessionStats.Failure.INSERTION_FAILED.name -> R.string.voice_session_failed
            inserted -> R.string.voice_session_success
            else -> R.string.voice_session_skipped
        }))
    }
}
