package app.mydive;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;

/** Setting up, and the settings. */
public final class Main extends Activity {
    private static final String[][] MODELS = {{"claude-sonnet-5-6", "Sonnet · 추천"}, {"claude-opus-5-6", "Opus · 제일 꼼꼼함"}, {"claude-haiku-5-5", "Haiku · 제일 쌈"}};
    private Keep keep;
    private LinearLayout page;

    @Override protected void onCreate(Bundle saved) { super.onCreate(saved); keep = new Keep(this); }
    @Override protected void onResume() {
        super.onResume();
        draw();
        if (Pilot.now != null) Pilot.now.refresh();
    }
    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) { super.onRequestPermissionsResult(code, names, results); draw(); if (Pilot.now != null) Pilot.now.refresh(); }

    private int px(float dp) { return Math.round(dp * getResources().getDisplayMetrics().density); }
    private TextView text(String words, float size, boolean strong) {
        TextView view = new TextView(this);
        view.setText(words); view.setTextSize(size); view.setPadding(0, px(strong ? 22 : 4), 0, px(4));
        if (strong) view.setTypeface(null, android.graphics.Typeface.BOLD);
        page.addView(view);
        return view;
    }
    private void button(String words, Runnable action) {
        Button view = new Button(this);
        view.setText(words); view.setAllCaps(false); view.setOnClickListener(v -> action.run());
        page.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }
    private void toggle(String words, boolean on, java.util.function.Consumer<Boolean> change) {
        Switch view = new Switch(this);
        view.setText(words); view.setTextSize(16); view.setChecked(on); view.setMinHeight(px(52));
        view.setOnCheckedChangeListener((v, now) -> { change.accept(now); if (Pilot.now != null) Pilot.now.refresh(); });
        page.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private void draw() {
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(px(20), px(16), px(20), px(40));
        boolean key = keep.hasKey(), mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED, on = Pilot.now != null;
        text("My Dive", 28, true);
        text(key && on ? "준비 끝! 화면 옆의 동그란 D를 누르거나 그냥 말하면 돼." : "아래 순서대로 한 번만 하면 돼.", 16, false);

        if (key && on) {
            EditText wish = new EditText(this);
            wish.setHint("뭐 해 줄까?");
            page.addView(wish, new LinearLayout.LayoutParams(-1, -2));
            button("시키기", () -> {
                String words = wish.getText().toString().trim();
                if (words.isEmpty() || Pilot.now == null) return;
                moveTaskToBack(true);
                Pilot.now.asked(words);
            });
            button("하던 일 멈추기", () -> { if (Pilot.now != null) Pilot.now.stop(); });
        }
        text((key ? "✓ " : "1. ") + "클로드 API 키", 18, true);
        if (key) text("들어 있어. 이 기기 안에만 잠가서 저장돼.", 15, false);
        EditText field = new EditText(this);
        field.setHint(key ? "다른 키로 바꾸려면 붙여넣기" : "여기에 키를 붙여넣기 (한 번만)");
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        page.addView(field, new LinearLayout.LayoutParams(-1, -2));
        button("키 저장", () -> { save(field.getText().toString().trim()); field.setText(""); });

        text((on ? "✓ " : "2. ") + "화면을 보고 누르는 권한", 18, true);
        if (!on) {
            text("열리는 화면에서 '설치된 앱' → My Dive → 켜기. '제한된 설정'이라고 막히면 아래 둘째 버튼 → 오른쪽 위 점 세 개 → '제한된 설정 허용'을 누르고 다시 켜 줘.", 15, false);
            button("접근성 설정 열기", () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            button("앱 정보 열기 (막혔을 때)", () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        } else text("켜져 있어. 은행 앱이 싫어하면 접근성 설정에서 잠깐 꺼 줘.", 15, false);

        text((mic ? "✓ " : "3. ") + "마이크", 18, true);
        if (!mic) button("마이크 허용", () -> requestPermissions(Build.VERSION.SDK_INT >= 33
            ? new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS} : new String[]{Manifest.permission.RECORD_AUDIO}, 1));
        toggle("항상 듣기 (안 누르고 말하기)", keep.always(), keep::always);
        toggle("소리 내서 대답하기", keep.aloud(), keep::aloud);
        toggle("화면 비우기 (D와 막대 숨기기)", keep.clean(), keep::clean);

        text("클로드", 18, true);
        RadioGroup group = new RadioGroup(this);
        for (String[] model : MODELS) {
            RadioButton choice = new RadioButton(this);
            choice.setId(android.view.View.generateViewId());
            choice.setText(model[1]); choice.setTextSize(16);
            group.addView(choice);
            choice.setChecked(model[0].equals(keep.model()));
            choice.setOnClickListener(v -> keep.model(model[0]));
        }
        page.addView(group);
        text(String.format(Locale.US, "이번 달 이 기기에서 쓴 돈: $%.2f / $%d", keep.spent(), keep.cap()), 16, false);
        button("한도 5달러 늘리기", () -> { keep.cap(keep.cap() + 5); draw(); });
        if (keep.cap() > 5) button("한도 5달러 줄이기", () -> { keep.cap(keep.cap() - 5); draw(); });
        text("시킨 일을 하는 동안에만 화면 사진이 Anthropic으로 가. 비밀번호 칸에는 쓰지 않아.", 14, false);

        FrameLayout middle = new FrameLayout(this);
        int wide = Math.min(getWindowManager().getCurrentWindowMetrics().getBounds().width(), px(600));
        middle.addView(page, new FrameLayout.LayoutParams(wide, -2, Gravity.CENTER_HORIZONTAL));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(middle);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            var edges = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(edges.left, edges.top, edges.right, edges.bottom);
            return WindowInsets.CONSUMED;
        });
        getWindow().setDecorFitsSystemWindows(false);
        setContentView(scroll);
        boolean night = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(night ? 0 : light, light);
    }
    private void save(String key) {
        if (!key.matches("[\\x21-\\x7E]{8,400}")) { say("키를 다시 복사해서 붙여넣어 줘."); return; }
        say("확인하는 중…");
        new Thread(() -> {
            String wrong = Brain.check(key);
            if (wrong == null) try { keep.key(key); } catch (Exception e) { wrong = "키를 저장하지 못했어: " + e; }
            String result = wrong;
            runOnUiThread(() -> {
                say(result == null ? "됐어! 키가 맞아." : result);
                if (result == null && !isDestroyed()) { draw(); if (Pilot.now != null) Pilot.now.refresh(); }
            });
        }).start();
    }
    private void say(String words) { Toast.makeText(this, words, Toast.LENGTH_LONG).show(); }
}
