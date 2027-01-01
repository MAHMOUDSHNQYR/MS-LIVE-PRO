package io.opentakserver.opentakicu;

final class TickerMotion {
    private TickerMotion() {}

    // Use NaN for the gap so the renderer also hides the bar and both borders.
    static float left(int width, int textWidth, long elapsedMs) {
        double pixelsPerMs = width * 0.09 / 1000;
        double travelMs = (width + (double) textWidth) / pixelsPerMs;
        double phase = Math.max(0L, elapsedMs) % (travelMs + 5000);
        return phase >= travelMs ? Float.NaN : (float) (phase * pixelsPerMs - textWidth);
    }
}
