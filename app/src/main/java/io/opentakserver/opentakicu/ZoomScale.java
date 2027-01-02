package io.opentakserver.opentakicu;

/** Equal arc lengths for equal focal length ratios. */
final class ZoomScale {
    final float min, max;

    ZoomScale(float lower, float upper) {
        min = lower > 0 && Float.isFinite(lower) ? lower : 1;
        max = Float.isFinite(upper) ? Math.max(min, upper) : min;
    }

    float clamp(float ratio) {
        return Float.isFinite(ratio) ? Math.max(min, Math.min(max, ratio)) : min;
    }

    float fraction(float ratio) {
        return max == min ? 0 : (float) (Math.log(clamp(ratio) / min) / Math.log(max / min));
    }

    float ratio(float fraction) {
        return clamp((float) (min * Math.pow(max / min, Math.max(0, Math.min(1, fraction)))));
    }
}
