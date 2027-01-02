package io.opentakserver.opentakicu;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import androidx.camera.camera2.interop.Camera2CameraInfo;
import androidx.camera.core.CameraInfo;
import androidx.camera.core.CameraSelector;
import androidx.camera.lifecycle.ProcessCameraProvider;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class PhotoLens {
    final CameraSelector selector;
    final String id;
    final CameraCharacteristics characteristics;
    final boolean physical;
    private int role;

    private PhotoLens(CameraSelector selector, String id, CameraCharacteristics c, boolean physical) {
        this.selector = selector;
        this.id = id;
        characteristics = c;
        this.physical = physical;
    }

    String label(Context context) {
        Integer side = characteristics.get(CameraCharacteristics.LENS_FACING);
        String name = context.getString(Integer.valueOf(CameraCharacteristics.LENS_FACING_FRONT).equals(side)
                ? R.string.front_lens : R.string.rear_lens);
        float[] focal = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        if (role != 0) name += " · " + context.getString(role);
        return name + " " + id + (focal == null || focal.length == 0 ? "" : " · " + focal[0] + " mm");
    }

    // Use relative horizontal field of view, not the order of the camera IDs.
    static int role(double relative) {
        if (!(relative > 0) || !Double.isFinite(relative)) return 0;
        if (relative < .80) return R.string.lens_wide;
        if (relative > 1.40) return R.string.lens_tele;
        return R.string.lens_standard;
    }

    private double normalizedFocal() {
        if (!Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(
                characteristics.get(CameraCharacteristics.LENS_FACING))) return 0;
        float[] lengths = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        android.util.SizeF sensor = characteristics.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        if (sensor == null || sensor.getWidth() <= 0 || lengths == null || lengths.length != 1) return 0;
        return lengths[0] / sensor.getWidth();
    }

    static List<PhotoLens> available(Context context, ProcessCameraProvider provider) {
        CameraManager manager = context.getSystemService(CameraManager.class);
        List<PhotoLens> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (CameraInfo info : provider.getAvailableCameraInfos()) {
            String id = Camera2CameraInfo.from(info).getCameraId();
            try {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                result.add(new PhotoLens(info.getCameraSelector(), id, c, false));
                seen.add(id);
            } catch (Exception unavailable) {
                // A removable camera may disappear during enumeration.
            }
        }
        if (Build.VERSION.SDK_INT >= 28) {
            for (PhotoLens parent : new ArrayList<>(result)) {
                for (String id : parent.characteristics.getPhysicalCameraIds()) {
                    if (seen.contains(id)) continue;
                    try {
                        CameraCharacteristics c = manager.getCameraCharacteristics(id);
                        CameraSelector selector = CameraSelector.Builder.fromSelector(parent.selector)
                                .setPhysicalCameraId(id).build();
                        if (provider.hasCamera(selector)) {
                            result.add(new PhotoLens(selector, id, c, true));
                            seen.add(id);
                        }
                    } catch (Exception unavailable) {
                        // Do not invent a zoom ratio for a hidden physical camera.
                    }
                }
            }
        }
        double reference = 0;
        for (PhotoLens entry : result) {
            if ("0".equals(entry.id)) reference = entry.normalizedFocal();
        }
        if (reference > 0) for (PhotoLens entry : result) {
            entry.role = role(entry.normalizedFocal() / reference);
        }
        return result;
    }
}
