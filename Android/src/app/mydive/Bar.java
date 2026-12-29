package app.mydive;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

/** The small orange dot at the edge, and the dark bar it opens into. Main thread only. */
final class Bar {
    interface Owner { void asked(String words); void stop(); void listen(); void settings(); boolean listening(); }
    private static final int ORANGE = 0xFFF26B21, GRAY = 0xFF8A8A8E, DARK = 0xF21C1C1E;
    private final Context context;
    private final Owner owner;
    private final Keep keep;
    private final WindowManager windows;
    private final LinearLayout box;
    private final WindowManager.LayoutParams place;
    private final float unit;
    private final Runnable fold = this::dot;
    private TextView dot, line, ear;
    private boolean busy, open, asking;
    /** Where the owner put it. */
    private int home;

    Bar(Context context, Keep keep, Owner owner) {
        this.context = context; this.keep = keep; this.owner = owner;
        windows = context.getSystemService(WindowManager.class);
        unit = context.getResources().getDisplayMetrics().density;
        box = new LinearLayout(context) {
            @Override public boolean dispatchTouchEvent(MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_OUTSIDE && open && !asking) { dot(); return true; }
                return super.dispatchTouchEvent(e);
            }
        };
        place = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags(false), PixelFormat.TRANSLUCENT);
        place.gravity = Gravity.TOP | Gravity.END;
        place.x = px(6);
        home = keep.barY() >= 0 ? keep.barY() : (int) (tall() * 0.32f);
        place.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN;
        windows.addView(box, place);
        dot();
    }
    void gone() { box.removeCallbacks(fold); windows.removeView(box); }
    private static int flags(boolean typing) {
        return typing ? WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
            : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
    }
    private int px(float dp) { return Math.round(dp * unit); }
    private int tall() { return windows.getCurrentWindowMetrics().getBounds().height(); }
    private int wide() { return Math.min(windows.getCurrentWindowMetrics().getBounds().width() - px(24), px(420)); }
    private static GradientDrawable round(int color, float radius) { GradientDrawable shape = new GradientDrawable(); shape.setColor(color); shape.setCornerRadius(radius); return shape; }

    private TextView label(String words, float size) {
        TextView view = new TextView(context);
        view.setText(words); view.setTextSize(size); view.setTextColor(Color.WHITE); view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }
    private TextView button(String words, int color, Runnable action) {
        TextView view = label(words, 15);
        view.setGravity(Gravity.CENTER); view.setBackground(round(color, px(14))); view.setPadding(px(14), 0, px(14), 0);
        view.setMinHeight(px(44)); view.setMinWidth(px(48));
        view.setOnClickListener(v -> action.run());
        return view;
    }
    private void fresh(boolean typing, int width) {
        box.removeCallbacks(fold);
        box.removeAllViews();
        dot = line = ear = null;
        open = typing; asking = false;
        box.setOrientation(LinearLayout.VERTICAL);
        box.setVisibility(View.VISIBLE);
        place.flags = flags(typing);
        place.width = width;
    }
    private void show() {
        place.y = Math.max(px(28), Math.min(place.y, tall() - px(110)));
        windows.updateViewLayout(box, place);
    }

    /** Folded: only the dot. It can be dragged up and down. */
    void dot() {
        if (busy) return;
        fresh(false, -2);
        place.y = home;
        box.setBackground(null); box.setPadding(0, 0, 0, 0);
        dot = label("D", 17);
        dot.setGravity(Gravity.CENTER);
        dot.setContentDescription("My Dive 열기");
        box.addView(dot, new LinearLayout.LayoutParams(px(44), px(44)));
        slide(dot, this::open);
        color();
        show();
        if (keep.clean()) box.setVisibility(View.GONE);
    }
    void color() { if (dot != null) dot.setBackground(round(owner.listening() ? ORANGE : GRAY, px(22))); if (ear != null) { ear.setText(owner.listening() ? "듣는 중" : "말하기"); ear.setBackground(round(owner.listening() ? ORANGE : 0xFF48484A, px(14))); } }

    private void slide(View view, Runnable tap) {
        int slop = ViewConfiguration.get(context).getScaledTouchSlop();
        view.setOnClickListener(v -> tap.run());
        view.setOnTouchListener(new View.OnTouchListener() {
            float from; int start; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN -> { from = e.getRawY(); start = place.y; moved = false; }
                    case MotionEvent.ACTION_MOVE -> {
                        if (Math.abs(e.getRawY() - from) > slop) moved = true;
                        if (moved) { place.y = start + (int) (e.getRawY() - from); show(); }
                    }
                    case MotionEvent.ACTION_UP -> { if (moved) { home = place.y; keep.barY(home); } else v.performClick(); }
                    default -> { }
                }
                return true;
            }
        });
    }
    private void dark() { box.setBackground(round(DARK, px(20))); box.setPadding(px(12), px(10), px(12), px(10)); }

    /** Open: a field to type in, and the switches. */
    void open() {
        fresh(true, wide());
        place.y = Math.min(home, (int) (tall() * 0.1f));  // above any keyboard
        dark();
        LinearLayout row = new LinearLayout(context);
        EditText field = new EditText(context);
        field.setTag("field");
        field.setHint("뭐 해 줄까?"); field.setHintTextColor(0xFF9A9A9E); field.setTextColor(Color.WHITE); field.setTextSize(16);
        field.setBackground(round(0xFF3A3A3C, px(14))); field.setPadding(px(12), px(8), px(12), px(8));
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE); field.setMaxLines(4);
        field.setImeOptions(EditorInfo.IME_ACTION_SEND);
        Runnable send = () -> {
            String words = field.getText().toString().trim();
            if (words.isEmpty()) return;
            context.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
            owner.asked(words);
        };
        LinearLayout.LayoutParams grow = new LinearLayout.LayoutParams(0, -2, 1); grow.setMarginEnd(px(8));
        row.addView(field, grow);
        row.addView(button("보내기", ORANGE, send));
        box.addView(row);
        LinearLayout under = new LinearLayout(context);
        under.setPadding(0, px(8), 0, 0);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2); gap.setMarginEnd(px(8));
        ear = button("", 0xFF48484A, owner::listen);
        under.addView(ear, gap);
        color();
        under.addView(button("설정", 0xFF48484A, () -> { dot(); owner.settings(); }), new LinearLayout.LayoutParams(gap));
        under.addView(button("접기", 0xFF48484A, this::dot));
        box.addView(under);
        show();
        field.requestFocus();
    }

    /** One line of what is going on. While busy it has a stop button. */
    void tell(String words, boolean working) {
        if (asking) return;
        busy = working;
        if (line == null || working != (box.findViewWithTag("stop") != null)) {
            fresh(false, wide());
            dark();
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            line = label(words, 15);
            line.setMaxLines(working ? 3 : 12);
            LinearLayout.LayoutParams grow = new LinearLayout.LayoutParams(0, -2, 1); grow.setMarginEnd(px(8));
            row.addView(line, grow);
            TextView end = button(working ? "멈춰" : "닫기", working ? ORANGE : 0xFF48484A, () -> { if (busy) owner.stop(); else dot(); });
            if (working) end.setTag("stop");
            row.addView(end);
            box.addView(row);
            slide(line, () -> { if (!busy) open(); });
        }
        line.setText(words);
        if (working && keep.clean()) box.setVisibility(View.GONE);
        show();
        box.removeCallbacks(fold);
        if (!working) box.postDelayed(fold, 6000 + words.length() * 90L);
    }
    /** After the owner changed whether the dot may be seen. */
    void again() { if (!open && !asking && line == null) dot(); }
    void idle() { busy = false; asking = false; dot(); }

    void ask(String question, Consumer<Boolean> answer) {
        fresh(false, wide());
        asking = true;
        dark();
        box.addView(label(question, 17));
        LinearLayout row = new LinearLayout(context);
        row.setPadding(0, px(12), 0, 0);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -2, 1); half.setMarginEnd(px(8));
        row.addView(button("아니", 0xFF48484A, () -> answer.accept(false)), half);
        row.addView(button("응, 해", ORANGE, () -> answer.accept(true)), new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(row);
        show();
    }
    void asked() { asking = false; line = null; place.y = home; }

    /** Gets out of the way of a finger. True if it had to move. */
    boolean aside(int x, int y) {
        if (box.getVisibility() != View.VISIBLE) return false;
        int[] at = new int[2];
        box.getLocationOnScreen(at);
        Rect mine = new Rect(at[0] - px(6), at[1] - px(6), at[0] + box.getWidth() + px(6), at[1] + box.getHeight() + px(6));
        if (!mine.contains(x, y)) return false;
        int far = box.getHeight() + px(60);
        place.y += y > tall() / 2 ? -far : far;
        show();
        return true;
    }
}
