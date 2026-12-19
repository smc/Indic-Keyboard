/* SPDX-License-Identifier: Apache-2.0 */
package org.smc.inputmethod.indic.voice;
/** Native PCM conversion, recurrent VAD, preroll and endpointing. No tensors cross JNI. */
final class SpeechSegmenter implements AutoCloseable {
    static final int FRAME = 512;
    private final long handle;
    SpeechSegmenter(byte[] model) { this(model,320); }
    SpeechSegmenter(byte[] model,int quietMs) { handle=NativeVoice.createVad(model,quietMs); }
    float[] accept(float[] frame) { return NativeVoice.feed(handle,frame); }
    float[] accept(short[] frame,int length) { return NativeVoice.feedPcm(handle,frame,length); }
    long meter() { return NativeVoice.meter(handle); }
    float[] preview() { return NativeVoice.preview(handle); }
    float[] finish() { return NativeVoice.finish(handle); }
    @Override public void close() { NativeVoice.closeVad(handle); }
}
