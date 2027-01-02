package io.opentakserver.opentakicu;

import android.content.ContentValues;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;
import android.media.MediaScannerConnection;
import android.os.Build;
import android.os.Bundle;
import android.util.Size;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.camera2.interop.Camera2CameraControl;
import androidx.camera.camera2.interop.CaptureRequestOptions;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.MeteringPoint;
import androidx.camera.core.Preview;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.extensions.ExtensionMode;
import androidx.camera.extensions.ExtensionsManager;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.common.util.concurrent.ListenableFuture;
import java.io.File;
import java.util.List;
import java.util.concurrent.Executor;
import io.opentakserver.opentakicu.utils.PathUtils;

/** Dedicated idle-only photo session. Never shares RootEncoder surfaces. */
public final class PhotoActivity extends AppCompatActivity {
    private Executor main;
    private PreviewView view;
    private ZoomDial zoom;
    private boolean pinching;
    private int binding;
    private ListenableFuture<Void> zoomRequest;
    private Float pendingZoom;

    private void zoomTo(float value) {
        if (camera == null || opening || saving) return;
        if (zoomRequest != null) {
            pendingZoom = value;
            return;
        }
        int session = binding;
        ListenableFuture<Void> sent = camera.getCameraControl().setZoomRatio(value);
        zoomRequest = sent;
        sent.addListener(() -> {
            if (binding != session || sent != zoomRequest) return;
            zoomRequest = null;
            Float next = pendingZoom;
            pendingZoom = null;
            if (next != null) zoomTo(next);
            else try { sent.get(); }
            catch (Exception unsupported) { syncZoom(); }
        }, main);
    }

    private void syncZoom() {
        if (camera == null) return;
        androidx.camera.core.ZoomState state = camera.getCameraInfo().getZoomState().getValue();
        if (state != null) zoom.range(state.getMinZoomRatio(), state.getMaxZoomRatio(), state.getZoomRatio());
    }

    private TextView lensLabel, lock, size;
    private View shutter;
    private LinearLayout modes;
    private ProcessCameraProvider provider;
    private ExtensionsManager extensions;
    private List<PhotoLens> lenses;
    private PhotoLens lens;
    private PhotoControls controls;
    private Camera camera;
    private Preview preview;
    private ImageCapture capture;
    private boolean saving, locked, pro, opening;
    private int requestId;
    private final android.media.MediaActionSound sound = new android.media.MediaActionSound();
    private android.widget.CheckBox audible;
    private int extension = ExtensionMode.NONE;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.ms_photo);
        main = ContextCompat.getMainExecutor(this);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.photo_root), (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        view = findViewById(R.id.still_preview);
        zoom = findViewById(R.id.photo_zoom);
        zoom.setListener(this::zoomTo);
        if (getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
            android.widget.FrameLayout.LayoutParams params = (android.widget.FrameLayout.LayoutParams) zoom.getLayoutParams();
            params.gravity = android.view.Gravity.RIGHT | android.view.Gravity.CENTER_VERTICAL;
            params.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
            zoom.setLayoutParams(params);
        }
        view.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        lensLabel = findViewById(R.id.photo_lens);
        size = findViewById(R.id.photo_size);
        shutter = findViewById(R.id.photo_capture);
        modes = findViewById(R.id.still_modes);
        lock = findViewById(R.id.photo_lock);
        findViewById(R.id.photo_back).setOnClickListener(v -> finish());
        audible = findViewById(R.id.photo_sound);
        audible.setChecked(getPreferences(0).getBoolean("sound", false));
        audible.setOnCheckedChangeListener((v, checked) ->
                getPreferences(0).edit().putBoolean("sound", checked).apply());
        shutter.setOnClickListener(v -> save());
        lensLabel.setOnClickListener(v -> {
            if (saving || lenses == null) return;
            String[] labels = new String[lenses.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = lenses.get(i).label(this);
            new AlertDialog.Builder(this).setTitle(R.string.photo_lens).setItems(labels,
                    (dialog, index) -> bind(lenses.get(index), ExtensionMode.NONE, false)).show();
        });
        view.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) pinching = false;
            if (zoom.pinch(event)) pinching = true;
            if (event.getActionMasked() == MotionEvent.ACTION_UP && !pinching && !locked)
                focus(event.getX(), event.getY(), false);
            return true;
        });
        lock.setOnClickListener(v -> {
            if (saving || camera == null) return;
            if (locked) {
                camera.getCameraControl().cancelFocusAndMetering();
                locked = false;
                updateControls();
            } else focus(view.getWidth()/2f, view.getHeight()/2f, true);
        });
        ListenableFuture<ProcessCameraProvider> ready = ProcessCameraProvider.getInstance(this);
        ready.addListener(() -> {
            if (isDestroyed() || isFinishing()) return;
            try {
                provider = ready.get();
                lenses = PhotoLens.available(this, provider);
                if (lenses.isEmpty()) throw new IllegalStateException();
                PhotoLens first = lenses.get(0);
                for (PhotoLens candidate : lenses) if ("0".equals(candidate.id)) first = candidate;
                bind(first, ExtensionMode.NONE, false);
                loadExtensions();
            } catch (Exception unavailable) {
                message(R.string.photo_error);
                finish();
            }
        }, main);
    }

    private void loadExtensions() {
        ListenableFuture<ExtensionsManager> ready;
        try {
            ready = ExtensionsManager.getInstanceAsync(this, provider);
        } catch (RuntimeException unavailable) {
            return;
        }
        ready.addListener(() -> {
            if (isDestroyed() || isFinishing()) return;
            try {
                extensions = ready.get();
                if (lens != null && camera != null) refreshModes();
            } catch (Exception unsupported) {
                // Plain JPEG capture does not depend on the OEM extension service.
            }
        }, main);
    }

    private boolean supports(int type) {
        if (extensions == null || lens.physical) return false;
        try {
            return extensions.isExtensionAvailable(lens.selector, type);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private void option(int title, int type, boolean manual) {
        TextView button = new TextView(this);
        button.setTextAppearance(R.style.MsMode);
        button.setText(title);
        button.setSingleLine();
        int pad = Math.round(14 * getResources().getDisplayMetrics().density);
        button.setPadding(pad, pad, pad, pad);
        button.setTextColor(type == extension && manual == pro ? 0xffd4af37 : 0xffffffff);
        button.setOnClickListener(v -> {
            if (saving) return;
            if (type == extension && manual == pro) return;
            bind(lens, type, manual);
        });
        modes.addView(button);
    }

    private void refreshModes() {
        modes.removeAllViews();
        option(R.string.photo, ExtensionMode.NONE, false);
        if (supports(ExtensionMode.BOKEH)) option(R.string.portrait_mode, ExtensionMode.BOKEH, false);
        if (supports(ExtensionMode.NIGHT)) option(R.string.night_mode, ExtensionMode.NIGHT, false);
        if (controls.hasManual() && !lens.physical) option(R.string.pro_mode, ExtensionMode.NONE, true);
    }

    private void configureBokeh() {
        TextView strength = findViewById(R.id.bokeh_strength);
        strength.setVisibility(View.GONE);
        strength.setOnClickListener(null);
        if (extension != ExtensionMode.BOKEH) return;
        try {
            androidx.camera.extensions.CameraExtensionsInfo info =
                    extensions.getCameraExtensionsInfo(camera.getCameraInfo());
            if (info == null || !info.isExtensionStrengthAvailable()) return;
            androidx.camera.extensions.CameraExtensionsControl control =
                    extensions.getCameraExtensionsControl(camera.getCameraControl());
            if (control == null) return;
            strength.setText(R.string.portrait_mode);
            strength.setVisibility(View.VISIBLE);
            Camera bound = camera;
            strength.setOnClickListener(v -> {
                android.widget.PopupMenu menu = new android.widget.PopupMenu(this, v);
                for (int i = 0; i <= 100; i += 25) menu.getMenu().add(0, i, i, i + "%");
                menu.setOnMenuItemClickListener(item -> {
                    if (saving || opening || camera != bound) return false;
                    try {
                        control.setExtensionStrength(item.getItemId());
                        strength.setText(getString(R.string.portrait_mode) + " " + item.getTitle());
                    } catch (RuntimeException unsupported) {
                        strength.setVisibility(View.GONE);
                    }
                    return true;
                });
                menu.show();
            });
        } catch (RuntimeException unavailable) {
            // Strength is optional even when the vendor provides a working bokeh session.
        }
    }

    private void configureFlip() {
        View flip = findViewById(R.id.photo_flip);
        flip.setVisibility(View.GONE);
        Integer facing = lens.characteristics.get(CameraCharacteristics.LENS_FACING);
        if (facing == null) return;
        int target = facing == CameraCharacteristics.LENS_FACING_FRONT
                ? CameraCharacteristics.LENS_FACING_BACK : CameraCharacteristics.LENS_FACING_FRONT;
        for (PhotoLens candidate : lenses) {
            if (candidate.physical || !Integer.valueOf(target).equals(
                    candidate.characteristics.get(CameraCharacteristics.LENS_FACING))) continue;
            flip.setVisibility(View.VISIBLE);
            flip.setOnClickListener(v -> {
                int mode = ExtensionMode.NONE;
                if (extension != ExtensionMode.NONE && extensions != null) {
                    try {
                        if (extensions.isExtensionAvailable(candidate.selector, extension)) mode = extension;
                    } catch (RuntimeException unsupported) { /* ordinary JPEG */ }
                }
                bind(candidate, mode, false);
            });
            break;
        }
    }

    private void release() {
        binding++;
        zoom.cancelMotion();
        zoom.setVisibility(View.GONE);
        zoomRequest = null;
        pendingZoom = null;
        requestId++;
        if (camera != null) camera.getCameraInfo().getCameraState().removeObservers(this);
        if (provider != null && preview != null && capture != null) provider.unbind(preview, capture);
        preview = null;
        capture = null;
        camera = null;
        shutter.setEnabled(false);
    }

    private void bind(PhotoLens next, int type, boolean manual) {
        if (saving || opening || isFinishing() || isDestroyed()) return;
        if (camera != null && next == lens && type == extension && type == ExtensionMode.NONE
                && camera.getCameraInfo().getCameraState().getValue() != null
                && camera.getCameraInfo().getCameraState().getValue().getType() == androidx.camera.core.CameraState.Type.OPEN) {
            pro = manual;
            locked = false;
            camera.getCameraControl().cancelFocusAndMetering();
            controls = new PhotoControls(lens.characteristics);
            refreshModes();
            updateControls();
            return;
        }
        opening = true;
        PhotoLens previous = lens;
        release();
        locked = false;
        try {
            CameraSelector selector = type == ExtensionMode.NONE ? next.selector
                    : extensions.getExtensionEnabledCameraSelector(next.selector, type);
            preview = new Preview.Builder().build();
            preview.setSurfaceProvider(view.getSurfaceProvider());
            ImageCapture.Builder builder = new ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY);
            if (type == ExtensionMode.NONE) {
                builder.setResolutionSelector(new ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                        .setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE).build());
            }
            capture = builder.build();
            camera = provider.bindToLifecycle(this, selector, preview, capture);
            lens = next;
            extension = type;
            pro = manual;
            controls = new PhotoControls(lens.characteristics);
            configureFlip();
            configureBokeh();
            lensLabel.setText(lens.label(this));
            if (capture.getResolutionInfo() != null) {
                Size resolution = capture.getResolutionInfo().getResolution();
                size.setText(resolution.toString());
            } else size.setText("");
            refreshModes();
            Camera bound = camera;
            int session = binding;
            camera.getCameraInfo().getCameraState().observe(this, state -> {
                if (camera != bound || binding != session) return;
                shutter.setEnabled(!saving && state.getType() == androidx.camera.core.CameraState.Type.OPEN);
                if (state.getType() == androidx.camera.core.CameraState.Type.OPEN) {
                    opening = false;
                    syncZoom();
                    updateControls();
                }
                if (state.getError() != null) {
                    opening = false;
                    if (state.getError().getType() == androidx.camera.core.CameraState.ErrorType.CRITICAL) {
                        view.post(() -> {
                            if (session != binding || isFinishing() || isDestroyed() || saving) return;
                            if (type != ExtensionMode.NONE || previous != null && next != previous) {
                                message(R.string.ms_fallback);
                                PhotoLens fallback = previous == null ? next : previous;
                                release();
                                lens = null;
                                bind(fallback, ExtensionMode.NONE, false);
                            } else message(R.string.photo_error);
                        });
                    }
                }
            });

        } catch (RuntimeException incompatible) {
            opening = false;
            release();
            if (previous != null && (previous != next || type != ExtensionMode.NONE || manual)) {
                message(R.string.ms_fallback);
                lens = null;
                bind(previous, ExtensionMode.NONE, false);
            } else { message(R.string.photo_error); finish(); }
        }
    }

    private void focus(float x, float y, boolean hold) {
        if (camera == null || opening || saving || controls.manualFocus() || extension != ExtensionMode.NONE) return;
        MeteringPoint point = view.getMeteringPointFactory().createPoint(x, y);
        FocusMeteringAction.Builder action = new FocusMeteringAction.Builder(point,
                FocusMeteringAction.FLAG_AF | FocusMeteringAction.FLAG_AE);
        if (hold) action.disableAutoCancel();
        if (!camera.getCameraInfo().isFocusMeteringSupported(action.build())) {
            message(R.string.photo_lock_failed);
            return;
        }
        Camera current = camera;
        int session = binding;
        ListenableFuture<androidx.camera.core.FocusMeteringResult> result =
                current.getCameraControl().startFocusAndMetering(action.build());
        if (hold) result.addListener(() -> {
            if (camera != current || binding != session || isDestroyed()) return;
            try {
                locked = result.get().isFocusSuccessful();
            } catch (Exception failed) {
                locked = false;
            }
            if (!locked) {
                current.getCameraControl().cancelFocusAndMetering();
                message(R.string.photo_lock_failed);
            }
            updateControls();
        }, main);
    }

    private void updateControls() {
        if (camera == null) return;
        android.widget.FrameLayout.LayoutParams layout = (android.widget.FrameLayout.LayoutParams) zoom.getLayoutParams();
        layout.bottomMargin = pro ? Math.round(52 * getResources().getDisplayMetrics().density) : 0;
        zoom.setLayoutParams(layout);
        findViewById(R.id.pro_panel).setVisibility(pro ? View.VISIBLE : View.GONE);
        if (pro) controls.show(findViewById(R.id.pro_rows), this::updateControls);
        Integer afRegions = lens.characteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF);
        boolean canLock = afRegions != null && afRegions > 0 && extension == ExtensionMode.NONE && !controls.manualFocus() && !controls.manualExposure()
                && Boolean.TRUE.equals(lens.characteristics.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE));
        if (canLock && view.getWidth() > 0 && view.getHeight() > 0) {
            MeteringPoint center = view.getMeteringPointFactory().createPoint(view.getWidth()/2f, view.getHeight()/2f);
            canLock = camera.getCameraInfo().isFocusMeteringSupported(new FocusMeteringAction.Builder(
                    center, FocusMeteringAction.FLAG_AF).build());
        }
        if (!canLock && locked) {
            camera.getCameraControl().cancelFocusAndMetering();
            locked = false;
        }
        lock.setVisibility(canLock ? View.VISIBLE : View.GONE);
        lock.setText(locked ? R.string.photo_unlock : R.string.photo_lock);
        if (extension != ExtensionMode.NONE) return;
        CaptureRequestOptions.Builder options = new CaptureRequestOptions.Builder();
        if (locked) options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true);
        if (pro) controls.apply(options);
        Camera current = camera;
        ListenableFuture<Void> applied = Camera2CameraControl.from(current.getCameraControl())
                .setCaptureRequestOptions(options.build());
        int id = ++requestId;
        applied.addListener(() -> {
            if (id != requestId || camera != current || isDestroyed()) return;
            try { applied.get(); }
            catch (Exception failure) {
                if (getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                        && !(failure.getCause() instanceof androidx.camera.core.CameraControl.OperationCanceledException))
                    message(R.string.ms_controls_error);
            }
        }, main);
    }

    private void save() {
        if (saving || capture == null || view.getDisplay() == null) return;
        String name = "MS_" + System.currentTimeMillis() + ".jpg";
        ImageCapture.OutputFileOptions output;
        File file = new File(PathUtils.getRecordPath(), name);
        if (Build.VERSION.SDK_INT >= 29) {
            // CameraX handles insert, IS_PENDING and publication for resolver outputs.
            ContentValues values = PhotoStore.jpeg(name);
            output = new ImageCapture.OutputFileOptions.Builder(getContentResolver(),
                    PhotoStore.collection(), values).build();
        } else {
            File dir = file.getParentFile();
            if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) {
                message(R.string.saved_photo_failed);
                return;
            }
            output = new ImageCapture.OutputFileOptions.Builder(file).build();
        }
        zoom.cancelMotion();
        saving = true;
        findViewById(R.id.pro_panel).setVisibility(View.GONE);
        shutter.setEnabled(false);
        capture.setTargetRotation(view.getDisplay().getRotation());
        capture.takePicture(output, main, new ImageCapture.OnImageSavedCallback() {
            @Override public void onImageSaved(@NonNull ImageCapture.OutputFileResults result) {
                if (Build.VERSION.SDK_INT >= 29 && (result.getSavedUri() == null
                        || !"content".equals(result.getSavedUri().getScheme()))) {
                    done(R.string.saved_photo_failed);
                    return;
                }
                if (Build.VERSION.SDK_INT < 29) MediaScannerConnection.scanFile(getApplicationContext(),
                        new String[]{file.getAbsolutePath()}, null, null);
                if (!isFinishing() && !isDestroyed() && hasWindowFocus()) {
                    shutter.animate().scaleX(.8f).scaleY(.8f).setDuration(85).withEndAction(() ->
                            shutter.animate().scaleX(1).scaleY(1).setDuration(120).start()).start();
                    android.media.AudioManager audio = getSystemService(android.media.AudioManager.class);
                    if (audible.isChecked() && audio != null &&
                            audio.getRingerMode() == android.media.AudioManager.RINGER_MODE_NORMAL &&
                            audio.getStreamVolume(android.media.AudioManager.STREAM_SYSTEM) > 0)
                        sound.play(android.media.MediaActionSound.SHUTTER_CLICK);
                }
                done(R.string.photo_saved);
            }
            @Override public void onError(@NonNull ImageCaptureException exception) {
                done(R.string.saved_photo_failed);
            }
            private void done(int text) {
                saving = false;
                if (!isDestroyed()) {
                    if (pro) findViewById(R.id.pro_panel).setVisibility(View.VISIBLE);
                    shutter.setEnabled(capture != null && camera != null &&
                            camera.getCameraInfo().getCameraState().getValue() != null &&
                            camera.getCameraInfo().getCameraState().getValue().getType() == androidx.camera.core.CameraState.Type.OPEN);
                    message(text);
                }
            }
        });
    }

    private void message(int text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @Override protected void onStop() {
        if (isFinishing()) release();
        super.onStop();
    }

    @Override protected void onDestroy() {
        release();
        sound.release();
        super.onDestroy();
    }
}
