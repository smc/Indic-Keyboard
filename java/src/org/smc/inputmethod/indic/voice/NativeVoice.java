/* SPDX-License-Identifier: Apache-2.0 */
package org.smc.inputmethod.indic.voice;
final class NativeVoice {
    static { System.loadLibrary("koyalort124"); System.loadLibrary("koyal_native"); }
    static native long createRecognizer(String directory, byte[] frontend);
    static native byte[] recognize(long handle, float[] audio);
    static native void cancel(long handle);
    static native void closeRecognizer(long handle);
    static native double[] timings(long handle);
    static native long createVad(byte[] model, int quietMs);
    static native float[] feed(long handle, float[] frame);
    static native float[] feedPcm(long handle, short[] frame, int length);
    static native long meter(long handle);
    static native float[] preview(long handle);
    static native float[] finish(long handle);
    static native void closeVad(long handle);
}
