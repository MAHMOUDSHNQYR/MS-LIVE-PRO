package io.opentakserver.opentakicu;

import android.app.Activity;
import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraExtensionCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.util.SizeF;
import androidx.appcompat.app.AlertDialog;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class LensReport {
    private static final ExecutorService reader = Executors.newSingleThreadExecutor();

    // Reading extension metadata can block on an OEM service. Do not open another camera.
    static void show(Activity activity) {
        Context context = activity.getApplicationContext();
        reader.execute(() -> {
            String report = read(context);
            activity.runOnUiThread(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) {
                    new AlertDialog.Builder(activity).setTitle(R.string.lens_report)
                            .setMessage(report).setPositiveButton(R.string.ok, null).show();
                }
            });
        });
    }

    private static String supported(Context context, boolean value) {
        return context.getString(value ? R.string.yes : R.string.no);
    }

    private static String read(Context context) {
        CameraManager manager = context.getSystemService(CameraManager.class);
        StringBuilder out = new StringBuilder(context.getString(R.string.lens_note));
        try {
            for (String id : manager.getCameraIdList()) {
                try {
                    CameraCharacteristics c = manager.getCameraCharacteristics(id);
                    Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                    int side = Integer.valueOf(CameraCharacteristics.LENS_FACING_FRONT).equals(facing)
                            ? R.string.front_lens : Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(facing)
                            ? R.string.rear_lens : R.string.external_lens;
                    float[] lengths = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                    SizeF size = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
                    int[] capabilities = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
                    String manual = "—", fast = "—", portrait = "—", night = "—";
                    if (capabilities != null) {
                        manual = supported(context, Arrays.stream(capabilities).anyMatch(v ->
                                v == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR));
                        fast = supported(context, Arrays.stream(capabilities).anyMatch(v ->
                                v == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO));
                    }
                    android.hardware.camera2.params.StreamConfigurationMap map =
                            c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                    if (map != null) {
                        android.util.Range<Integer>[] rates = map.getHighSpeedVideoFpsRanges();
                        if (rates != null && rates.length != 0) {
                            int maximum = 0;
                            for (android.util.Range<Integer> rate : rates) {
                                maximum = Math.max(maximum, rate.getUpper());
                            }
                            fast += " · " + context.getString(R.string.settings_summary_fps, String.valueOf(maximum));
                        }
                    }
                    if (Build.VERSION.SDK_INT >= 31) {
                        try {
                            List<Integer> modes = manager.getCameraExtensionCharacteristics(id).getSupportedExtensions();
                            portrait = supported(context, modes.contains(CameraExtensionCharacteristics.EXTENSION_BOKEH));
                            night = supported(context, modes.contains(CameraExtensionCharacteristics.EXTENSION_NIGHT));
                        } catch (Exception unavailable) {
                            // Retain the ordinary Camera2 data if the vendor extension service is unavailable.
                        }
                    }
                    out.append("\n\n").append(context.getString(R.string.lens_info, id, context.getString(side),
                            lengths == null ? "—" : Arrays.toString(lengths), size == null ? "—" : size,
                            manual, fast, portrait, night));
                } catch (Exception unavailable) {
                    out.append("\n").append(id).append(" · ").append(context.getString(R.string.lens_error));
                }
            }
        } catch (Exception unavailable) {
            return context.getString(R.string.lens_error);
        }
        return out.toString();
    }
}
