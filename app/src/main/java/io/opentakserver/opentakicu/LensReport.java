package io.opentakserver.opentakicu;

import android.app.Activity;
import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraExtensionCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.util.SizeF;
import android.util.Size;
import android.graphics.ImageFormat;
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

    static int gcd(int a, int b) {
        while (b != 0) {
            int remainder = a % b;
            a = b;
            b = remainder;
        }
        return a;
    }

    private static String read(Context context) {
        CameraManager manager = context.getSystemService(CameraManager.class);
        StringBuilder out = new StringBuilder(context.getString(R.string.lens_note));
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    out.append("\n").append(context.getString(R.string.ms_concurrent))
                            .append(" · ").append(manager.getConcurrentCameraIds());
                } catch (Exception unavailable) {
                    out.append("\n").append(context.getString(R.string.lens_error));
                }
            }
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
                    StringBuilder formats = new StringBuilder();
                    formats.append("\nOIS · ").append(supported(context, CinematicProfile.has(
                            c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION),
                            CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON)));
                    formats.append("   EIS · ").append(supported(context, CinematicProfile.has(
                            c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES),
                            CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON)));
                    formats.append("\n").append(context.getString(R.string.ms_boost)).append(" · ")
                            .append(supported(context, Build.VERSION.SDK_INT >= 35 && CinematicProfile.has(
                                    c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES),
                                    CameraCharacteristics.CONTROL_AE_MODE_ON_LOW_LIGHT_BOOST_BRIGHTNESS_PRIORITY)));
                    if (Build.VERSION.SDK_INT >= 30) {
                        android.util.Range<Float> range = c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
                        if (range != null) formats.append("\n").append(range.getLower()).append("× – ")
                                .append(range.getUpper()).append("×");
                    }
                    if (Build.VERSION.SDK_INT >= 28 && capabilities != null && Arrays.stream(capabilities)
                            .anyMatch(v -> v == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)) {
                        formats.append("\n").append(context.getString(R.string.logical, c.getPhysicalCameraIds().toString()));
                    }
                    if (map != null) {
                        boolean raw = capabilities != null && Arrays.stream(capabilities)
                                .anyMatch(v -> v == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
                                && map.isOutputSupportedFor(ImageFormat.RAW_SENSOR);
                        formats.append("\nRAW · ").append(supported(context, raw));
                        formats.append("\n").append(context.getString(R.string.jpeg_sizes));
                        java.util.Set<Size> jpeg = new java.util.LinkedHashSet<>();
                        Size[] regular = map.getOutputSizes(ImageFormat.JPEG);
                        Size[] high = map.getHighResolutionOutputSizes(ImageFormat.JPEG);
                        if (regular != null) jpeg.addAll(Arrays.asList(regular));
                        if (high != null) jpeg.addAll(Arrays.asList(high));
                        for (Size resolution : jpeg) {
                            int w = resolution.getWidth(), h = resolution.getHeight();
                            int divisor = gcd(w, h);
                            formats.append("\n").append(resolution).append(" · ")
                                    .append(w / divisor).append(":").append(h / divisor);
                        }
                        Size[] sizes = map.getHighSpeedVideoSizes();
                        if (sizes != null && sizes.length > 0) {
                            formats.append("\n").append(context.getString(R.string.high_speed));
                            for (Size resolution : sizes) {
                                formats.append("\n").append(resolution).append(" · ")
                                        .append(Arrays.toString(map.getHighSpeedVideoFpsRangesFor(resolution)));
                            }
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
                            manual, fast, portrait, night)).append(formats);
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
