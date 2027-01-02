package io.opentakserver.opentakicu;

/** Prototype for a fixed 16:9 camera texture and a fixed 16:9 output surface.
 * The renderer reads one atomic angle per frame. No camera or codec calls.
 */
final class HorizonTransform {
    static final double ASPECT = 16.0 / 9.0;
    private volatile double roll;
    private long lastNs;

    // Input is the gravity sensor projected onto the unmirrored camera plane.
    // Near vertical aiming, gravity cannot determine roll. Hold the last angle.
    void sample(double x, double y, long timeNs) {
        if (Math.hypot(x, y) < 1.5 || timeNs <= lastNs) return;
        double target = Math.atan2(x, y);
        double delta = Math.IEEEremainder(target - roll, 2 * Math.PI);
        double gain = lastNs == 0 ? 1 : -Math.expm1(-(timeNs - lastNs) / 45_000_000.0);
        roll += delta * gain;
        lastNs = timeNs;
    }

    void write(float[] m) {
        double angle = -roll;
        double c = Math.cos(angle), s = Math.sin(angle);
        // Scale in pixel coordinates before projection into normalized GL coordinates.
        double crop = Math.abs(c) + ASPECT * Math.abs(s);
        java.util.Arrays.fill(m, 0f);
        m[0] = m[5] = (float) (crop * c);
        m[1] = (float) (crop * ASPECT * s);
        m[4] = (float) (-crop * s / ASPECT);
        m[10] = m[15] = 1f;
    }
}
