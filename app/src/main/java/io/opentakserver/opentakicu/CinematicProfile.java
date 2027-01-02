package io.opentakserver.opentakicu;

import android.content.SharedPreferences;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;
import android.os.Build;
import io.opentakserver.opentakicu.contants.Preferences;
import static android.hardware.camera2.CameraMetadata.*;

/** Request vendor auto controls only on the active camera. Never replace a saved normal profile. */
final class CinematicProfile {
    static boolean enabled(SharedPreferences prefs) {
        return prefs.getBoolean("ms_cinematic", false)
                && Preferences.VIDEO_SOURCE_DEFAULT.equals(prefs.getString(
                        Preferences.VIDEO_SOURCE, Preferences.VIDEO_SOURCE_DEFAULT));
    }

    static boolean has(int[] modes, int wanted) {
        if (modes != null) for (int mode : modes) if (mode == wanted) return true;
        return false;
    }

    static int exposure(int[] modes, int sdk, int fps) {
        if (sdk >= 35 && fps > 0 && fps <= 30
                && has(modes, CONTROL_AE_MODE_ON_LOW_LIGHT_BOOST_BRIGHTNESS_PRIORITY))
            return CONTROL_AE_MODE_ON_LOW_LIGHT_BOOST_BRIGHTNESS_PRIORITY;
        return has(modes, CONTROL_AE_MODE_ON) ? CONTROL_AE_MODE_ON : -1;
    }

    static void apply(CameraCharacteristics c, CaptureRequest.Builder b, int fps) {
        if (has(c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES), CONTROL_AF_MODE_CONTINUOUS_VIDEO))
            b.set(CaptureRequest.CONTROL_AF_MODE, CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        if (has(c.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES), CONTROL_AWB_MODE_AUTO))
            b.set(CaptureRequest.CONTROL_AWB_MODE, CONTROL_AWB_MODE_AUTO);
        if (has(c.get(CameraCharacteristics.CONTROL_AVAILABLE_EFFECTS), CONTROL_EFFECT_MODE_OFF))
            b.set(CaptureRequest.CONTROL_EFFECT_MODE, CONTROL_EFFECT_MODE_OFF);
        int ae = exposure(c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES), Build.VERSION.SDK_INT, fps);
        if (ae >= 0) b.set(CaptureRequest.CONTROL_AE_MODE, ae);
    }
}
