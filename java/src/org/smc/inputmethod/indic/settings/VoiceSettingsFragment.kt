// SPDX-License-Identifier: Apache-2.0
package org.smc.inputmethod.indic.settings

import android.os.Bundle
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
    }
}
