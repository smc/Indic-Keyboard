// SPDX-License-Identifier: Apache-2.0
package org.smc.inputmethod.indic.voice;

import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** One model per dictation, with a fresh streaming session after every manual pause. */
final class TinyAsrStream implements AutoCloseable {
    static { System.loadLibrary("tinyasr_input"); }
    interface Output { void accept(String text, boolean complete); }
    private final Output output;
    private long handle;
    private String draft = "";

    TinyAsrStream(String path, String code, Output output) {
        this.output = output;
        // These packs also contain code-mixed variants.
        String lang = code.equals("hi") || code.equals("mr") ? code + "-Deva" : code;
        handle = load(path, lang);
    }

    void accept(float[] audio, boolean end) throws JSONException {
        if (audio.length > 0) process(feed(handle, audio));
        if (end) {
            process(feed(handle, null));
            // Finish commits accepted words. A withdrawn hypothesis is never final.
            if (!draft.isEmpty()) output.accept("", false);
            draft = "";
        }
    }

    private static void append(StringBuilder text, JSONArray words) throws JSONException {
        for (int i = 0; i < words.length(); i++) {
            JSONObject word = words.getJSONObject(i);
            if (text.length() != 0 && !word.optBoolean("join")) text.append(' ');
            text.append(word.getString("text"));
        }
    }

    private void process(byte[] json) throws JSONException {
        if (json == null) return;
        JSONArray events = new JSONArray(new String(json, StandardCharsets.UTF_8));
        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.getJSONObject(i);
            StringBuilder text = new StringBuilder();
            switch (event.getString("type")) {
                case "commit":
                    append(text, event.getJSONArray("words"));
                    if (text.length() > 0) {
                        output.accept(text.toString(), true);
                        draft = "";
                    }
                    break;
                case "partial":
                    append(text, event.getJSONArray("open"));
                    append(text, event.getJSONArray("tail"));
                    if (!draft.contentEquals(text)) {
                        draft = text.toString();
                        output.accept(draft, false);
                    }
                    break;
            }
        }
    }

    public void close() {
        release(handle);
        handle = 0;
    }
    private static native long load(String path, String lang);
    private static native byte[] feed(long handle, float[] audio);
    private static native void release(long handle);
}
