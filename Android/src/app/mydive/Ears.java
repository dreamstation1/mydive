package app.mydive;

import android.Manifest;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.List;

/** Turns speech into words, with the phone's own recognizer. Main thread only. */
final class Ears implements RecognitionListener {
    interface Listener { void heard(String words); void partly(String words); void changed(); }
    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable next = this::listen;
    private SpeechRecognizer recognizer;
    private boolean local, always, once, over;
    private int misses;
    private long began;
    boolean open;

    Ears(Context context, Listener listener) {
        this.context = context; this.listener = listener;
        if (Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) prepare();
    }
    private Intent intent() {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
    }
    /** The recognizer inside the phone is quicker and makes no beep. It may first have to fetch Korean. */
    private void prepare() {
        SpeechRecognizer asked = SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
        asked.checkRecognitionSupport(intent(), main::post, new RecognitionSupportCallback() {
            private boolean korean(List<String> all) { return all.stream().anyMatch(s -> s.startsWith("ko")); }
            @Override public void onSupportResult(RecognitionSupport support) {
                if (korean(support.getInstalledOnDeviceLanguages())) { local = true; close(); again(100); }
                else if (korean(support.getSupportedOnDeviceLanguages())) asked.triggerModelDownload(intent());
                main.postDelayed(asked::destroy, 5000);
            }
            @Override public void onError(int error) { asked.destroy(); }
        });
    }

    boolean allowed() { return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }
    boolean able() { return allowed() && (local || SpeechRecognizer.isRecognitionAvailable(context)); }
    void always(boolean on) { always = on; if (on) again(0); else if (!once) close(); }
    void once() { once = true; misses = 0; again(0); }
    /** Claude's own voice counts as music. The owner may talk over it. */
    void over(boolean on) { over = on; if (on) { if (!open) again(0); } else again(200); }
    void end() { always = once = false; close(); }

    private void again(long wait) { main.removeCallbacks(next); if (always || once) main.postDelayed(next, wait); }
    private boolean waits() {
        if (!able()) return true;
        if (!context.getSystemService(PowerManager.class).isInteractive() || context.getSystemService(KeyguardManager.class).isKeyguardLocked()) return true;
        // The recognizer would pause a video, and hear it. A tap on the dot still works.
        return !once && !over && context.getSystemService(AudioManager.class).isMusicActive();
    }
    private void listen() {
        if (open || !(always || once)) return;
        if (waits()) { again(1000); return; }
        if (recognizer == null) {
            recognizer = local && Build.VERSION.SDK_INT >= 31 ? SpeechRecognizer.createOnDeviceSpeechRecognizer(context) : SpeechRecognizer.createSpeechRecognizer(context);
            recognizer.setRecognitionListener(this);
        }
        open = true;
        began = SystemClock.elapsedRealtime();
        recognizer.startListening(intent());
        listener.changed();
    }
    private void close() {
        main.removeCallbacks(next);
        if (recognizer != null) { recognizer.destroy(); recognizer = null; }
        if (open) { open = false; listener.changed(); }
    }
    private static String words(Bundle results) {
        List<String> all = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return all == null || all.isEmpty() || all.get(0) == null ? "" : all.get(0).trim();
    }
    @Override public void onResults(Bundle results) {
        open = once = false; misses = 0;
        String words = words(results);
        listener.changed();
        if (!words.isEmpty()) listener.heard(words);
        again(150);
    }
    @Override public void onPartialResults(Bundle results) { String words = words(results); if (!words.isEmpty()) listener.partly(words); }
    @Override public void onError(int error) {
        boolean quiet = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
        boolean quick = SystemClock.elapsedRealtime() - began < 1500;
        close();
        if (local && (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) local = false;
        else if (quiet || ++misses >= 3) once = false;
        misses = quick ? misses : 0;
        listener.changed();
        again(quick ? Math.min(10_000, 500L << Math.min(misses, 5)) : 200);
    }
    @Override public void onReadyForSpeech(Bundle b) { }
    @Override public void onBeginningOfSpeech() { }
    @Override public void onRmsChanged(float v) { }
    @Override public void onBufferReceived(byte[] b) { }
    @Override public void onEndOfSpeech() { }
    @Override public void onEvent(int type, Bundle b) { }
}
