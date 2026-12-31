/* SPDX-License-Identifier: Apache-2.0 */
package org.smc.inputmethod.indic.voice;

import org.smc.inputmethod.indic.languagepack.VoiceDownloads;
import org.smc.inputmethod.indic.VoiceTyping;
import org.smc.inputmethod.indic.voice.VoiceSessionStats.Failure;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.*;
import android.text.InputType;
import android.view.inputmethod.*;
import android.widget.Toast;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** Continuous local dictation using bounded independent utterances. Results auto-insert only into the unchanged originating editor. */
public final class LocalVoiceInput {
    public static final int PREVIEW_PAUSE_MS = 320;
    public static final int FINAL_PAUSE_MS = 1120;
    private static final int PREVIEW_FRAMES = PREVIEW_PAUSE_MS * 16 / SpeechSegmenter.FRAME;
    public enum State { LISTENING, SPEAKING, PROCESSING, PAUSED, FINISHING }
    public interface Host {
        EditorInfo editor();
        InputConnection connection();
        void status(String text, boolean canStop, Runnable stop, Runnable cancel);
        default void toolbar(State state, Runnable stop, Runnable pause) {
            status(state == State.PAUSED ? "Mic paused" : state == State.FINISHING ? "Finishing…" : "Listening",
                    state != State.FINISHING, stop, pause);
        }
        default void level(float level) { }
        default void prepareComposition() { }
        default void compositionEnded() { }
        void hideStatus();
        void insert(String text);
    }
    // Package-private dependencies let instrumentation exercise the complete control/insertion flow
    // using public prerecorded audio instead of accessing a person's microphone.
    interface AudioSource {
        float[] read(AtomicBoolean cancelled, BooleanSupplier stopped) throws Exception;
        default boolean provisional() { return false; }
        default boolean terminal() { return true; }
    }
    interface Transcriber { String recognize(float[] pcm, AtomicBoolean cancelled) throws Exception; }
    private final Context context;
    private final Host host;
    private final AudioSource testAudio;
    private final Transcriber testTranscriber;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker;
    private Session current;
    private boolean busy;
    private boolean inserting;
    private final ExecutorService microphone = Executors.newSingleThreadExecutor();
    static final class Chunk {
        final float[] audio; final boolean terminal; final int utterance;
        Chunk(float[] audio, boolean terminal, int utterance) { this.audio=audio; this.terminal=terminal; this.utterance=utterance; }
    }
    private static final class Session {
        final AtomicBoolean cancelled = new AtomicBoolean();
        volatile boolean stop;
        AudioRecord recorder;
        volatile KoyalRecognizer recognizer;
        final LinkedBlockingDeque<Chunk> segments;
        final String code;
        final boolean streaming;
        final VoiceSessionStats stats;
        final java.io.File model;
        Session(String code, java.io.File model) {
            this.code = code;
            VoiceTyping pack = VoiceTyping.forLanguage(code);
            streaming = pack != null && pack.getStreaming();
            this.model = model;
            stats = new VoiceSessionStats(code, VoiceDownloads.state(code).getInstalled());
            segments = new LinkedBlockingDeque<>(streaming ? 100 : 4);
        }
        int utterance;
        String draft, replacedSelection;
        int draftStart;
        final java.util.ArrayDeque<Integer> ownSelections = new java.util.ArrayDeque<>();
        final AtomicInteger captures = new AtomicInteger();
        final AtomicBoolean meterPosted = new AtomicBoolean();
        volatile boolean paused;
        volatile int generation;
        volatile float level;
        volatile boolean detectedSpeech;
        boolean transcribing, speaking;
        State shown;
        int inserted;
        int selectionStart = -1, selectionEnd = -1;
        InputConnection connection;
        EditorInfo editor;
        String before, after, selection;
    }
    public LocalVoiceInput(Context context, Host host) { this(context, host, null, null); }
    LocalVoiceInput(Context context, Host host, AudioSource audio, Transcriber transcriber) {
        this(context, host, audio, transcriber, Executors.newSingleThreadExecutor());
    }
    LocalVoiceInput(Context context, Host host, AudioSource audio, Transcriber transcriber, ExecutorService executor) {
        this.context = context; this.host = host; testAudio = audio; testTranscriber = transcriber; worker = executor;
    }
    public static boolean allowed(EditorInfo e) {
        if (e == null || (e.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        int variation = e.inputType & InputType.TYPE_MASK_VARIATION;
        return variation != InputType.TYPE_TEXT_VARIATION_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                && (e.imeOptions & 0x1000000 /* IME_FLAG_NO_PERSONALIZED_LEARNING */) == 0;
    }
    private void message(String text) { Toast.makeText(context, text, Toast.LENGTH_LONG).show(); }
    public void start(String code) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        if (current != null) { stop(current); return; }
        if (!context.getSystemService(UserManager.class).isUserUnlocked()) { message("Unlock the phone to use local voice typing."); return; }
        if (!allowed(host.editor())) { message("Local voice typing is unavailable in this field."); return; }
        if (busy) { message("Finishing previous local recognition. Try again shortly."); return; }
        java.io.File model = VoiceDownloads.installedDirectory(code);
        if (testTranscriber == null && model == null) {
            message("Download the voice pack in Languages first.");
            return;
        }
        if (testAudio == null && androidx.core.content.ContextCompat.checkSelfPermission(context,
                android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            context.startActivity(new Intent(context, VoiceSetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        host.prepareComposition();
        Session s = new Session(code, model);
        s.connection = host.connection(); s.editor = host.editor();
        if (s.connection == null || !allowed(s.editor)) return;
        s.before = string(s.connection.getTextBeforeCursor(64, 0));
        s.after = string(s.connection.getTextAfterCursor(64, 0));
        s.selection = string(s.connection.getSelectedText(0));
        if (s.before == null || s.after == null) { message("Cannot safely identify the insertion point."); return; }
        snapshotSelection(s);
        if (s.selectionStart<0 || s.selectionEnd<0) { message("This editor cannot safely replace provisional text."); return; }
        current = s; busy = true;
        publish(s);
        beginCapture(s);
        worker.execute(() -> transcribe(s));
    }
    private void stop(Session s) {
        if (current != s) return;
        s.stop = true;
        publish(s);
    }
    private void publish(Session s) {
        if (current != s || s.cancelled.get()) return;
        State state = s.stop ? State.FINISHING : s.paused ? State.PAUSED : s.speaking ? State.SPEAKING
                : s.transcribing ? State.PROCESSING : State.LISTENING;
        if (s.shown != state) {
            s.shown = state;
            host.toolbar(state, () -> stop(s), () -> togglePause(s));
        }
    }
    private void beginCapture(Session s) {
        int generation = ++s.generation;
        s.captures.incrementAndGet();
        microphone.execute(() -> capture(s, generation));
    }
    private boolean captureEnded(Session s, int generation) {
        return s.stop || s.paused || s.cancelled.get() || s.generation != generation;
    }
    private void togglePause(Session s) {
        if (current != s || s.stop || s.cancelled.get()) return;
        if (s.paused) {
            if (!sameEditor(s)) { cancel(); return; }
            s.paused = false; beginCapture(s);
        } else {
            s.paused = true; s.generation++;
            // Unblock AudioRecord immediately; its capture task flushes speech and releases it.
            synchronized (s) {
                if (s.recorder != null) try { s.recorder.stop(); } catch (IllegalStateException ignored) { }
            }
        }
        s.speaking = false; host.level(0); publish(s);
    }
    private void meter(Session s, long packed) {
        meter(s, Float.intBitsToFloat((int)(packed >>> 32)), (packed & 1L) != 0);
    }
    private void meter(Session s, float level, boolean speech) {
        s.level = level; s.detectedSpeech = speech;
        if (s.meterPosted.compareAndSet(false,true)) main.post(() -> {
            s.meterPosted.set(false);
            if (current != s || s.stop || s.paused || s.cancelled.get()) return;
            s.speaking = s.detectedSpeech; host.level(s.level); publish(s);
        });
    }
    private static String string(CharSequence s) { return s == null ? null : s.toString(); }
    private static final class QueueFull extends IllegalStateException {
        QueueFull() { super("Recognition cannot keep up. Please try shorter dictation."); }
    }
    private void enqueue(Session s, float[] pcm) { enqueue(s,pcm,true); }
    private void enqueue(Session s, float[] pcm, boolean terminal) {
        if (s.streaming) {
            // Streaming requires every PCM block, including a flush marker on pause.
            if (s.cancelled.get() || !s.segments.offer(new Chunk(pcm,terminal,0))) {
                Arrays.fill(pcm,0);
                if (!s.cancelled.get()) throw new QueueFull();
            }
            return;
        }
        synchronized (s.segments) {
            // Keep only the newest queued draft for a sentence; never drop final audio.
            for (Chunk old : s.segments) if (!old.terminal && old.utterance==s.utterance
                    && s.segments.remove(old)) Arrays.fill(old.audio,0);
            Chunk chunk=new Chunk(pcm,terminal,s.utterance);
            if (terminal) s.utterance++;
            if (s.cancelled.get() || !s.segments.offer(chunk)) {
                Arrays.fill(pcm,0);
                if (terminal && !s.cancelled.get()) throw new QueueFull();
            }
        }
    }
    private void record(Session s, int generation) throws Exception {
        short[] buffer = new short[s.streaming ? 1600 : SpeechSegmenter.FRAME];
        float floor = 0.003f;
        try (SpeechSegmenter segmenter = s.streaming ? null : new SpeechSegmenter(vadModel(context),FINAL_PAUSE_MS)) {
            s.stats.captureError = Failure.MICROPHONE_FAILED;
            int min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) throw new IllegalStateException("16 kHz recording is not supported");
            synchronized (s) {
                if (captureEnded(s,generation)) return;
                // Permission may have changed while the model loaded or dictation was paused.
                if (androidx.core.content.ContextCompat.checkSelfPermission(context,
                        android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    throw new SecurityException("Microphone permission required");
                }
                s.recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 6400));
                if (s.recorder.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("Microphone unavailable");
                s.recorder.startRecording();
                if (s.recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException("Microphone did not start");
            }
            int frames = 0, sincePreview = 0, quietFrames = 0;
            while (!captureEnded(s,generation)) {
                s.stats.captureError = Failure.MICROPHONE_FAILED;
                int filled = 0;
                while (filled < buffer.length && !captureEnded(s,generation)) {
                    int n = s.recorder.read(buffer, filled, buffer.length-filled);
                    if (n <= 0) {
                        if (captureEnded(s,generation)) break;
                        throw new IllegalStateException("Audio capture failed");
                    }
                    filled += n;
                }
                if (s.cancelled.get()) break;
                if (filled > 0) {
                    if (s.streaming) {
                        float[] pcm=new float[filled];
                        double energy=0;
                        for(int i=0;i<filled;i++) {
                            pcm[i]=buffer[i]/32768f;
                            energy+=pcm[i]*pcm[i];
                        }
                        // This level gate drives animation and estimates speech duration. TinyASR owns speech detection.
                        float rms=(float)Math.sqrt(energy/filled);
                        boolean speaking=rms>Math.max(.008f, floor*2.5f);
                        if(!speaking) floor=.9f*floor+.1f*rms;
                        if (speaking) s.stats.speechSamples += filled;
                        meter(s,speaking?Math.min(1f,rms*20):0f,speaking);
                        enqueue(s,pcm,false);
                        continue;
                    }
                    s.stats.captureError = Failure.VAD_FAILED;
                    float[] segment = segmenter.accept(buffer,filled);
                    long level=segmenter.meter();
                    if ((level & 1L) != 0) s.stats.speechSamples += filled;
                    if ((++frames & 1) == 0) meter(s,level);
                    quietFrames=(level&1L)!=0 ? 0 : quietFrames+1;
                    sincePreview++;
                    if (segment != null) { enqueue(s,segment); sincePreview=0; }
                    else if (sincePreview>=30 || (quietFrames==PREVIEW_FRAMES && sincePreview>=PREVIEW_FRAMES)) {
                        float[] preview=segmenter.preview();
                        if (preview!=null) enqueue(s,preview,false);
                        sincePreview=0;
                    }
                }
            }
            if (!s.cancelled.get()) {
                s.stats.captureError = Failure.VAD_FAILED;
                float[] segment = s.streaming ? new float[0] : segmenter.finish();
                if (segment != null) enqueue(s,segment);
            }
        } finally { Arrays.fill(buffer, (short)0); release(s); }
    }
    static byte[] vadModel(Context context) throws java.io.IOException {
        try (java.io.InputStream in = context.getAssets().open("koyal/silero-vad-16k.onnx");
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int n;
            while ((n=in.read(buffer))!=-1) out.write(buffer,0,n);
            return out.toByteArray();
        }
    }

    private void failed(Session s, Throwable e, Failure stage) {
        main.post(() -> {
            if (current != s || s.cancelled.get()) return;
            Failure failure = e instanceof OutOfMemoryError ? Failure.OUT_OF_MEMORY
                    : e instanceof QueueFull ? Failure.QUEUE_FULL : stage;
            finish(false, failure);
            message("Voice typing failed: " + failure.name());
        });
    }
    private void capture(Session s, int generation) {
        try {
            if (testAudio == null) record(s,generation);
            else while (!captureEnded(s,generation)) {
                float[] pcm = testAudio.read(s.cancelled, () -> captureEnded(s,generation));
                if (pcm == null) {
                    if (!captureEnded(s,generation)) s.stop = true; // finite prerecorded test source
                    break;
                }
                enqueue(s, pcm, testAudio.terminal());
            }
        } catch (Exception | LinkageError | OutOfMemoryError e) { failed(s, e, s.stats.captureError); }
        finally { release(s); s.captures.decrementAndGet(); }
    }
    private void transcribe(Session s) {
        KoyalRecognizer recognizer = null;
        long loading = SystemClock.elapsedRealtime();
        try (TinyAsrStream stream = s.streaming && !s.cancelled.get()
                ? new TinyAsrStream(s.model.getAbsolutePath(), s.code, (text, complete) -> main.post(() -> {
                    if (current == s && !s.cancelled.get()) applyDraft(s, text, complete);
                })) : null) {
            // Warm the model concurrently with initial capture, not after the first pause.
            if (!s.streaming && testTranscriber == null && !s.cancelled.get())
                s.recognizer = recognizer = new KoyalRecognizer(s.model, KoyalModel.frontend(context));
            if (!s.cancelled.get()) s.stats.loadMs = SystemClock.elapsedRealtime() - loading;
            while (!s.cancelled.get() && (!s.stop || s.captures.get() > 0 || !s.segments.isEmpty())) {
                Chunk chunk = s.segments.poll(100, TimeUnit.MILLISECONDS);
                if (chunk == null) continue;
                float[] pcm=chunk.audio;
                if (stream != null) {
                    long begin = System.nanoTime();
                    try { stream.accept(pcm, chunk.terminal); }
                    finally {
                        s.stats.inferenceNs += System.nanoTime() - begin;
                        Arrays.fill(pcm, 0);
                    }
                    continue;
                }
                main.post(() -> {
                    if (current == s) { s.transcribing = true; publish(s); }
                });
                String text;
                long begin = System.nanoTime();
                try {
                    if (testTranscriber != null) text = testTranscriber.recognize(pcm, s.cancelled);
                    else {
                        if (recognizer == null) s.recognizer = recognizer = new KoyalRecognizer(s.model, KoyalModel.frontend(context));
                        text = recognizer.recognize(pcm, s.cancelled);
                    }
                } finally {
                    s.stats.inferenceNs += System.nanoTime() - begin;
                    Arrays.fill(pcm, 0);
                }
                CountDownLatch applied = new CountDownLatch(1);
                final String result = text;
                main.post(() -> {
                    try {
                        if (current == s && !s.cancelled.get()) {
                            if (testAudio != null && !testAudio.provisional()) { if (!result.isEmpty()) insert(s,result); }
                            else applyDraft(s,result,chunk.terminal);
                            s.transcribing = false; publish(s);
                        }
                    }
                    finally { applied.countDown(); }
                });
                while (!s.cancelled.get() && !applied.await(100, TimeUnit.MILLISECONDS)) { }
            }
        } catch (Exception | LinkageError | OutOfMemoryError e) { failed(s, e,
                s.stats.loadMs < 0 ? Failure.MODEL_LOAD_FAILED : Failure.TRANSCRIPTION_FAILED); }
        finally {
            if (recognizer != null) try { recognizer.close(); } catch (Exception e) { failed(s, e, Failure.TRANSCRIPTION_FAILED); }
            Chunk pending;
            while ((pending = s.segments.poll()) != null) Arrays.fill(pending.audio, 0);
            main.post(() -> { if (current == s) finish(true, null); busy = false; });
        }
    }
    private static void release(Session s) {
        synchronized (s) {
            if (s.recorder != null) {
                try { if (s.recorder.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) s.recorder.stop(); }
                catch (IllegalStateException ignored) { }
                s.recorder.release(); s.recorder = null;
            }
        }
    }
    private boolean sameEditor(Session s) {
        InputConnection now = host.connection();
        return current == s && !s.cancelled.get() && now == s.connection && host.editor() == s.editor
                && allowed(host.editor()) && selectionMatches(s) && java.util.Objects.equals(s.before, string(now.getTextBeforeCursor(64, 0)))
                && java.util.Objects.equals(s.after, string(now.getTextAfterCursor(64, 0)))
                && java.util.Objects.equals(s.selection, string(now.getSelectedText(0)));
    }
    private boolean selectionMatches(Session s) {
        ExtractedText t=s.connection.getExtractedText(new ExtractedTextRequest(),0);
        return t!=null && s.selectionStart==t.startOffset+t.selectionStart
                && s.selectionEnd==t.startOffset+t.selectionEnd;
    }
    private CharSequence styledDraft(String text) {
        android.text.SpannableString draft=new android.text.SpannableString(text);
        boolean dark=(context.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int flags=android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE | android.text.Spanned.SPAN_COMPOSING;
        // Composing spans are transient: finishComposingText removes them even on cancellation.
        draft.setSpan(new android.text.style.ForegroundColorSpan(dark?0xffb9a6ee:0xff6453a8),0,text.length(),flags);
        draft.setSpan(new android.text.style.UnderlineSpan(),0,text.length(),flags);
        return draft;
    }
    private void applyDraft(Session s, String text, boolean terminal) {
        if (!sameEditor(s)) { cancel(); return; }
        InputConnection connection=s.connection;
        if (s.draft!=null && !s.draft.equals(string(connection.getTextBeforeCursor(s.draft.length(),0)))) {
            cancel(); return;
        }
        boolean withdrawn = s.streaming && !terminal && text.isEmpty() && s.draft!=null;
        if (text.isEmpty() && !withdrawn) {
            if (terminal && s.draft!=null) {
                boolean finalized = connection.finishComposingText();
                s.draft = null;
                if (finalized) s.inserted++;
                else finish(false, Failure.INSERTION_FAILED);
            }
            return;
        }
        if (s.draft==null) {
            s.draftStart=Math.min(s.selectionStart,s.selectionEnd);
            if (s.streaming && !terminal) s.replacedSelection = s.selection;
        }
        String beforeDraft=s.draft==null ? s.before : string(connection.getTextBeforeCursor(s.draft.length()+1,0));
        boolean space=s.draft!=null ? s.draft.startsWith(" ")
                : s.inserted>0 && beforeDraft!=null && !beforeDraft.isEmpty()
                    && !Character.isWhitespace(beforeDraft.charAt(beforeDraft.length()-1));
        if (withdrawn) text = s.replacedSelection == null ? "" : s.replacedSelection;
        else if(space&&!Character.isWhitespace(text.charAt(0))) text=" "+text;
        inserting=true;
        connection.beginBatchEdit();
        boolean ok;
        try {
            // Re-establish exactly the verified draft range if the editor dropped its composing span.
            ok=s.draft==null || connection.setComposingRegion(s.draftStart,s.draftStart+s.draft.length());
            if(ok) ok=(terminal || withdrawn) ? connection.commitText(text,1) : connection.setComposingText(styledDraft(text),1);
            if(ok && withdrawn && !text.isEmpty())
                ok=connection.setSelection(s.draftStart,s.draftStart+text.length());
        } finally { connection.endBatchEdit(); inserting=false; }
        if(!ok) { finish(false, Failure.INSERTION_FAILED); message("This editor does not support provisional voice text."); return; }
        s.draft=(terminal || withdrawn)?null:text;
        if (s.draft==null) s.replacedSelection=null;
        if (terminal) {
            if (s.streaming && s.inserted == 0 && testAudio == null) VoiceDownloads.onVoiceInserted(s.code);
            s.inserted++;
        }
        s.before=string(connection.getTextBeforeCursor(64,0));
        s.after=string(connection.getTextAfterCursor(64,0));
        s.selection=string(connection.getSelectedText(0));
        snapshotSelection(s);
        s.ownSelections.add(s.selectionEnd);
        if(s.ownSelections.size()>8)s.ownSelections.remove();
    }
    private void insert(Session s, String text) {
        InputConnection now = host.connection();
        if (!sameEditor(s)) {
            cancel(); message("The input field changed. Transcript discarded."); return;
        }
        if (s.inserted > 0 && s.before != null && !s.before.isEmpty()
                && !Character.isWhitespace(s.before.charAt(s.before.length()-1))
                && !Character.isWhitespace(text.charAt(0))) text = " " + text;
        inserting = true;
        try { host.insert(text); } finally { inserting = false; }
        s.before = string(now.getTextBeforeCursor(64, 0));
        s.after = string(now.getTextAfterCursor(64, 0));
        s.selection = string(now.getSelectedText(0));
        snapshotSelection(s);
        s.inserted++;
    }
    private void snapshotSelection(Session s) {
        ExtractedText t = s.connection.getExtractedText(new ExtractedTextRequest(), 0);
        if (t != null) { s.selectionStart = t.startOffset + t.selectionStart; s.selectionEnd = t.startOffset + t.selectionEnd; }
        else s.selectionStart = s.selectionEnd = -1;
    }
    public boolean isActive() { return current!=null; }
    public boolean isInserting() { return inserting; }
    public void selectionChanged(int start, int end) {
        Session s = current;
        if (s == null || inserting) return;
        ExtractedText t = s.connection.getExtractedText(new ExtractedTextRequest(), 0);
        if (t == null || !selectionMatches(s) || ((s.selectionStart != start || s.selectionEnd != end)
                && !(start==end && s.ownSelections.contains(end)))
                || !java.util.Objects.equals(s.before, string(s.connection.getTextBeforeCursor(64, 0)))
                || !java.util.Objects.equals(s.after, string(s.connection.getTextAfterCursor(64, 0)))
                || !java.util.Objects.equals(s.selection, string(s.connection.getSelectedText(0)))) cancel();
    }
    /** Called before editor/keyboard lifecycle transitions and selection/input changes. */
    public void cancel() { finish(false, null); }
    private void finish(boolean completed, Failure error) {
        Session s = current; current = null;
        if (s == null) return;
        s.cancelled.set(true); s.stop = true;
        s.stats.finish(context, completed, s.inserted > 0, error);
        KoyalRecognizer recognizer = s.recognizer;
        if (recognizer != null) recognizer.cancel();
        synchronized (s) {
            if (s.recorder != null) try { s.recorder.stop(); } catch (IllegalStateException ignored) { }
        }
        // Leave visible draft text in place on cancellation; never rewrite a changed editor.
        if (s.draft!=null && host.connection()==s.connection && host.editor()==s.editor)
            s.connection.finishComposingText();
        s.before = s.after = s.selection = s.replacedSelection = null;
        host.compositionEnded();
        host.hideStatus();
    }
    public void destroy() { cancel(); worker.shutdownNow(); microphone.shutdownNow(); }
}
