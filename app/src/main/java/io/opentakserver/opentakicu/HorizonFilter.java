package io.opentakserver.opentakicu;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.opengl.Matrix;
import com.pedro.encoder.input.gl.render.filters.RotationFilterRender;

/** Before ticker composition. Only the GL thread touches the transform matrix. */
final class HorizonFilter extends RotationFilterRender implements SensorEventListener {
    private final Horizon roll = new Horizon();
    private volatile boolean tracking;
    private volatile float displayAngle;

    void display(int orientation) { displayAngle = -orientation; }

    @Override public void onSensorChanged(SensorEvent event) {
        float x = event.values[0], y = event.values[1];
        if (x*x + y*y >= 4) {
            roll.sample(x, y);
            tracking = true;
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override protected void drawFilter() {
        float angle = tracking ? roll.angle() : displayAngle;
        float crop = Horizon.crop(angle);
        Matrix.setIdentityM(MVPMatrix, 0);
        Matrix.scaleM(MVPMatrix, 0, crop / Horizon.ASPECT, crop, 1);
        Matrix.rotateM(MVPMatrix, 0, angle, 0, 0, 1);
        Matrix.scaleM(MVPMatrix, 0, Horizon.ASPECT, 1, 1);
        super.drawFilter();
    }
}
