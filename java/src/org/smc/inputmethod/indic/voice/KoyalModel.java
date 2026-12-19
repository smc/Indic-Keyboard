/* SPDX-License-Identifier: Apache-2.0 */
package org.smc.inputmethod.indic.voice;

import android.content.Context;
import java.io.*;

final class KoyalModel {
    public static byte[] frontend(Context context) throws IOException {
        try (InputStream in = context.getAssets().open("koyal/nemo80.onnx"); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }
}
