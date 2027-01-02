package io.opentakserver.opentakicu;

/** Roll relative to natural landscape on a portrait-native handset. */
final class Horizon {
    static final float ASPECT = 16f / 9;
    private boolean initialized;
    private volatile float degrees;

    void sample(float x, float y) {
        if (x*x + y*y < 4) return; // Pointed at the floor or ceiling, roll is indeterminate.
        float target = (float) -Math.toDegrees(Math.atan2(y, x));
        float delta = (target - degrees + 540) % 360 - 180;
        degrees = initialized ? (degrees + delta * .32f + 360) % 360 : (target + 360) % 360;
        initialized = true;
    }

    float angle() { return degrees; }

    static float crop(float angle) {
        double r = Math.toRadians(angle);
        return (float) (Math.abs(Math.cos(r)) + ASPECT * Math.abs(Math.sin(r)));
    }
}
