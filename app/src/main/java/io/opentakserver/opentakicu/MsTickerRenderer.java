package io.opentakserver.opentakicu;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

/** Draws into the bottom strip texture. */
public final class MsTickerRenderer {
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private String cachedMessage;
    private int cachedHeight;
    private StaticLayout layout;

    public void draw(Canvas canvas, int width, int height, long elapsedMs, String message) {
        if (width <= 0 || height <= 0 || message == null || message.trim().isEmpty()) return;
        int h = height;
        if (layout == null || !message.equals(cachedMessage) || cachedHeight != h) {
            text.setColor(Color.rgb(244, 212, 119));
            text.setTextSize(h * .44f);
            text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            int tw = Math.max(1, (int) Math.ceil(Layout.getDesiredWidth(message, text)) + 2);
            layout = StaticLayout.Builder.obtain(message, 0, message.length(), text, tw)
                    .setTextDirection(android.text.TextDirectionHeuristics.FIRSTSTRONG_RTL)
                    .setIncludePad(false).setMaxLines(1).build();
            cachedMessage = message;
            cachedHeight = h;
        }
        float x = TickerMotion.left(width, layout.getWidth(), elapsedMs);
        if (Float.isNaN(x)) return;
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
