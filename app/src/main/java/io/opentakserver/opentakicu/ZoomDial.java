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
    private boolean expanded;
    private final Runnable collapse = () -> resize(false);

    public ZoomDial(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        setClickable(true);
        setFocusable(true);
    }

    void setListener(Listener listener) { this.listener = listener; }

    void range(float min, float max, float current) {
        scale = new ZoomScale(min, max);
        setVisibility(scale.max > scale.min ? VISIBLE : GONE);
        setValue(current);
        resize(false);
    }

    private void resize(boolean open) {
        expanded = open;
        getLayoutParams().height = Math.round((open ? 148 : 48) * dp);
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

    private float radius() { return Math.min(getWidth() * .47f, getHeight() - 4 * dp); }

    private void drag(float x, float y) {
        float angle = (float) Math.atan2(Math.max(0, getHeight() - y), getWidth() / 2f - x);
        setValue(scale.ratio(angle / (float) Math.PI));
        if (listener != null) listener.zoom(value);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (Math.abs(x - getWidth() / 2f) > (expanded ? radius() : 44 * dp)) return false;
                removeCallbacks(collapse);
                if (expanded && (y < getHeight() - 40 * dp || Math.abs(x - getWidth()/2f) > 44 * dp)) {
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
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth()/2f, cy = getHeight(), r = radius();
        if (expanded) {
            paint.setColor(0xed071426);
            c.drawCircle(cx, cy, r, paint);
            for (int i = 0; i <= 60; i++) {
                double a = Math.PI * i / 60;
                float dx = -(float) Math.cos(a), dy = -(float) Math.sin(a);
                float inner = r - (i % 10 == 0 ? 17 : 10) * dp;
                paint.setColor(i % 10 == 0 ? 0xffd4af37 : 0xff8c9db4);
                paint.setStrokeWidth(dp);
                c.drawLine(cx + dx * inner, cy + dy * inner, cx + dx * (r - 4*dp), cy + dy * (r - 4*dp), paint);
            }
            paint.setColor(0xffd4af37);
            paint.setTextSize(12 * dp);
            for (int i = 0; i <= 4; i++) {
                float f = i / 4f;
                double a = Math.PI * f;
                c.drawText(format(scale.ratio(f)), cx - (float) Math.cos(a) * (r - 41*dp),
                        cy - Math.max(10*dp, (float) Math.sin(a) * (r - 35*dp)), paint);
            }
            double pointer = Math.PI * scale.fraction(value);
            c.drawCircle(cx - (float) Math.cos(pointer) * (r - 9*dp),
                    cy - (float) Math.sin(pointer) * (r - 9*dp) - 4*dp, 5*dp, paint);
        }
        paint.setColor(0xff071426);
        c.drawRoundRect(cx - 38*dp, cy - 43*dp, cx + 38*dp, cy - 5*dp, 20*dp, 20*dp, paint);
        paint.setColor(0xffd4af37);
        paint.setTextSize(17 * dp);
        c.drawText(label, cx, cy - 18*dp, paint);
    }
}
