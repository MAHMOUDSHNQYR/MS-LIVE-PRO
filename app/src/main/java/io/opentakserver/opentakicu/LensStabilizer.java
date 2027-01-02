package io.opentakserver.opentakicu;

import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.os.Handler;
import android.os.Looper;
import com.pedro.encoder.input.sources.video.Camera2Source;
import java.util.concurrent.atomic.AtomicBoolean;

/** Apply both keys in a single request after the new Camera2 session produces a frame. */
final class LensStabilizer {
    enum Mode { OFF, OPTICAL, ELECTRONIC }
    static Mode choose(boolean enabled, boolean optical, boolean electronic) {
        if (!enabled) return Mode.OFF;
        return optical ? Mode.OPTICAL : electronic ? Mode.ELECTRONIC : Mode.OFF;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private int generation;

    void arm(Camera2Source source, CameraManager manager, String expectedId,
             boolean enabled, boolean cinematic, int fps, Runnable unavailable) {
        int ticket = ++generation;
        AtomicBoolean first = new AtomicBoolean(true);
        source.setCustomOnCaptureCompletedCallback((session, request, result) -> {
            String frameId;
            try { frameId = session.getDevice().getId(); }
            catch (IllegalStateException closed) { return kotlin.Unit.INSTANCE; }
            if (expectedId != null && !expectedId.equals(frameId)) return kotlin.Unit.INSTANCE;
            if (first.getAndSet(false)) main.post(() -> {
                if (ticket != generation || !source.isRunning()) return;
                source.setCustomOnCaptureCompletedCallback(null);
                try {
                    String id = frameId;
                    if (!id.equals(source.getCurrentCameraId())) return;
                    CameraCharacteristics c = manager.getCameraCharacteristics(id);
                    boolean optical = CinematicProfile.has(c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION),
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON);
                    boolean electronic = CinematicProfile.has(c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES),
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON);
                    Mode mode = choose(enabled, optical, electronic);
                    if (!cinematic && !optical && !electronic) {
                        if (enabled) unavailable.run();
                        return;
                    }
                    boolean applied = source.setCustomRequest(builder -> {
                        if (optical) builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                                mode == Mode.OPTICAL ? CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                                        : CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF);
                        if (electronic) builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                                mode == Mode.ELECTRONIC ? CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                                        : CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
                        if (cinematic) CinematicProfile.apply(c, builder, fps);
                        return kotlin.Unit.INSTANCE;
                    });
                    if (!applied || enabled && mode == Mode.OFF) unavailable.run();
                } catch (Exception unsupported) {
                    if (enabled || cinematic) unavailable.run();
                }
            });
            return kotlin.Unit.INSTANCE;
        });
    }

}
