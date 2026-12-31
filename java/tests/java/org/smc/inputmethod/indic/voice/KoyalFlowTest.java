/* SPDX-License-Identifier: Apache-2.0 */
package org.smc.inputmethod.indic.voice;

import android.content.Context;
import android.text.InputType;
import android.view.inputmethod.*;
import android.widget.EditText;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

@RunWith(AndroidJUnit4.class)
public class KoyalFlowTest {
    private final android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();
    private void ui(Runnable r) { instrumentation.runOnMainSync(r); }
    private final class EditorHost implements LocalVoiceInput.Host {
        EditText view;
        EditorInfo info;
        InputConnection connection;
        Runnable stop, pause;
        final CountDownLatch inserted = new CountDownLatch(1), hidden = new CountDownLatch(1);
        int inserts;
        String lastStatus;
        EditorHost() { ui(this::newEditor); }
        void newEditor() {
            view = new EditText(context); view.setInputType(InputType.TYPE_CLASS_TEXT);
            view.setText("prefix "); view.setSelection(view.length());
            info = new EditorInfo(); connection = view.onCreateInputConnection(info);
        }
        public EditorInfo editor() { return info; }
        public InputConnection connection() { return connection; }
        public void status(String text, boolean canStop, Runnable onStop, Runnable onCancel) {
            lastStatus = text; stop = onStop; pause = onCancel;
        }
        public void hideStatus() { hidden.countDown(); }
        public void insert(String text) { connection.commitText(text, 1); inserts++; inserted.countDown(); }
        String text() { AtomicReference<String> text = new AtomicReference<>(); ui(() -> text.set(view.getText().toString())); return text.get(); }
    }
    private float[] fixture() throws Exception { return fixture("fixture.pcm"); }
    private float[] fixture(String name) throws Exception {
        try (InputStream in = new FileInputStream(new File(context.getFilesDir(), "voice-test/" + name));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) != -1) out.write(b, 0, n);
            b = out.toByteArray(); float[] pcm = new float[b.length/2];
            for (int i=0; i<pcm.length; i++) pcm[i]=(short)((b[2*i]&255)|(b[2*i+1]<<8))/32768f;
            return pcm;
        }
    }
    private LocalVoiceInput.AudioSource once(float[] pcm) {
        AtomicBoolean supplied = new AtomicBoolean();
        return (c,s) -> supplied.getAndSet(true) ? null : pcm.clone();
    }
    private org.json.JSONObject lastSession() throws Exception {
        CompletableFuture<org.json.JSONObject> result = new CompletableFuture<>();
        VoiceSessionStats.Companion.read(context, data -> {
            result.complete(data);
            return kotlin.Unit.INSTANCE;
        });
        return result.get(5, TimeUnit.SECONDS);
    }

    @Test public void diagnosticsOnlySaveFailureCode() throws Exception {
        EditorHost host = new EditorHost();
        LocalVoiceInput input = new LocalVoiceInput(context, host, once(new float[8000]), (pcm,c) -> {
            throw new IllegalStateException("private details");
        });
        try {
            ui(() -> input.start("ml"));
            assertTrue(host.hidden.await(10, TimeUnit.SECONDS));
            org.json.JSONObject data = lastSession();
            assertEquals("TRANSCRIPTION_FAILED", data.getString("error"));
            assertFalse(data.getBoolean("completed"));
            assertFalse(data.getBoolean("inserted"));
            assertFalse(data.toString().contains("private details"));
            assertFalse(data.toString().contains("prefix"));
        } finally { ui(input::destroy); }
    }

    @Test public void withdrawnStreamingDraftRestoresSelection() throws Exception {
        org.junit.Assume.assumeTrue(new File(context.getFilesDir(), "voice-test/withdrawn-ur.pcm").exists());
        EditorHost host = new EditorHost();
        ui(() -> {
            host.view.setText("before OLD after");
            host.view.setSelection(7, 10);
        });
        LocalVoiceInput input = streamingInput(host, fixture("withdrawn-ur.pcm"));
        try {
            ui(() -> input.start("ur"));
            assertTrue(host.hidden.await(120, TimeUnit.SECONDS));
            assertEquals("before OLD after", host.text());
            ui(() -> {
                assertEquals(7, host.view.getSelectionStart());
                assertEquals(10, host.view.getSelectionEnd());
            });
        } finally { ui(input::destroy); }
    }

    private LocalVoiceInput streamingInput(EditorHost host, float[] audio) {
        return new LocalVoiceInput(context, host, new LocalVoiceInput.AudioSource() {
            int offset;
            public float[] read(AtomicBoolean cancelled, java.util.function.BooleanSupplier stopped) {
                if (offset == audio.length) return null;
                int start = offset;
                offset = Math.min(audio.length, offset + 1600);
                return java.util.Arrays.copyOfRange(audio, start, offset);
            }
            public boolean terminal() { return offset == audio.length; }
        }, null);
    }

    @Test public void englishSpeechStreamsIntoEditor() throws Exception {
        EditorHost host = new EditorHost();
        LocalVoiceInput input = streamingInput(host, fixture("english.pcm"));
        try {
            ui(() -> input.start("en"));
            assertTrue(host.hidden.await(240, TimeUnit.SECONDS));
            String text = host.text().toLowerCase(java.util.Locale.ROOT);
            assertTrue(text, text.startsWith("prefix ") && text.contains("positive"));
            ui(() -> assertEquals(-1, BaseInputConnection.getComposingSpanStart(host.view.getText())));
        } finally { ui(input::destroy); }
    }

    // Staged test packs and prerecorded PCM only. Never access the microphone.
    @Test public void hindiAndTamilUseKoyal() throws Exception {
        for (String code : new String[]{"hi", "ta"}) {
            org.junit.Assume.assumeTrue(new File(context.getFilesDir(), "voice-test/" + code + ".pcm").isFile());
            AtomicReference<File> model = new AtomicReference<>();
            ui(() -> model.set(org.smc.inputmethod.indic.languagepack.VoiceDownloads.installedDirectory(code)));
            assertEquals(new File(context.getNoBackupFilesDir(), "voices/" + code + "/1"), model.get());
            try (KoyalRecognizer recognizer = new KoyalRecognizer(model.get(), KoyalModel.frontend(context))) {
                String text = recognizer.recognize(fixture(code + ".pcm"), new AtomicBoolean());
                int start = code.equals("hi") ? 0x0900 : 0x0b80;
                assertTrue(code + " expected native script", text.codePoints().anyMatch(c -> c >= start && c < start + 128));
            }
        }
    }

    // Run on physical ARM64 as well. Emulator translation masked the 1.23.2
    // regression where VAD detected speech but the Koyal encoder returned blanks.
    @Test public void malayalamAfterEnglishUsesIndependentRuntime() throws Exception {
        englishSpeechStreamsIntoEditor();
        File model = org.smc.inputmethod.indic.languagepack.VoiceDownloads.installedDirectory("ml");
        assertNotNull(model);
        float[] audio = fixture();
        StringBuilder transcript = new StringBuilder();
        try (SpeechSegmenter vad = new SpeechSegmenter(LocalVoiceInput.vadModel(context), 1120);
             KoyalRecognizer recognizer = new KoyalRecognizer(model, KoyalModel.frontend(context))) {
            short[] frame = new short[SpeechSegmenter.FRAME];
            for (int i = 0; i < audio.length; i += frame.length) {
                int n = Math.min(audio.length - i, frame.length);
                for (int k = 0; k < n; k++) frame[k] = (short) (audio[i+k] * 32768f);
                float[] segment = vad.accept(frame, n);
                if (segment != null) transcript.append(recognizer.recognize(segment, new AtomicBoolean()));
            }
            float[] tail = vad.finish();
            if (tail != null) transcript.append(recognizer.recognize(tail, new AtomicBoolean()));
        }
        assertTrue(transcript.toString(), transcript.toString().contains("ദൂരം"));
    }

    @Test public void consecutiveSegmentsInsertInOrderWhileCaptureContinues() throws Exception {
        EditorHost host = new EditorHost();
        AtomicInteger reads = new AtomicInteger(), decoded = new AtomicInteger();
        CountDownLatch secondCaptured = new CountDownLatch(1);
        LocalVoiceInput input = new LocalVoiceInput(context, host, (c,stop) -> {
            int n = reads.incrementAndGet();
            if (n <= 2) { if (n == 2) secondCaptured.countDown(); return new float[8000]; }
            while (!stop.getAsBoolean() && !c.get()) Thread.sleep(10);
            return null;
        }, (pcm,c) -> {
            assertTrue(secondCaptured.await(10, TimeUnit.SECONDS));
            return decoded.incrementAndGet() == 1 ? "first." : "second.";
        });
        try {
            ui(() -> input.start("ml"));
            long deadline = System.currentTimeMillis() + 10000;
            while (!host.text().equals("prefix first. second.") && System.currentTimeMillis() < deadline) Thread.sleep(20);
            assertEquals("prefix first. second.", host.text());
            assertEquals(2, host.inserts); assertEquals(1, host.hidden.getCount());
            ui(() -> { input.selectionChanged(host.view.getSelectionStart(), host.view.getSelectionEnd()); host.stop.run(); });
            assertTrue(host.hidden.await(10, TimeUnit.SECONDS));
            org.json.JSONObject data = lastSession();
            assertTrue(data.getBoolean("completed"));
            assertTrue(data.getBoolean("inserted"));
            assertFalse(data.has("error"));
            assertEquals("ml", data.getString("language"));
            assertTrue(data.getLong("ramMb") > 0);
            assertTrue(data.getLong("inferenceMs") >= 0);
            assertFalse(data.toString().contains("first."));
        } finally { ui(input::destroy); }
    }
    @Test public void cancelledSessionDiscardsAllQueuedSegments() throws Exception {
        EditorHost host = new EditorHost();
        AtomicInteger reads = new AtomicInteger();
        CountDownLatch decoding = new CountDownLatch(1), resume = new CountDownLatch(1);
        LocalVoiceInput input = new LocalVoiceInput(context, host,
            (c,s) -> reads.incrementAndGet() <= 3 ? new float[8000] : null,
            (pcm,c) -> { decoding.countDown(); resume.await(10, TimeUnit.SECONDS); return "discard"; });
        try {
            ui(() -> input.start("ml")); assertTrue(decoding.await(10, TimeUnit.SECONDS));
            ui(input::cancel); resume.countDown(); Thread.sleep(300); instrumentation.waitForIdleSync();
            assertEquals("prefix ", host.text()); assertEquals(0, host.inserts);
        } finally { resume.countDown(); ui(input::destroy); }
    }
    @Test public void recordedSpeechAutomaticallyInsertsWithoutConfirmation() throws Exception {

        float[] audio = fixture();
        EditorHost host = new EditorHost();
        AtomicInteger segments = new AtomicInteger();
        LocalVoiceInput input = new LocalVoiceInput(context, host, (c,stop) -> segments.incrementAndGet() <= 2 ? audio.clone() : null, null);
        try {
            ui(() -> input.start("ml")); // Same entry point as the keyboard microphone. No Start/Insert action.
            assertTrue(host.hidden.await(420, TimeUnit.SECONDS));
            assertEquals("prefix പോയിന്റ് മരിയനും പെയർമോണ്ടും തമ്മിലുള്ള ദൂരം ഒറ്റപ്പെട്ട ബാക്ക്വുഡ് ഭൂപ്രദേശങ്ങളിലൂടെ. പോയിന്റ് മരിയനും പെയർമോണ്ടും തമ്മിലുള്ള ദൂരം ഒറ്റപ്പെട്ട ബാക്ക്വുഡ് ഭൂപ്രദേശങ്ങളിലൂടെ.", host.text());
            assertEquals(2, host.inserts);
        } finally { ui(input::destroy); }
    }
    @Test public void changingEditorDiscardsPendingTranscript() throws Exception { changedTarget(false); }
    @Test public void changingTextDiscardsPendingTranscript() throws Exception { changedTarget(true); }
    private void changedTarget(boolean textOnly) throws Exception {
        EditorHost host = new EditorHost();
        CountDownLatch transcribing = new CountDownLatch(1), release = new CountDownLatch(1);
        LocalVoiceInput input = new LocalVoiceInput(context, host, once(new float[8000]), (pcm,c) -> {
            transcribing.countDown(); assertTrue(release.await(10, TimeUnit.SECONDS)); return "must not insert";
        });
        try {
            ui(() -> input.start("ml")); assertTrue(transcribing.await(10, TimeUnit.SECONDS));
            ui(() -> { if (textOnly) { host.view.setText("changed"); host.view.setSelection(host.view.length()); } else host.newEditor(); });
            release.countDown(); assertTrue(host.hidden.await(10, TimeUnit.SECONDS));
            assertEquals(textOnly ? "changed" : "prefix ", host.text()); assertEquals(0, host.inserts);
        } finally { release.countDown(); ui(input::destroy); }
    }
    @Test public void cancelStopsCaptureWithoutTranscription() throws Exception {
        EditorHost host = new EditorHost();
        CountDownLatch recording = new CountDownLatch(1), stopped = new CountDownLatch(1);
        AtomicBoolean transcribed = new AtomicBoolean();
        LocalVoiceInput input = new LocalVoiceInput(context, host, (cancelled, stop) -> {
            recording.countDown();
            while (!cancelled.get()) Thread.sleep(10);
            stopped.countDown(); return new float[8000];
        }, (pcm,c) -> { transcribed.set(true); return "must not insert"; });
        try {
            ui(() -> input.start("ml")); assertTrue(recording.await(10, TimeUnit.SECONDS)); ui(input::cancel);
            assertTrue(stopped.await(10, TimeUnit.SECONDS)); instrumentation.waitForIdleSync();
            assertFalse(transcribed.get()); assertEquals("prefix ", host.text());
        } finally { ui(input::destroy); }
    }
    @Test public void stopTranscribesAndAutomaticallyInserts() throws Exception {
        EditorHost host = new EditorHost();
        CountDownLatch recording = new CountDownLatch(1);
        LocalVoiceInput input = new LocalVoiceInput(context, host, (cancelled, stopped) -> {
            recording.countDown(); while (!stopped.getAsBoolean()) Thread.sleep(10); return new float[8000];
        }, (pcm,c) -> "dictated text");
        try {
            ui(() -> input.start("ml")); assertTrue(recording.await(10, TimeUnit.SECONDS)); ui(() -> host.stop.run());
            assertTrue(host.inserted.await(10, TimeUnit.SECONDS)); assertEquals("prefix dictated text", host.text());
        } finally { ui(input::destroy); }
    }
    @Test public void automaticallyInsertsAtCursor() throws Exception { cursorAndSelection(false); }
    @Test public void automaticallyReplacesActiveSelection() throws Exception { cursorAndSelection(true); }
    private void cursorAndSelection(boolean selection) throws Exception {
        EditorHost host = new EditorHost();
        ui(() -> {
            host.view.setText(selection ? "left old right" : "left right");
            if (selection) host.view.setSelection(5, 8); else host.view.setSelection(5);
        });
        LocalVoiceInput input = new LocalVoiceInput(context, host, once(new float[8000]),
                (pcm,c) -> selection ? "new" : "new ");
        try {
            ui(() -> input.start("ml")); assertTrue(host.inserted.await(10, TimeUnit.SECONDS));
            assertEquals("left new right", host.text()); assertEquals(1, host.inserts);
        } finally { ui(input::destroy); }
    }
    @Test public void dismissingKeyboardDuringInferenceDiscardsResult() throws Exception {
        EditorHost host = new EditorHost();
        CountDownLatch transcribing = new CountDownLatch(1), release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        LocalVoiceInput input = new LocalVoiceInput(context, host, once(new float[8000]), (pcm,c) -> {
            transcribing.countDown(); assertTrue(release.await(10, TimeUnit.SECONDS)); return "late result";
        }, executor);
        try {
            ui(() -> input.start("ml")); assertTrue(transcribing.await(10, TimeUnit.SECONDS));
            ui(input::cancel); // The same hook used by LatinIME.onWindowHidden/onFinishInputView.
            release.countDown(); executor.submit(() -> {}).get(10, TimeUnit.SECONDS);
            instrumentation.waitForIdleSync();
            assertEquals("prefix ", host.text()); assertEquals(0, host.inserts);
            org.json.JSONObject data = lastSession();
            assertFalse(data.getBoolean("completed"));
            assertFalse(data.getBoolean("inserted"));
            assertFalse(data.has("error"));
        } finally { release.countDown(); ui(input::destroy); }
    }
    @Test public void actualMutedEmulatorMicrophoneStaysOpenAcrossSilenceAndStops() throws Exception {
        org.junit.Assume.assumeTrue(android.os.Build.HARDWARE.equals("ranchu")
                && "true".equals(InstrumentationRegistry.getArguments().getString("muted_emulator")));

        EditorHost host = new EditorHost();
        android.media.AudioManager audio = context.getSystemService(android.media.AudioManager.class);
        LocalVoiceInput input = new LocalVoiceInput(context, host);
        try {
            ui(() -> input.start("ml")); Thread.sleep(13000);
            assertFalse(audio.getActiveRecordingConfigurations().isEmpty());
            assertEquals(1, host.hidden.getCount()); assertEquals(0, host.inserts);
            ui(() -> host.stop.run()); assertTrue(host.hidden.await(5, TimeUnit.SECONDS));
            assertTrue(audio.getActiveRecordingConfigurations().isEmpty());
            assertEquals("prefix ", host.text());
        } finally { ui(input::destroy); }
    }
    @Test public void userCursorMovementCancelsSession() throws Exception {
        EditorHost host = new EditorHost();
        CountDownLatch recording = new CountDownLatch(1);
        LocalVoiceInput input = new LocalVoiceInput(context, host, (c,s) -> {
            recording.countDown(); while (!c.get()) Thread.sleep(10); return null;
        }, (p,c) -> "bad");
        try {
            ui(() -> input.start("ml")); assertTrue(recording.await(5, TimeUnit.SECONDS));
            ui(() -> { host.view.setSelection(0); input.selectionChanged(0,0); });
            assertTrue(host.hidden.await(5, TimeUnit.SECONDS)); assertEquals(0, host.inserts);
        } finally { ui(input::destroy); }
    }
    @Test public void pauseFlushesThenResumeStartsNewCaptureInSameEditor() throws Exception {
        EditorHost host=new EditorHost(); AtomicInteger active=new AtomicInteger(), captures=new AtomicInteger(), decoded=new AtomicInteger();
        LocalVoiceInput input=new LocalVoiceInput(context,host,(cancelled,ended)->{
            captures.incrementAndGet();active.incrementAndGet();
            try {while(!ended.getAsBoolean()&&!cancelled.get()) Thread.sleep(5);return new float[8000];}
            finally {active.decrementAndGet();}
        },(pcm,c)->decoded.incrementAndGet()==1?"first.":"second.");
        try {
            ui(() -> input.start("ml"));awaitCount(active,1);ui(()->host.pause.run());awaitCount(active,0);
            assertTrue(host.inserted.await(5,TimeUnit.SECONDS));assertEquals("Mic paused",host.lastStatus);
            assertEquals(1,host.hidden.getCount());assertEquals("prefix first.",host.text());
            ui(()->host.pause.run());awaitCount(active,1);assertEquals(2,captures.get());
            ui(()->host.stop.run());assertTrue(host.hidden.await(5,TimeUnit.SECONDS));
            assertEquals("prefix first. second.",host.text());assertEquals(0,active.get());
        }finally{ui(input::destroy);}
    }
    @Test public void editorChangeWhilePausedPreventsResume() throws Exception {
        EditorHost host=new EditorHost();AtomicInteger active=new AtomicInteger(),captures=new AtomicInteger();
        LocalVoiceInput input=new LocalVoiceInput(context,host,(c,end)->{
            captures.incrementAndGet();active.incrementAndGet();
            try {while(!end.getAsBoolean()&&!c.get())Thread.sleep(5);return null;}
            finally {active.decrementAndGet();}
        },(pcm,c)->"bad");
        try {
            ui(() -> input.start("ml"));awaitCount(active,1);ui(()->host.pause.run());awaitCount(active,0);
            ui(()->{host.newEditor();host.pause.run();});assertTrue(host.hidden.await(5,TimeUnit.SECONDS));
            assertEquals(1,captures.get());assertEquals("prefix ",host.text());
        }finally{ui(input::destroy);}
    }
    private void awaitCount(AtomicInteger counter,int expected) throws Exception {
        long deadline=System.currentTimeMillis()+5000;
        while(counter.get()!=expected&&System.currentTimeMillis()<deadline)Thread.sleep(10);
        assertEquals(expected,counter.get());
    }
    @Test public void mutedEmulatorPauseResumeReleasesMicrophone() throws Exception {
        org.junit.Assume.assumeTrue(android.os.Build.HARDWARE.equals("ranchu")
                && "true".equals(InstrumentationRegistry.getArguments().getString("muted_emulator")));
        EditorHost host=new EditorHost();
        android.media.AudioManager audio=context.getSystemService(android.media.AudioManager.class);
        LocalVoiceInput input=new LocalVoiceInput(context,host);
        try {
            ui(() -> input.start("ml"));Thread.sleep(1200);assertFalse(audio.getActiveRecordingConfigurations().isEmpty());
            ui(()->host.pause.run());Thread.sleep(300);assertTrue(audio.getActiveRecordingConfigurations().isEmpty());
            assertEquals("Mic paused",host.lastStatus);
            ui(()->host.pause.run());Thread.sleep(500);assertFalse(audio.getActiveRecordingConfigurations().isEmpty());
            ui(()->host.stop.run());assertTrue(host.hidden.await(8,TimeUnit.SECONDS));
            assertTrue(audio.getActiveRecordingConfigurations().isEmpty());assertEquals(0,host.inserts);
        }finally{ui(input::destroy);}
    }
    private void awaitText(EditorHost host,String expected) throws Exception {
        long end=System.currentTimeMillis()+5000;
        while(!expected.equals(host.text())&&System.currentTimeMillis()<end)Thread.sleep(10);
        assertEquals(expected,host.text());
    }
    private LocalVoiceInput draftInput(EditorHost host,CountDownLatch next,AtomicInteger reads) {
        return new LocalVoiceInput(context,host,new LocalVoiceInput.AudioSource() {
            public boolean provisional(){return true;}
            public boolean terminal(){return reads.get()==2;}
            public float[] read(AtomicBoolean cancelled,java.util.function.BooleanSupplier stopped) throws Exception {
                int n=reads.incrementAndGet();
                if(n>2)return null;
                if(n==2)while(!cancelled.get()&&!next.await(10,TimeUnit.MILLISECONDS)){}
                float[] pcm=new float[8000];pcm[0]=n;return pcm;
            }
        },(pcm,c)->pcm[0]==1?"draft":"corrected sentence.");
    }
    @Test public void provisionalWordsAreReplacedAndFinalizedAtCursor() throws Exception {
        EditorHost host=new EditorHost();ui(()->{host.view.setText("before after");host.view.setSelection(7);});
        CountDownLatch next=new CountDownLatch(1);LocalVoiceInput input=draftInput(host,next,new AtomicInteger());
        try {ui(() -> input.start("ml"));awaitText(host,"before draftafter");
            ui(()->{
                assertTrue(BaseInputConnection.getComposingSpanStart(host.view.getText())>=0);
                android.text.Editable value=host.view.getText();
                android.text.style.ForegroundColorSpan[] colors=value.getSpans(0,value.length(),android.text.style.ForegroundColorSpan.class);
                assertEquals(1,colors.length);
                assertTrue((value.getSpanFlags(colors[0])&android.text.Spanned.SPAN_COMPOSING)!=0);
                assertEquals(1,value.getSpans(0,value.length(),android.text.style.UnderlineSpan.class).length);
            });
            next.countDown();assertTrue(host.hidden.await(5,TimeUnit.SECONDS));
            assertEquals("before corrected sentence.after",host.text());
            ui(()->{
                android.text.Editable value=host.view.getText();
                assertEquals(-1,BaseInputConnection.getComposingSpanStart(value));
                assertEquals(0,value.getSpans(0,value.length(),android.text.style.ForegroundColorSpan.class).length);
                assertEquals(0,value.getSpans(0,value.length(),android.text.style.UnderlineSpan.class).length);
            });
        }finally{next.countDown();ui(input::destroy);}
    }
    @Test public void provisionalWordsReplaceSelectionWithoutDuplicating() throws Exception {
        EditorHost host=new EditorHost();ui(()->{host.view.setText("before OLD after");host.view.setSelection(7,10);});
        CountDownLatch next=new CountDownLatch(1);LocalVoiceInput input=draftInput(host,next,new AtomicInteger());
        try {ui(() -> input.start("ml"));awaitText(host,"before draft after");next.countDown();
            assertTrue(host.hidden.await(5,TimeUnit.SECONDS));assertEquals("before corrected sentence. after",host.text());
        }finally{next.countDown();ui(input::destroy);}
    }
    @Test public void changedEditorCannotReceiveDraftRevision() throws Exception {
        EditorHost host=new EditorHost();CountDownLatch next=new CountDownLatch(1);
        LocalVoiceInput input=draftInput(host,next,new AtomicInteger());
        try {ui(() -> input.start("ml"));awaitText(host,"prefix draft");ui(host::newEditor);next.countDown();
            assertTrue(host.hidden.await(5,TimeUnit.SECONDS));assertEquals("prefix ",host.text());
        }finally{next.countDown();ui(input::destroy);}
    }
    @Test public void dismissingPreservesVisibleDraftAndDiscardsLateCorrection() throws Exception {
        EditorHost host=new EditorHost();CountDownLatch next=new CountDownLatch(1);
        LocalVoiceInput input=draftInput(host,next,new AtomicInteger());
        try {ui(() -> input.start("ml"));awaitText(host,"prefix draft");ui(input::cancel);next.countDown();Thread.sleep(200);
            assertEquals("prefix draft",host.text());
            ui(()->{
                android.text.Editable value=host.view.getText();
                assertEquals(-1,BaseInputConnection.getComposingSpanStart(value));
                assertEquals(0,value.getSpans(0,value.length(),android.text.style.ForegroundColorSpan.class).length);
                assertEquals(0,value.getSpans(0,value.length(),android.text.style.UnderlineSpan.class).length);
            });
        }finally{next.countDown();ui(input::destroy);}
    }
    @Test public void realMalayalamDraftIsRevisedUsingFullContext() throws Exception {
        float[] audio=fixture();
        EditorHost host=new EditorHost();CountDownLatch next=new CountDownLatch(1);AtomicInteger reads=new AtomicInteger();
        LocalVoiceInput input=new LocalVoiceInput(context,host,new LocalVoiceInput.AudioSource(){
            public boolean provisional(){return true;}
            public boolean terminal(){return reads.get()==2;}
            public float[] read(AtomicBoolean c,java.util.function.BooleanSupplier stopped)throws Exception {
                int n=reads.incrementAndGet();if(n>2)return null;
                if(n==2)while(!c.get()&&!next.await(10,TimeUnit.MILLISECONDS)){}
                return java.util.Arrays.copyOf(audio,n==1?80000:160000);
            }
        },null);
        try {
            long started=android.os.SystemClock.elapsedRealtime();ui(() -> input.start("ml"));
            long deadline=System.currentTimeMillis()+240000;
            while("prefix ".equals(host.text())&&System.currentTimeMillis()<deadline)Thread.sleep(20);
            assertNotEquals("prefix ",host.text());
            android.util.Log.i("KoyalDraft","first_draft_with_load_ms="+(android.os.SystemClock.elapsedRealtime()-started));
            ui(()->{
                assertTrue(BaseInputConnection.getComposingSpanStart(host.view.getText())>=0);
                android.text.Editable value=host.view.getText();
                android.text.style.ForegroundColorSpan[] colors=value.getSpans(0,value.length(),android.text.style.ForegroundColorSpan.class);
                assertEquals(1,colors.length);
                assertTrue((value.getSpanFlags(colors[0])&android.text.Spanned.SPAN_COMPOSING)!=0);
                assertEquals(1,value.getSpans(0,value.length(),android.text.style.UnderlineSpan.class).length);
            });
            next.countDown();assertTrue(host.hidden.await(240,TimeUnit.SECONDS));
            assertEquals("prefix പോയിന്റ് മരിയനും പെയർമോണ്ടും തമ്മിലുള്ള ദൂരം ഒറ്റപ്പെട്ട ബാക്ക്വുഡ് ഭൂപ്രദേശങ്ങളിലൂടെ.",host.text());
            ui(()->{
                android.text.Editable value=host.view.getText();
                assertEquals(-1,BaseInputConnection.getComposingSpanStart(value));
                assertEquals(0,value.getSpans(0,value.length(),android.text.style.ForegroundColorSpan.class).length);
                assertEquals(0,value.getSpans(0,value.length(),android.text.style.UnderlineSpan.class).length);
            });
        }finally{next.countDown();ui(input::destroy);}
    }
    @Test public void cursorMovementPreservesDraftAndPreventsCorrection() throws Exception {
        EditorHost host=new EditorHost();CountDownLatch next=new CountDownLatch(1);
        LocalVoiceInput input=draftInput(host,next,new AtomicInteger());
        try {ui(() -> input.start("ml"));awaitText(host,"prefix draft");
            ui(()->{host.view.setSelection(0);input.selectionChanged(0,0);});
            next.countDown();Thread.sleep(200);assertEquals("prefix draft",host.text());
            assertEquals(0,host.hidden.getCount());
        }finally{next.countDown();ui(input::destroy);}
    }
    @Test public void passwordFieldDoesNotStartCapture() {
        EditorHost host = new EditorHost();
        AtomicBoolean captured = new AtomicBoolean();
        LocalVoiceInput input = new LocalVoiceInput(context, host, (c,s) -> { captured.set(true); return new float[8000]; }, (p,c) -> "bad");
        try {
            ui(() -> { host.info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD; input.start("ml"); });
            assertNull(host.lastStatus); assertFalse(captured.get()); assertEquals("prefix ", host.text());
        } finally { ui(input::destroy); }
    }
}
