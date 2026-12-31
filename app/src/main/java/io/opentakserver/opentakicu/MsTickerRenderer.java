package io.opentakserver.opentakicu;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

/** Draws a scrolling Arabic ticker in video pixel coordinates. */
public final class MsTickerRenderer {
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private String cachedMessage;
    private int cachedHeight;
    private StaticLayout layout;

    public void draw(Canvas canvas, int width, int height, long elapsedMs, String message) {
        if (width <= 0 || height <= 0 || message == null || message.trim().isEmpty()) return;
        int h = Math.max(1, Math.round(height * 100f / 1080f));
        if (layout == null || !message.equals(cachedMessage) || cachedHeight != h) {
            text.setColor(Color.rgb(244, 212, 119));
            text.setTextSize(h * .44f);
            text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            int tw = Math.max(1, (int) Math.ceil(Layout.getDesiredWidth(message, text)) + 2);
            layout = StaticLayout.Builder.obtain(message, 0, message.length(), text, tw)
                    .setIncludePad(false).setMaxLines(1).build();
            cachedMessage = message;
            cachedHeight = h;
        }
        float speed = width * .09f;
        double travelMs = (width + layout.getWidth()) * 1000.0 / speed;
        double phase = Math.max(0L, elapsedMs) % (travelMs + 5000.0);
        if (phase >= travelMs) return;
        float x = -layout.getWidth() + (float)(phase * speed / 1000.0);
        int top = height - h;
        int edge = Math.max(1, Math.round(h * .025f));
        canvas.save();
        canvas.clipRect(0, top, width, height);
        bar.setColor(Color.rgb(7, 20, 38));
        canvas.drawRect(0, top, width, height, bar);
        bar.setColor(Color.rgb(212, 175, 55));
        canvas.drawRect(0, top, width, top + edge, bar);
        canvas.drawRect(0, height - edge, width, height, bar);
        canvas.translate(x, top + (h - layout.getHeight()) / 2f);
        layout.draw(canvas);
        canvas.restore();
    }
}
