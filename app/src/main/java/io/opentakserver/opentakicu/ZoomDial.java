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
    private float min = 1, max = 1, value = 1, lastX;
    private String label;

    public ZoomDial(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        paint.setTextSize(15 * dp);
        setClickable(true);
        setValue(1);
    }

    void setListener(Listener listener) { this.listener = listener; }

    void range(float min, float max, float current) {
        this.min = Math.max(.01f, min);
        this.max = Math.max(this.min, max);
        setEnabled(this.max > this.min);
        setValue(current);
    }

    void setValue(float ratio) {
        value = Math.max(min, Math.min(max, ratio));
        label = String.format(Locale.US, "%.1f×", value);
        setContentDescription("التقريب " + label);
        invalidate();
    }

    private void select(float ratio) {
        setValue(ratio);
        if (listener != null) listener.zoom(value);
    }

    @Override public boolean performClick() {
        super.performClick();
        select(value < 1 ? 1 : value < 2 && max >= 2 ? 2 : value < 5 && max >= 5 ? 5 : 1);
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        float x = event.getX();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = x;
                setPressed(true);
                break;
            case MotionEvent.ACTION_MOVE:
                if (isPressed() && Math.abs(x - lastX) < 4 * dp) break;
                setPressed(false);
                select(value * (float) Math.pow(2, (x - lastX) / (90 * dp)));
                lastX = x;
                break;
            case MotionEvent.ACTION_UP:
                if (isPressed()) performClick();
                setPressed(false);
                break;
            case MotionEvent.ACTION_CANCEL:
                setPressed(false);
                break;
        }
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        float center = getWidth() / 2f;
        float baseline = getHeight() - 3 * dp;
        paint.setColor(0xffffd777);
        c.drawText(label, center, 16 * dp, paint);
        // Equal travel for each doubling, so wide and telephoto are equally precise.
        double position = 10 * Math.log(value) / Math.log(2);
        for (int i = (int) position - 15; i <= position + 15; i++) {
            double ratio = Math.pow(2, i / 10.0);
            if (ratio < min || ratio > max) continue;
            float x = (float) (i - position) * 9 * dp;
            float y = baseline - x * x / (1000 * dp);
            paint.setStrokeWidth(dp);
            paint.setColor(i % 5 == 0 ? 0xfff4d477 : 0xff8193ad);
            c.drawLine(center + x, y, center + x, y - (i % 5 == 0 ? 12 : 6) * dp, paint);
        }
        paint.setStrokeWidth(3 * dp);
        paint.setColor(0xffffd777);
        c.drawLine(center, 21 * dp, center, baseline, paint);
    }
}
