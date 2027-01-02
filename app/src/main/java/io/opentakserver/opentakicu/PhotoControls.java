package io.opentakserver.opentakicu;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;
import android.util.Range;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.ScrollView;
import androidx.appcompat.app.AlertDialog;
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

    private static Spinner row(LinearLayout rows, String title, List<String> items, int selected) {
        Context context = rows.getContext();
        TextView label = new TextView(context);
        label.setText(title);
        label.setTextColor(0xffd4af37);
        rows.addView(label);
        Spinner spinner = new Spinner(context);
        ArrayList<String> options = new ArrayList<>();
        options.add(context.getString(R.string.photo_auto));
        options.addAll(items);
        spinner.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, options));
        spinner.setSelection(selected + 1);
        rows.addView(spinner);
        return spinner;
    }

    private static <T> T selected(Spinner spinner, List<T> values) {
        int index = spinner == null ? -1 : spinner.getSelectedItemPosition() - 1;
        return index < 0 ? null : values.get(index);
    }

    private static List<String> labels(List<?> values) {
        List<String> labels = new ArrayList<>();
        for (Object value : values) labels.add(value.toString());
        return labels;
    }

    void show(Context context, Runnable changed) {
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * context.getResources().getDisplayMetrics().density);
        rows.setPadding(pad, pad, pad, pad);
        TextView note = new TextView(context);
        note.setText(R.string.photo_manual_note);
        rows.addView(note);
        List<Integer> sensitivities = new ArrayList<>();
        for (int v : new int[]{50,100,200,400,800,1600,3200,6400,12800}) {
            if (sensitivity.contains(v)) sensitivities.add(v);
        }
        if (!sensitivities.contains(sensitivity.getLower())) sensitivities.add(0,sensitivity.getLower());
        List<Long> times = new ArrayList<>();
        List<String> speeds = new ArrayList<>();
        for (int d : new int[]{8000,4000,2000,1000,500,250,125,60,30,15,8,4,2,1}) {
            long ns = 1_000_000_000L / d;
            if (exposure.contains(ns)) {
                times.add(ns);
                speeds.add("1/" + d + " s");
            }
        }
        Spinner sensitivityMenu = row(rows, "ISO", labels(sensitivities), sensitivities.indexOf(iso));
        Spinner timeMenu = row(rows, context.getString(R.string.photo_shutter), speeds, times.indexOf(shutter));
        List<Float> distances = new ArrayList<>();
        if (focus != null && focus > 0) for (int i = 0; i <= 20; i++) distances.add(focus * (i / 20f));
        List<String> focusLabels = new ArrayList<>();
        for (Float d : distances) focusLabels.add(String.format(Locale.US, "%.2f", d));
        Spinner focusMenu = distances.isEmpty() ? null : row(rows, context.getString(R.string.photo_focus),
                focusLabels, distances.indexOf(distance));
        List<String> presets = new ArrayList<>();
        for (int name : names) presets.add(context.getString(name));
        Spinner wbMenu = presets.isEmpty() ? null : row(rows, context.getString(R.string.photo_wb), presets, balance.indexOf(wb));
        List<Integer> steps = new ArrayList<>();
        if (compensation != null && !compensation.getLower().equals(compensation.getUpper())) {
            for (int i = compensation.getLower(); i <= compensation.getUpper(); i++) steps.add(i);
        }
        Spinner evMenu = steps.isEmpty() ? null : row(rows, context.getString(R.string.photo_ev), labels(steps), steps.indexOf(ev));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(rows);
        new AlertDialog.Builder(context).setTitle(R.string.pro_mode).setView(scroll)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.ok, (dialog, which) -> {
                    Integer newIso = selected(sensitivityMenu, sensitivities);
                    Long newTime = selected(timeMenu, times);
                    if ((iso != null && newIso == null) || (shutter != null && newTime == null)
                            || (newIso == null && newTime == null)) {
                        iso = null;
                        shutter = null;
                    } else {
                        iso = newIso == null ? sensitivity.clamp(100) : newIso;
                        shutter = newTime == null ? exposure.clamp(1_000_000_000L / 60) : newTime;
                    }
                    distance = selected(focusMenu, distances);
                    wb = selected(wbMenu, balance);
                    ev = selected(evMenu, steps);
                    changed.run();
                }).show();
    }
}
