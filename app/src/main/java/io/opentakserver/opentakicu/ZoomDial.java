package io.opentakserver.opentakicu;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import java.util.Locale;

public final class ZoomDial extends View {
    interface Listener { void zoom(float ratio); }
    private Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp = getResources().getDisplayMetrics().density;
    private ZoomScale scale = new ZoomScale(1, 1);
    private float value = 1;
    private String label = "";
    private final boolean side;
    private boolean expanded;
    private final Runnable collapse = () -> resize(false);

    public ZoomDial(Context context, AttributeSet attrs) {
        super(context, attrs);
        side = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        setClickable(true);
        setFocusable(true);
    }

    void setListener(Listener listener) { this.listener = listener; }

    void range(float min, float max, float current) {
        removeCallbacks(slide);
        scale = new ZoomScale(min, max);
        setVisibility(scale.max > scale.min ? VISIBLE : GONE);
        setValue(current);
        resize(false);
    }

    private void resize(boolean open) {
        expanded = open;
        if (side) getLayoutParams().width = Math.round((open ? 164 : 84) * dp);
        else getLayoutParams().height = Math.round((open ? 148 : 48) * dp);
        requestLayout();
        invalidate();
    }

    private static String format(float ratio) {
        return String.format(Locale.US, "%.2f", ratio).replaceFirst("\\.?0+$", "") + "×";
    }

    void setValue(float ratio) {
        value = scale.clamp(ratio);
        label = format(value);
        setContentDescription(getContext().getString(R.string.zoom_ratio, label));
        invalidate();
    }

    @Override public boolean performClick() {
        super.performClick();
        resize(!expanded);
        if (expanded) postDelayed(collapse, 4000);
        return true;
    }

    private float radius() {
        return side ? Math.min(getHeight() * .48f, getWidth() - 5 * dp)
                    : Math.min(getWidth() * .47f, getHeight() - 4 * dp);
    }

    private float target;
    private final Runnable slide = new Runnable() {
        @Override public void run() {
            float gap = target - scale.fraction(value);
            boolean finish = Math.abs(gap) < .002f;
            setValue(scale.ratio(finish ? target : target - gap * .66f));
            if (listener != null) listener.zoom(value);
            if (!finish) postOnAnimation(this);
        }
    };

    private void drag(float x, float y) {
        float angle = side
                ? (float) Math.atan2(Math.max(0, getWidth() - x), y - getHeight() / 2f)
                : (float) Math.atan2(Math.max(0, getHeight() - y), getWidth() / 2f - x);
        target = angle / (float) Math.PI;
        removeCallbacks(slide);
        slide.run();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                boolean badge = side ? Math.abs(y - getHeight()/2f) <= 24 * dp && x >= getWidth() - 82 * dp
                        : Math.abs(x - getWidth()/2f) <= 44 * dp && y >= getHeight() - 48 * dp;
                double distance = side ? Math.hypot(getWidth() - x, y - getHeight()/2f)
                        : Math.hypot(x - getWidth()/2f, getHeight() - y);
                if (!badge && (!expanded || distance > radius() + 6*dp)) return false;
                removeCallbacks(collapse);
                if (expanded && !badge) {
                    setPressed(false);
                    drag(x, y);
                } else setPressed(true);
                break;
            case MotionEvent.ACTION_MOVE:
                if (expanded && !isPressed()) drag(x, y);
                break;
            case MotionEvent.ACTION_UP:
                if (isPressed()) performClick();
                else postDelayed(collapse, 3000);
                setPressed(false);
                break;
            case MotionEvent.ACTION_CANCEL:
                setPressed(false);
                resize(false);
                break;
        }
        return true;
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(collapse);
        removeCallbacks(slide);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        float cx = side ? getWidth() : getWidth()/2f;
        float cy = side ? getHeight()/2f : getHeight(), r = radius();
        float center = side ? cx - 42*dp : cx;
        float base = side ? cy : cy - 24*dp;
        if (expanded) {
            paint.setColor(0xed071426);
            c.drawCircle(cx, cy, r, paint);
            for (int i = 0; i <= 60; i++) {
                double a = Math.PI * i / 60;
                float dx = -(float) (side ? Math.sin(a) : Math.cos(a));
                float dy = (float) (side ? Math.cos(a) : -Math.sin(a));
                float inner = r - (i % 10 == 0 ? 17 : 10) * dp;
                paint.setColor(i % 10 == 0 ? 0xffd4af37 : 0xff8c9db4);
                paint.setStrokeWidth(dp);
                c.drawLine(cx + dx * inner, cy + dy * inner, cx + dx * (r - 4*dp), cy + dy * (r - 4*dp), paint);
            }
            paint.setColor(0xffd4af37);
            paint.setTextSize(12 * dp);
            int steps = side && r < 130*dp ? 1 : 4;
            for (int i = 0; i <= steps; i++) {
                float f = (float) i / steps;
                double a = Math.PI * f;
                float x = (float) Math.cos(a), y = (float) Math.sin(a);
                if (side) {
                    c.drawText(format(scale.ratio(f)), cx - Math.max(25*dp, y * (r - 32*dp)),
                            cy + x * (r - 27*dp) + 4*dp, paint);
                } else {
                    c.drawText(format(scale.ratio(f)), cx - x * (r - 41*dp),
                            cy - Math.max(10*dp, y * (r - 35*dp)), paint);
                }
            }
            double pointer = Math.PI * scale.fraction(value);
            float x = (float) Math.cos(pointer), y = (float) Math.sin(pointer);
            c.drawCircle(cx - (side ? y : x) * (r - 9*dp) - (side ? 5*dp : 0),
                    cy + (side ? x : -y) * (r - 9*dp) - (side ? 0 : 4*dp), 5*dp, paint);
        }
        paint.setColor(0xff071426);
        c.drawRoundRect(center - 38*dp, base - 19*dp, center + 38*dp, base + 19*dp, 20*dp, 20*dp, paint);
        paint.setColor(0xffd4af37);
        paint.setTextSize(17 * dp);
        c.drawText(label, center, base + 6*dp, paint);
    }
}
