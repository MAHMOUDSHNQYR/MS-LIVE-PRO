package io.opentakserver.opentakicu;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import com.pedro.encoder.input.gl.render.filters.RotationFilterRender;

/** Device experiment only. Deliberately excluded from the APK until calibrated on both lenses. */
final class HorizonFilterPrototype extends RotationFilterRender implements SensorEventListener {
    private final HorizonTransform transform = new HorizonTransform();
    private final double cos, sin;
    private final SensorManager manager;

    HorizonFilterPrototype(SensorManager manager, int sensorToOutputDegrees) {
        this.manager = manager;
        cos = Math.cos(Math.toRadians(sensorToOutputDegrees));
        sin = Math.sin(Math.toRadians(sensorToOutputDegrees));
    }

    boolean start() {
        Sensor gravity = manager.getDefaultSensor(Sensor.TYPE_GRAVITY);
        return gravity != null && manager.registerListener(this, gravity, SensorManager.SENSOR_DELAY_GAME);
    }

    @Override public void onSensorChanged(SensorEvent event) {
        float x = event.values[0], y = event.values[1];
        transform.sample(x * cos - y * sin, x * sin + y * cos, event.timestamp);
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override protected void drawFilter() {
        transform.write(MVPMatrix);
        super.drawFilter();
    }

    @Override public void release() {
        manager.unregisterListener(this);
        super.release();
    }
}
