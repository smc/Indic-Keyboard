/* SPDX-License-Identifier: Apache-2.0 */
package org.smc.inputmethod.indic.voice;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

/** One JNI call per utterance; frontend, encoder and greedy TDT loop stay native. */
public final class KoyalRecognizer implements AutoCloseable {
    private final long handle;
    public KoyalRecognizer(File model, byte[] frontend) {
        handle = NativeVoice.createRecognizer(model.getAbsolutePath(), frontend);
    }
    public String recognize(float[] pcm, AtomicBoolean cancelled) {
        if (cancelled.get() || Thread.currentThread().isInterrupted()) throw new CancellationException();
        byte[] result = NativeVoice.recognize(handle,pcm);
        if (cancelled.get() || Thread.currentThread().isInterrupted()) throw new CancellationException();
        return new String(result,StandardCharsets.UTF_8);
    }
    public void cancel() { NativeVoice.cancel(handle); }
    double[] timings() { return NativeVoice.timings(handle); }
    @Override public void close() { NativeVoice.closeRecognizer(handle); }
}
