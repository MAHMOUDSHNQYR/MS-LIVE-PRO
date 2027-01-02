package io.opentakserver.opentakicu;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;
import android.util.Range;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import androidx.camera.camera2.interop.CaptureRequestOptions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static android.hardware.camera2.CameraCharacteristics.*;

final class PhotoControls {
    private final Range<Integer> sensitivity, compensation;
    private final Range<Long> exposure;
    private final Float focus;
    private final List<Integer> balance = new ArrayList<>();
    private final List<Integer> names = new ArrayList<>();
    private final boolean manual;
    private Integer iso, wb, ev;
    private Long shutter;
    private Float distance;

    PhotoControls(CameraCharacteristics c) {
        sensitivity = c.get(SENSOR_INFO_SENSITIVITY_RANGE);
        exposure = c.get(SENSOR_INFO_EXPOSURE_TIME_RANGE);
        compensation = c.get(CONTROL_AE_COMPENSATION_RANGE);
        focus = c.get(LENS_INFO_MINIMUM_FOCUS_DISTANCE);
        int[] caps = c.get(REQUEST_AVAILABLE_CAPABILITIES);
        manual = caps != null && Arrays.stream(caps).anyMatch(v -> v == REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
                && exposure != null && sensitivity != null;
        int[] modes = c.get(CONTROL_AWB_AVAILABLE_MODES);
        if (modes != null) for (int mode : modes) {
            int name;
            switch (mode) {
                case CONTROL_AWB_MODE_DAYLIGHT: name = R.string.wb_day; break;
                case CONTROL_AWB_MODE_CLOUDY_DAYLIGHT: name = R.string.wb_cloud; break;
                case CONTROL_AWB_MODE_INCANDESCENT: name = R.string.wb_tungsten; break;
                case CONTROL_AWB_MODE_FLUORESCENT: name = R.string.wb_fluorescent; break;
                default: continue;
            }
            balance.add(mode);
            names.add(name);
        }
    }

    boolean hasManual() { return manual; }
    boolean manualFocus() { return distance != null; }
    boolean manualExposure() { return iso != null; }

    void apply(CaptureRequestOptions.Builder b) {
        if (iso != null) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CONTROL_AE_MODE_OFF);
            b.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso);
            b.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, shutter);
        } else if (ev != null) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, ev);
        }
        if (distance != null) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CONTROL_AF_MODE_OFF);
            b.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, distance);
        }
        if (wb != null) b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, wb);
    }

    private static TextView chip(LinearLayout rows, String text) {
        TextView button = new TextView(rows.getContext());
        button.setText(text);
        button.setTextColor(0xffd4af37);
        int height = Math.round(52 * rows.getResources().getDisplayMetrics().density);
        button.setGravity(android.view.Gravity.CENTER);
        button.setMaxLines(2);
        button.setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        rows.addView(button, new LinearLayout.LayoutParams(0, height, 1));
        return button;
    }

    private <T> void menu(LinearLayout rows, String title, List<String> labels, List<T> values,
                          T selected, java.util.function.Consumer<T> select, Runnable changed) {
        if (values.isEmpty()) return;
        int index = values.indexOf(selected);
        String auto = rows.getContext().getString(R.string.photo_auto);
        TextView button = chip(rows, title + "\n" + (index < 0 ? auto : labels.get(index)));
        button.setOnClickListener(v -> {
            PopupMenu popup = new PopupMenu(v.getContext(), v);
            popup.getMenu().add(0, 0, 0, auto);
            for (int i = 0; i < labels.size(); i++) popup.getMenu().add(0, i+1, i+1, labels.get(i));
            popup.setOnMenuItemClickListener(item -> {
                int i = item.getItemId() - 1;
                select.accept(i < 0 ? null : values.get(i));
                changed.run();
                return true;
            });
            popup.show();
        });
    }

    private static List<String> labels(List<?> values) {
        List<String> labels = new ArrayList<>();
        for (Object value : values) labels.add(value.toString());
        return labels;
    }

    void show(LinearLayout rows, Runnable changed) {
        Context context = rows.getContext();
        rows.removeAllViews();
        chip(rows, context.getString(R.string.photo_auto)).setOnClickListener(v -> {
            iso = wb = ev = null;
            shutter = null;
            distance = null;
            changed.run();
        });
        List<Integer> sensitivities = new ArrayList<>();
        for (int v : new int[]{50,100,200,400,800,1600,3200,6400,12800}) {
            if (sensitivity.contains(v)) sensitivities.add(v);
        }
        if (!sensitivities.contains(sensitivity.getLower())) sensitivities.add(0,sensitivity.getLower());
        List<Long> times = new ArrayList<>();
        List<String> speeds = new ArrayList<>();
        for (int d : new int[]{8000,4000,2000,1000,500,250,125,100,60,50,30,15,8,4,2,1}) {
            long ns = 1_000_000_000L / d;
            if (exposure.contains(ns)) {
                times.add(ns);
                speeds.add("1/" + d + " s");
            }
        }
        menu(rows, "ISO", labels(sensitivities), sensitivities, iso, value -> {
            iso = value;
            if (value == null) shutter = null;
            else if (shutter == null) shutter = exposure.clamp(1_000_000_000L / 60);
        }, changed);
        menu(rows, context.getString(R.string.photo_shutter), speeds, times, shutter, value -> {
            shutter = value;
            if (value == null) iso = null;
            else if (iso == null) iso = sensitivity.clamp(100);
        }, changed);
        List<Float> distances = new ArrayList<>();
        if (focus != null && focus > 0) for (int i = 0; i <= 20; i++) distances.add(focus * (i / 20f));
        List<String> focusLabels = new ArrayList<>();
        for (Float d : distances) focusLabels.add(String.format(Locale.US, "%.2f", d));
        menu(rows, context.getString(R.string.photo_focus), focusLabels, distances, distance,
                value -> distance = value, changed);
        List<String> presets = new ArrayList<>();
        for (int name : names) presets.add(context.getString(name));
        menu(rows, context.getString(R.string.photo_wb), presets, balance, wb, value -> wb = value, changed);
        List<Integer> steps = new ArrayList<>();
        if (compensation != null && !compensation.getLower().equals(compensation.getUpper())) {
            for (int i = compensation.getLower(); i <= compensation.getUpper(); i++) steps.add(i);
        }
        if (!manualExposure()) menu(rows, context.getString(R.string.photo_ev), labels(steps),
                steps, ev, value -> ev = value, changed);
    }
}
