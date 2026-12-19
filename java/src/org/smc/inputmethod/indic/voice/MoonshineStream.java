// SPDX-License-Identifier: Apache-2.0
package org.smc.inputmethod.indic.voice;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;

/** Confined to the inference worker. One stream per uninterrupted microphone run. */
final class MoonshineStream implements AutoCloseable {
    static {
        System.loadLibrary("onnxruntime");
        System.loadLibrary("moonshine");
        System.loadLibrary("moonshine_input");
    }
    interface Output { void accept(String text, boolean complete); }
    private final Output output;
    private final int model;
    private int stream = -1;
    private final HashSet<Long> completed = new HashSet<>();
    private String draft = "";
    MoonshineStream(String path, Output output) {
        this.output=output;
        model=load(path);
    }
    void accept(float[] audio, boolean end) {
        if(stream<0 && audio.length==0) return;
        if(stream<0) stream=start(model);
        feed(model,stream,audio,end);
        if(end) {
            if(!draft.isEmpty()) output.accept(draft,true);
            draft="";
            release(model,stream);
            stream=-1;
            completed.clear();
        }
    }
    // Called synchronously by JNI. The library can return previous completed lines.
    private void line(long id, byte[] data, boolean complete) {
        if(completed.contains(id)) return;
        String text=new String(data, StandardCharsets.UTF_8).trim();
        if(complete) completed.add(id);
        if(!complete && (text.isEmpty() || text.equals(draft))) return;
        if(!text.isEmpty() || !draft.isEmpty()) output.accept(text,complete);
        draft=complete?"":text;
    }
    public void close() {
        if(stream>=0) release(model,stream);
        release(model,-1);
    }
    private static native int load(String path);
    private static native int start(int model);
    private native void feed(int model,int stream,float[] audio,boolean end);
    private static native void release(int model,int stream);
}
