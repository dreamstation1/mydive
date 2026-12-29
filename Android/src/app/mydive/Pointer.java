package app.mydive;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;

/** Claude's own orange arrow. Touches go through it. Main thread only. */
final class Pointer extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final float unit = getResources().getDisplayMetrics().density;
    private float x = -1, y;
    private long tapped = -1000;
    private ValueAnimator motion;

    Pointer(Context context) {
        super(context);
        fill.setColor(0xFFF26B21);
        edge.setColor(0xFFFFFFFF); edge.setStyle(Paint.Style.STROKE); edge.setStrokeWidth(2 * unit); edge.setStrokeJoin(Paint.Join.ROUND);
        float[][] points = {{0, 0}, {0, 20}, {5.2f, 15.6f}, {8.6f, 23}, {12.2f, 21.4f}, {8.9f, 14.2f}, {15.5f, 13.6f}};
        for (int i = 0; i < points.length; i++) if (i == 0) arrow.moveTo(0, 0); else arrow.lineTo(points[i][0] * unit * 1.15f, points[i][1] * unit * 1.15f);
        arrow.close();
        setVisibility(GONE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }
    static WindowManager.LayoutParams place() {
        WindowManager.LayoutParams place = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        place.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        place.setFitInsetsTypes(0);
        return place;
    }
    void glide(float toX, float toY, long time) {
        if (x < 0) { x = getResources().getDisplayMetrics().widthPixels / 2f; y = getResources().getDisplayMetrics().heightPixels / 2f; }
        setVisibility(VISIBLE);
        if (motion != null) motion.cancel();
        float fromX = x, fromY = y;
        motion = ValueAnimator.ofFloat(0, 1).setDuration(time);
        motion.setInterpolator(new DecelerateInterpolator());
        motion.addUpdateListener(a -> { float t = (float) a.getAnimatedValue(); x = fromX + (toX - fromX) * t; y = fromY + (toY - fromY) * t; invalidate(); });
        motion.start();
    }
    void tap() { tapped = SystemClock.uptimeMillis(); invalidate(); }
    void rest() { setVisibility(GONE); }

    @Override protected void onDraw(Canvas canvas) {
        int[] at = new int[2];
        getLocationOnScreen(at);
        canvas.translate(x - at[0], y - at[1]);
        float age = (SystemClock.uptimeMillis() - tapped) / 260f;
        if (age < 1) {
            edge.setAlpha((int) (255 * (1 - age))); fill.setAlpha((int) (110 * (1 - age)));
            canvas.drawCircle(0, 0, unit * (8 + 20 * age), fill);
            canvas.drawCircle(0, 0, unit * (8 + 20 * age), edge);
            edge.setAlpha(255); fill.setAlpha(255);
            invalidate();
        }
        canvas.drawPath(arrow, edge);
        canvas.drawPath(arrow, fill);
    }
}
