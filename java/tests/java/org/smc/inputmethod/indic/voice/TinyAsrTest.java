// SPDX-License-Identifier: Apache-2.0
package org.smc.inputmethod.indic.voice;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.smc.inputmethod.indic.languagepack.VoiceDownloads;
import org.junit.runner.RunWith;
import org.smc.inputmethod.indic.VoiceTyping;
import org.smc.inputmethod.indic.languagepack.VoiceArchive;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class TinyAsrTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test public void routesSharedPacks() {
        for (String code : new String[]{"mr", "ur"})
            assertSame(VoiceTyping.MARATHI, VoiceTyping.forLanguage(code));
        for (String code : new String[]{"gu", "or", "as", "pa"})
            assertSame(VoiceTyping.GUJARATI, VoiceTyping.forLanguage(code));
        for (String code : new String[]{"en", "bn"})
            assertTrue(VoiceTyping.forLanguage(code).getStreaming());
        for (String code : new String[]{"hi", "kn", "te", "ml", "ta"})
            assertFalse(VoiceTyping.forLanguage(code).getStreaming());
        assertNull(VoiceTyping.forLanguage("ne"));
    }

    @Test public void localMarathiInstallAlsoEnablesUrduOnly() throws Exception {
        org.junit.Assume.assumeTrue(java.util.Arrays.asList(context.getAssets().list("tinyasr"))
                .contains("index.json"));
        android.app.Instrumentation runner = InstrumentationRegistry.getInstrumentation();
        runner.runOnMainSync(() -> VoiceDownloads.request("mr"));
        java.util.concurrent.atomic.AtomicReference<File> installed = new java.util.concurrent.atomic.AtomicReference<>();
        for (int i = 0; i < 300 && installed.get() == null; i++) {
            Thread.sleep(100);
            runner.runOnMainSync(() -> installed.set(VoiceDownloads.installedDirectory("mr")));
        }
        assertNotNull(installed.get());
        assertTrue(new File(installed.get(), "model.tzf").isFile());
        runner.runOnMainSync(() -> {
            assertNotEquals(installed.get(), VoiceDownloads.installedDirectory("hi"));
            assertFalse(VoiceDownloads.needsReplacement("hi"));
            assertEquals(installed.get(), VoiceDownloads.installedDirectory("ur"));
        });
    }

    // Optional staged ZIPs plus index.json under files/voice-test. No microphone access.
    @Test public void verifiedPacksStartAllStreamingLanguages() throws Exception {
        File fixtures = new File(context.getFilesDir(), "voice-test");
        File index = new File(fixtures, "index.json");
        org.junit.Assume.assumeTrue(index.exists());
        StringBuilder json = new StringBuilder();
        try (java.io.BufferedReader in = new java.io.BufferedReader(new java.io.FileReader(index))) {
            String line;
            while ((line = in.readLine()) != null) json.append(line);
        }
        org.json.JSONArray entries = new org.json.JSONObject(json.toString()).getJSONArray("voices");
        List<String> languages = new ArrayList<>();
        for (int i = 0; i < entries.length(); i++) {
            org.json.JSONObject pack = entries.getJSONObject(i);
            String code = pack.getString("lang");
            VoiceTyping model = VoiceTyping.forLanguage(code);
            if (model == null || !model.getStreaming() || !model.getFormat().equals(pack.getString("format"))) continue;
            String id = "voice-" + model.getPackId();
            assertEquals(id, pack.getString("id"));
            File dir = new File(context.getCacheDir(), id + "-" + System.nanoTime());
            try (FileInputStream input = new FileInputStream(new File(fixtures, id + ".zip"))) {
                VoiceArchive.INSTANCE.install(dir, 1, pack.getString("sha256"), VoiceArchive.INSTANCE.getTiny(), input);
                for (String lang : model.getLanguages()) {
                    try (TinyAsrStream stream = new TinyAsrStream(new File(dir, "1").getPath(), lang,
                            (text, done) -> fail("Silence should not produce words"))) {
                        stream.accept(new float[1600], true);
                        stream.accept(new float[1600], true);
                        languages.add(lang);
                    }
                }
            } finally {
                kotlin.io.FilesKt.deleteRecursively(dir);
            }
        }
        assertEquals(8, languages.size());
    }
}
