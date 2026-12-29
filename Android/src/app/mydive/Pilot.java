package app.mydive;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Base64;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.json.JSONException;
import org.json.JSONObject;

/** Sees the screen, touches it, and holds one job at a time. */
public final class Pilot extends AccessibilityService implements Brain.Hands, Ears.Listener, Bar.Owner {
    /** Set while the owner has My Dive switched on in the accessibility settings. */
    static volatile Pilot now;
    private static final int LONG = 1456;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> past = new ArrayDeque<>();
    private final Runnable colour = () -> { if (this.bar != null) this.bar.color(); };
    private Keep keep;
    private Bar bar;
    private Pointer pointer;
    private Ears ears;
    private TextToSpeech voice;
    private boolean canSpeak;
    /** What is being read out, and until when the microphone may still give it back. */
    private String spoken = "", doing = "";
    private long spokenUntil;
    private Brain brain;
    private volatile Brain running;
    private volatile long changed, shot, touched;
    private volatile int width = 1, height = 1;
    private volatile float scale = 1;

    // The service

    @Override protected void onServiceConnected() {
        keep = new Keep(this);
        if (Build.VERSION.SDK_INT >= 33) {
            AccessibilityServiceInfo info = getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR;
            setServiceInfo(info);
        }
        pointer = new Pointer(this);
        getSystemService(WindowManager.class).addView(pointer, Pointer.place());
        ears = new Ears(this, this);
        bar = new Bar(this, keep, this);
        voice = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS || voice == null) return;
            canSpeak = voice.setLanguage(Locale.KOREAN) >= TextToSpeech.LANG_AVAILABLE;
            voice.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { main.post(Pilot.this::silent); }
                @Override public void onError(String id) { main.post(Pilot.this::silent); }
                @Override public void onStop(String id, boolean cut) { main.post(Pilot.this::silent); }
            });
        });
        now = this;
        refresh();
    }
    /** After the owner changed a setting. */
    void refresh() {
        boolean on = keep.always() && keep.hasKey() && ears.allowed();
        if (on) Mic.on(this); else Mic.off(this);
        ears.always(on);
        bar.color();
        bar.again();
    }
    @Override public boolean onUnbind(Intent intent) {
        now = null;
        if (brain != null) brain.cancel();
        if (ears != null) ears.end();
        if (voice != null) { voice.shutdown(); voice = null; }
        if (bar != null) { bar.gone(); getSystemService(WindowManager.class).removeView(pointer); bar = null; }
        Mic.off(this);
        return false;
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!getPackageName().contentEquals(event.getPackageName() == null ? "" : event.getPackageName())) changed = SystemClock.uptimeMillis();
    }
    @Override public void onInterrupt() { }

    // The owner. All of this is on the main thread.

    @Override public boolean listening() { return ears != null && ears.open; }
    @Override public void changed() {
        main.removeCallbacks(colour);
        main.postDelayed(colour, listening() ? 0 : 600);  // short gaps between sentences don't show
    }
    @Override public void settings() { startActivity(new Intent(this, Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
    @Override public void listen() {
        if (!ears.allowed()) { settings(); return; }
        if (!ears.able()) { bar.tell("이 기기엔 말을 알아듣는 기능이 없어. 글로 적어 줘.", false); return; }
        hushVoice();
        ears.once();
    }
    private void silent() { spokenUntil = SystemClock.uptimeMillis() + 2500; ears.over(false); }
    private void hushVoice() { if (voice != null && voice.isSpeaking()) { voice.stop(); silent(); } }
    /** Without Claude's own voice, if it was speaking. */
    private String owners(String words) { return SystemClock.uptimeMillis() < spokenUntil ? Talk.without(words, spoken) : words; }
    @Override public void partly(String heard) {
        String words = owners(heard);
        if (words.isEmpty()) return;
        // Whoever talks over Claude gets silence at once.
        if (voice != null && voice.isSpeaking()) hushVoice();
        if (brain == null && !keep.clean()) bar.tell(words, false);
        else if (brain != null && Talk.stop(words)) stop();
    }
    @Override public void heard(String all) {
        String words = owners(all);
        if (words.isEmpty()) return;
        if (brain != null) {
            // A video or someone else in the room shouldn't break off a job.
            if (Talk.stop(words)) stop();
            else if (Talk.breaksIn(words)) asked(words);
            return;
        }
        if (Talk.stop(words)) { hushVoice(); bar.idle(); return; }
        asked(words);
    }
    @Override public void stop() {
        if (brain != null) { brain.cancel(); brain = null; }
        hushVoice();
        pointer.rest();
        bar.asked();
        bar.tell("멈췄어.", false);
    }
    @Override public void asked(String words) {
        String key = keep.key();
        if (key.isEmpty()) { settings(); return; }
        if (keep.spent() >= keep.cap()) { bar.asked(); bar.tell("이번 달에 정한 " + keep.cap() + "달러를 다 썼어. 앱 설정에서 늘릴 수 있어.", false); return; }
        Brain before = brain;
        if (before != null) { before.cancel(); remember(doing, "(They broke in before this was finished.)"); }
        doing = words;
        hushVoice();
        bar.asked();
        bar.tell("하는 중… " + words, true);
        Brain job = brain = new Brain(key, keep.model(), this);
        String recap = String.join("\n", past);
        new Thread(() -> work(job, before, words, recap), "job").start();
    }
    private void remember(String words, String reply) { past.add("Owner: " + words + "\nYou: " + reply); while (past.size() > 5) past.remove(); }
    private void work(Brain job, Brain before, String words, String recap) {
        String reply;
        try {
            synchronized (this) {  // one job touches the screen at a time
                if (job.stopped()) return;
                running = job;
                Thread.sleep(120);  // our own keyboard goes away
                reply = job.run(words, recap);
            }
        } catch (Trouble e) { reply = e.getMessage(); }
        catch (InterruptedException | JSONException | RuntimeException e) { reply = "앱에서 문제가 생겼어: " + e; }
        String last = reply;
        main.post(() -> {
            if (brain != job || bar == null) return;
            brain = null;
            pointer.rest();
            bar.asked();
            if (last == null) { bar.idle(); return; }
            if (last.contains(Brain.NOT_ME)) { bar.idle(); return; }
            remember(words, last);
            boolean aloud = keep.aloud() && canSpeak;
            if (aloud) {
                spoken = last;
                spokenUntil = Long.MAX_VALUE;
                ears.over(true);
                aloud = voice.speak(last, TextToSpeech.QUEUE_FLUSH, new Bundle(), "reply") == TextToSpeech.SUCCESS;
                if (!aloud) silent();
            }
            if (aloud && keep.clean()) bar.idle(); else bar.tell(last, false);
        });
    }

    // Claude's eyes and hands. All of this is on the job's thread.

    @Override public void say(String words) { show(words); }
    private void show(String words) { Brain job = running; main.post(() -> { if (bar != null && brain == job) bar.tell(words, true); }); }
    @Override public void spent(double dollars) { keep.spend(dollars); }
    @Override public String size() { return Math.round(width * scale) + " by " + Math.round(height * scale); }

    private void rest(long time) throws InterruptedException, Trouble {
        for (long end = SystemClock.uptimeMillis() + time, left; (left = end - SystemClock.uptimeMillis()) > 0;) {
            if (running.stopped()) throw new Trouble("Stopped.");
            Thread.sleep(Math.min(left, 40));
        }
    }
    private <T> T await(CompletableFuture<T> answer, long limit) throws InterruptedException {
        try { return answer.get(limit, TimeUnit.MILLISECONDS); } catch (ExecutionException | TimeoutException e) { return null; }
    }

    @Override public String look() throws InterruptedException {
        // Until nothing has changed for a moment. A video never stops, so not for long.
        long start = SystemClock.uptimeMillis();
        while (!running.stopped() && SystemClock.uptimeMillis() - start < 1500
            && (SystemClock.uptimeMillis() - start < 250 || SystemClock.uptimeMillis() - changed < 220)) Thread.sleep(30);
        for (int attempt = 0; attempt < 4 && !running.stopped(); attempt++) {
            Thread.sleep(Math.max(0, shot + 350 - SystemClock.uptimeMillis()));  // Android allows three a second
            shot = SystemClock.uptimeMillis();
            CompletableFuture<Bitmap> answer = new CompletableFuture<>();
            takeScreenshot(Display.DEFAULT_DISPLAY, Runnable::run, new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult result) {
                    try (var buffer = result.getHardwareBuffer()) {
                        Bitmap hard = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                        answer.complete(hard == null ? null : hard.copy(Bitmap.Config.ARGB_8888, false));
                    } catch (RuntimeException e) { answer.complete(null); }
                }
                @Override public void onFailure(int error) { answer.complete(null); }
            });
            Bitmap whole = await(answer, 4000);
            if (whole == null) continue;
            width = whole.getWidth(); height = whole.getHeight();
            scale = Math.min(1, LONG / (float) Math.max(width, height));
            Bitmap small = scale < 1 ? Bitmap.createScaledBitmap(whole, Math.round(width * scale), Math.round(height * scale), true) : whole;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 78, out);
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        }
        return null;
    }

    private float[] point(JSONObject input, String x, String y) throws JSONException, Trouble {
        double px = input.getDouble(x) / scale, py = input.getDouble(y) / scale;
        if (!(px >= 0 && py >= 0 && px < width && py < height)) throw new Trouble("That point is outside the picture, which is " + size() + ".");
        return new float[]{(float) px, (float) py};
    }
    /** Brings the arrow there, and keeps our own things out of reach. */
    private void reach(float[] at) throws Trouble, InterruptedException {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && getPackageName().contentEquals(root.getPackageName() == null ? "" : root.getPackageName()))
            throw new Trouble("This is My Dive's own window. It is only for the owner. Press home or open another app.");
        CompletableFuture<Boolean> moved = new CompletableFuture<>();
        main.post(() -> { pointer.glide(at[0], at[1], 170); moved.complete(bar != null && bar.aside((int) at[0], (int) at[1])); });
        rest(Boolean.TRUE.equals(await(moved, 1000)) ? 260 : 180);
    }
    private void touch(GestureDescription.Builder gesture) throws Trouble, InterruptedException {
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        boolean taken = dispatchGesture(gesture.build(), new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) { done.complete(true); }
            @Override public void onCancelled(GestureDescription g) { done.complete(false); }
        }, main);
        boolean whole = taken && Boolean.TRUE.equals(await(done, 8000));
        touched = SystemClock.uptimeMillis();
        if (!whole) throw new Trouble("The touch was interrupted, maybe by the owner's own finger. Look again.");
    }
    private void tap(float[] at, long time, int times) throws Trouble, InterruptedException {
        reach(at);
        main.post(pointer::tap);
        Path spot = new Path();
        spot.moveTo(at[0], at[1]);
        GestureDescription.Builder gesture = new GestureDescription.Builder();
        for (int i = 0; i < times; i++) gesture.addStroke(new GestureDescription.StrokeDescription(spot, i * (time + 90), time));
        touch(gesture);
    }

    @Override public String run(String name, JSONObject input) throws Trouble, JSONException, InterruptedException {
        switch (name) {
            case "tap" -> tap(point(input, "x", "y"), 50, Math.max(1, Math.min(3, input.optInt("times", 1))));
            case "long_press" -> tap(point(input, "x", "y"), 750, 1);
            case "swipe" -> {
                float[] from = point(input, "from_x", "from_y"), to = point(input, "to_x", "to_y");
                boolean hold = input.optBoolean("hold");
                reach(from);
                main.post(() -> { pointer.tap(); pointer.glide(to[0], to[1], hold ? 1200 : 320); });
                Path way = new Path(), still = new Path();
                way.moveTo(from[0], from[1]); way.lineTo(to[0], to[1]);
                still.moveTo(from[0], from[1]);
                if (hold) {
                    var press = new GestureDescription.StrokeDescription(still, 0, 650, true);
                    touch(new GestureDescription.Builder().addStroke(press));
                    touch(new GestureDescription.Builder().addStroke(press.continueStroke(way, 0, 600, false)));
                } else touch(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(way, 0, 320)));
            }
            case "type" -> type(input.getString("text"), input.optBoolean("replace"), input.optBoolean("enter"));
            case "press" -> press(input.getString("button"));
            case "open_app" -> { String opened = Apps.open(this, input.getString("name")); changed = SystemClock.uptimeMillis(); rest(500); return opened; }
            case "open_url" -> {
                Uri url = Uri.parse(input.getString("url").trim());
                String kind = url.getScheme() == null ? "" : url.getScheme().toLowerCase(Locale.ROOT);
                if (!kind.equals("https") && !kind.equals("http")) throw new Trouble("Only http and https addresses can be opened.");
                try { startActivity(new Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (android.content.ActivityNotFoundException e) { throw new Trouble("There is no browser on this device."); }
                changed = SystemClock.uptimeMillis();
                rest(900);
                return "Opened. It may still be loading.";
            }
            case "wait" -> rest((long) (1000 * Math.max(0, Math.min(30, input.getDouble("seconds")))));
            case "ask_owner" -> { return ask(input.getString("question")); }
            default -> throw new Trouble("There is no tool called " + name + ".");
        }
        return "OK";
    }

    private void type(String text, boolean replace, boolean enter) throws Trouble, InterruptedException {
        AccessibilityNodeInfo field = null;
        // The cursor takes a moment to move after a tap. Until then Android names the field it was in before.
        rest(Math.max(0, touched + 450 - SystemClock.uptimeMillis()));
        for (int i = 0; i < 25 && field == null; i++) {
            if (Build.VERSION.SDK_INT >= 33) clearCache();
            field = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (field != null && !(field.refresh() && field.isFocused())) field = null;
            if (field == null) rest(100);
        }
        if (field != null && getPackageName().contentEquals(field.getPackageName() == null ? "" : field.getPackageName())) throw new Trouble("That field is My Dive's own.");
        if (field != null && field.isPassword()) throw new Trouble("This is a password field. The owner has to type it.");
        boolean done = false;
        if (field != null && field.isEditable()) {
            String had = replace || field.isShowingHintText() || field.getText() == null ? "" : field.getText().toString();
            int from = field.getTextSelectionStart(), to = field.getTextSelectionEnd();
            if (from < 0 || to < from || to > had.length()) from = to = had.length();
            Bundle all = new Bundle();
            all.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, had.substring(0, from) + text + had.substring(to));
            done = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, all);
            if (done) {
                Bundle end = new Bundle();
                end.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, from + text.length());
                end.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, from + text.length());
                field.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, end);
            }
        }
        if (!done && Build.VERSION.SDK_INT >= 33 && getInputMethod() != null && getInputMethod().getCurrentInputConnection() != null) {
            var line = getInputMethod().getCurrentInputConnection();
            var about = getInputMethod().getCurrentInputEditorInfo();
            int secret = about == null ? 0 : about.inputType & (android.text.InputType.TYPE_MASK_CLASS | android.text.InputType.TYPE_MASK_VARIATION);
            if (secret == 0x81 || secret == 0x91 || secret == 0xE1 || secret == 0x12) throw new Trouble("This is a password field. The owner has to type it.");
            if (replace) line.performContextMenuAction(android.R.id.selectAll);
            line.commitText(text, 1, null);
            done = true;
        }
        if (!done) throw new Trouble("No text field has the cursor. Tap the field first.");
        rest(80);
        if (!enter) return;
        if (field != null) { field.refresh(); if (field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId())) return; }
        if (Build.VERSION.SDK_INT >= 33 && getInputMethod() != null && getInputMethod().getCurrentInputConnection() != null && getInputMethod().getCurrentInputEditorInfo() != null) {
            int action = getInputMethod().getCurrentInputEditorInfo().imeOptions & android.view.inputmethod.EditorInfo.IME_MASK_ACTION;
            getInputMethod().getCurrentInputConnection().performEditorAction(action);
            return;
        }
        throw new Trouble("The text is in, but enter didn't work here. Tap the search or send button.");
    }
    private void press(String button) throws Trouble, InterruptedException {
        if (button.startsWith("volume")) {
            ((AudioManager) getSystemService(Context.AUDIO_SERVICE)).adjustStreamVolume(AudioManager.STREAM_MUSIC,
                button.equals("volume_up") ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
            return;
        }
        int action = switch (button) {
            case "back" -> GLOBAL_ACTION_BACK;
            case "home" -> GLOBAL_ACTION_HOME;
            case "recents" -> GLOBAL_ACTION_RECENTS;
            case "notifications" -> GLOBAL_ACTION_NOTIFICATIONS;
            case "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS;
            default -> throw new Trouble("There is no button called " + button + ".");
        };
        if (!performGlobalAction(action)) throw new Trouble("The button didn't work.");
        changed = SystemClock.uptimeMillis();
        rest(250);
        // A keyboard on its way down still catches the next touch.
        if (!button.equals("back")) return;
        for (int i = 0; i < 10 && keyboard(); i++) rest(80);
        rest(120);
    }
    private boolean keyboard() {
        for (var window : getWindows()) if (window.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) return true;
        return false;
    }
    private String ask(String question) throws Trouble, InterruptedException {
        CompletableFuture<Boolean> answer = new CompletableFuture<>();
        Brain job = running;
        main.post(() -> {
            if (brain != job || bar == null) { answer.complete(false); return; }
            pointer.rest();
            bar.ask(question.length() > 400 ? question.substring(0, 400) : question, answer::complete);
        });
        while (!answer.isDone()) { if (job.stopped()) throw new Trouble("Stopped."); Thread.sleep(60); }
        boolean yes = Boolean.TRUE.equals(await(answer, 100));
        main.post(() -> { if (brain == job && bar != null) { bar.asked(); bar.tell(yes ? "계속할게…" : "안 할게.", true); } });
        rest(200);
        return yes ? "The owner said yes, to this step only." : "The owner did not agree. Don't do it, and don't look for another way.";
    }
}
