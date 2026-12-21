// SPDX-License-Identifier: Apache-2.0
package org.smc.inputmethod.indic.voice;

import android.app.Activity;
import android.Manifest;
import android.os.Bundle;
import android.widget.Toast;
import com.android.inputmethod.latin.R;

/** Permission only. Recording always requires a fresh tap in the originating editor. */
public final class VoiceSetupActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.N) {
            finish();
            return;
        }
        if (state == null) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
    }

    @Override public void onRequestPermissionsResult(int request, String[] names, int[] results) {
        super.onRequestPermissionsResult(request, names, results);
        Toast.makeText(this, results.length > 0 && results[0] == 0
                ? R.string.voice_ready : R.string.voice_permission_needed, Toast.LENGTH_LONG).show();
        finish();
    }
}
