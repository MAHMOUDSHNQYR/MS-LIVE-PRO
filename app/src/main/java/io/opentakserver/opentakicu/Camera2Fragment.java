package io.opentakserver.opentakicu;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.IBinder;
import android.util.Log;
import android.util.Range;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.firebase.BuildConfig;
import com.google.firebase.analytics.FirebaseAnalytics;
import com.pedro.common.ConnectChecker;
import com.pedro.encoder.input.sources.video.Camera2Source;
import com.pedro.encoder.input.video.CameraHelper;

import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;
import io.opentakserver.opentakicu.contants.Preferences;

import com.pedro.library.view.OpenGlView;

public class Camera2Fragment extends Fragment
        implements Button.OnClickListener, SurfaceHolder.Callback, View.OnTouchListener,
        SharedPreferences.OnSharedPreferenceChangeListener, ConnectChecker, PopupMenu.OnMenuItemClickListener {

    private final String LOGTAG = "Camera2Fragment";
    SharedPreferences pref;

    private Activity activity;
    private OpenGlView openGlView;
    private FloatingActionButton bStartStop;
    private PopupMenu popupMenu;
    PopupMenuHandler popupMenuHandler;
    private final Handler handler = new Handler();

    private TextView tvBitrate;
    private TextView tvLocationFix;
    private TextView tvStreamPath;
    private TextView tvRecording;
    private TextView tvTakServer;
    private FloatingActionButton pictureButton;
    private FloatingActionButton flashlight;
    private View whiteOverlay;
    private View screenCaptureOverlay;
    private FloatingActionButton videoSourceButton;
    private FloatingActionButton switchCameraButton;
    private ZoomDial zoomSlider;
    private boolean pinching;

    private boolean service_bound = false;
    private boolean awaitingScreenCapturePermission = false;
    private Camera2Service camera_service;
    private long last_fix_time = 0;
    private FirebaseAnalytics mFirebaseAnalytics;

    private ActivityResultLauncher<Intent> screenCaptureLauncher;
    private ActivityResultLauncher<Intent> photoLauncher;

    private void openPhotoCamera() {
        if (camera_service == null || busy || service_bound || awaitingScreenCapturePermission
                || !camera_service.enterPhotoSession()) {
            Toast.makeText(activity, R.string.photo_locked, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            photoLauncher.launch(new Intent(activity, PhotoActivity.class));
        } catch (RuntimeException unavailable) {
            camera_service.leavePhotoSession();
            camera_service.startPreview(openGlView);
            Toast.makeText(activity, R.string.photo_error, Toast.LENGTH_LONG).show();
        }
    }


    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceBundle) {
        Log.d(LOGTAG, "onCreateView");
        android.widget.FrameLayout root = new android.widget.FrameLayout(requireContext());
        inflater.inflate(R.layout.camera2_fragment, root, true);
        return root;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Log.d(LOGTAG, "onViewCreated");

        getViews();

        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(Camera2Service.EXIT_APP);
        intentFilter.addAction(Camera2Service.START_STREAM);
        intentFilter.addAction(Camera2Service.STOP_STREAM);
        intentFilter.addAction(Camera2Service.AUTH_ERROR);
        intentFilter.addAction(Camera2Service.CONNECTION_FAILED);
        intentFilter.addAction(Camera2Service.TOOK_PICTURE);
        intentFilter.addAction(Camera2Service.NEW_BITRATE);
        intentFilter.addAction(Camera2Service.LOCATION_CHANGE);
        intentFilter.addAction(TcpClient.TAK_SERVER_CONNECTED);
        intentFilter.addAction(TcpClient.TAK_SERVER_DISCONNECTED);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);
        } else {
            activity.registerReceiver(receiver, intentFilter);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity.startForegroundService(new Intent(activity, Camera2Service.class));
        } else {
            activity.startService(new Intent(activity, Camera2Service.class));
        }

        Camera2Service.observer.observe(getViewLifecycleOwner(), cameraService -> {
            Log.d(LOGTAG, "observer");
            camera_service = cameraService;
            if (cameraService != null) {
                popupMenuHandler = new PopupMenuHandler(cameraService, getActivity());
                if (!service_bound && (cameraService.getStream().isRecording() || cameraService.getStream().isStreaming())) {
                    mode = cameraService.getStream().isStreaming() ? CaptureMode.LIVE : CaptureMode.VIDEO;
                    activity.bindService(new Intent(activity, Camera2Service.class), mConnection, Context.BIND_IMPORTANT);
                }
                setZoomRange();
            } else {
                Log.e(LOGTAG, "observer service null");
            }

            // Preview is always started; when Screen is selected but MediaProjection not granted, service uses camera fallback.
            if (openGlView.getHolder().getSurface().isValid() && camera_service != null) {
                camera_service.startPreview(openGlView);
                Log.d(LOGTAG, "Observer started preview");
            }
        });
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        Log.d(LOGTAG, "onAttach");

        if (context instanceof Activity) {
            activity = (Activity) context;
        }
    }

    final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (action != null && action.equals(Camera2Service.EXIT_APP)) {
                Log.d(LOGTAG, "Exiting app");
                activity.finishAndRemoveTask();
            } else if (action != null && action.equals(Camera2Service.START_STREAM)) {
                if (camera_service != null && camera_service.inPhotoSession()) return;
                if (!service_bound) {
                    activity.bindService(new Intent(activity, Camera2Service.class), mConnection, Context.BIND_IMPORTANT);
                    bStartStop.setImageResource(R.drawable.stop);
                    lockScreenOrientation();
                }
                if (pref.getBoolean(Preferences.RECORD_VIDEO, Preferences.RECORD_VIDEO_DEFAULT)) {
                    tvRecording.setText(R.string.yes);
                    tvRecording.setTextColor(Color.GREEN);
                }
            } else if (action != null && (action.equals(Camera2Service.STOP_STREAM) || action.equals(Camera2Service.AUTH_ERROR) || action.equals(Camera2Service.CONNECTION_FAILED))) {
                bStartStop.setImageResource(R.drawable.ic_record);
                if (service_bound)
                    activity.unbindService(mConnection);

                service_bound = false;
                setPreviewSurfaceSecure(false);
                unlockScreenOrientation();
                if (pref.getBoolean(Preferences.RECORD_VIDEO, Preferences.RECORD_VIDEO_DEFAULT)) {
                    tvRecording.setText(R.string.no);
                    tvRecording.setTextColor(Color.RED);
                }

                setStatusState();
                // If we were in screen mode and the stream stopped externally (e.g. network),
                // try to restore the local camera preview.
                String videoSource = pref.getString(Preferences.VIDEO_SOURCE, Preferences.VIDEO_SOURCE_DEFAULT);
                if (videoSource != null && videoSource.equals(Preferences.VIDEO_SOURCE_SCREEN)
                        && camera_service != null && openGlView != null && openGlView.getHolder().getSurface().isValid()) {
                    if (screenCaptureOverlay != null) {
                        screenCaptureOverlay.setVisibility(View.GONE);
                    }
                    // If a screen capture token already exists, keep preview hidden while idle in
                    // screen mode (avoids rotated camera fallback confusion after stop).
                    if (camera_service.hasScreenCapture()) {
                        openGlView.setVisibility(View.INVISIBLE);
                        camera_service.stopPreview();
                    } else {
                        openGlView.setVisibility(View.VISIBLE);
                        camera_service.startPreview(openGlView);
                    }
                }
            } else if (action != null && action.equals(Camera2Service.TOOK_PICTURE)) {
                activity.runOnUiThread(() -> whiteOverlay.setVisibility(View.INVISIBLE));
            } else if (action != null && action.equals(Camera2Service.NEW_BITRATE)) {
                long bitrate = intent.getLongExtra(Camera2Service.NEW_BITRATE, 0) / 1000;
                tvBitrate.setText(getString(R.string.settings_summary_kbps, String.valueOf(bitrate)));
            } else if (action != null && action.equals(Camera2Service.LOCATION_CHANGE)) {
                last_fix_time = System.currentTimeMillis();
                tvLocationFix.setText(R.string.yes);
                tvLocationFix.setTextColor(Color.GREEN);
            } else if (action != null && action.equals(TcpClient.TAK_SERVER_CONNECTED)) {
                tvTakServer.setText(R.string.connected);
                tvTakServer.setTextColor(Color.GREEN);
            } else if (action != null && action.equals(TcpClient.TAK_SERVER_DISCONNECTED)) {
                tvTakServer.setText(R.string.disconnected);
                tvTakServer.setTextColor(Color.RED);
            }
        }
    };

    private boolean networkCallbackRegistered = false;
    private ConnectivityManager.NetworkCallback networkCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(@NonNull Network network) {
            super.onAvailable(network);
        }

        @Override
        public void onLost(@NonNull Network network) {
            super.onLost(network);
            // Runs on the ConnectivityThread and can arrive after the fragment has been detached,
            // so do not use the fragment's context here.
            Camera2Service service = camera_service;
            if (service == null) {
                Log.d(LOGTAG, "Network lost, no camera service");
                return;
            }
            if (!service.getStream().isStreaming()) return;
            service.networkFailed(StreamFailure.NETWORK);
        }

        @Override
        public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities networkCapabilities) {
            super.onCapabilitiesChanged(network, networkCapabilities);
            final boolean unmetered = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
        }
    };


    //Suppress this warning for Android versions less than 13
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override
    public void onCreate(Bundle savedInstanceState) {
        Log.d(LOGTAG, "onCreate");
        super.onCreate(savedInstanceState);
        pref = PreferenceManager.getDefaultSharedPreferences(activity);
        mode = preferredMode();
        pref.registerOnSharedPreferenceChangeListener(this);

        photoLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            // Reattach the video preview from onResume after CameraX has stopped.
            if (camera_service != null) camera_service.leavePhotoSession();
        });
        screenCaptureLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    awaitingScreenCapturePermission = false;
                    if (activity == null) return;
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null && camera_service != null) {
                        boolean prepared = camera_service.setScreenCaptureResult(result.getResultCode(), result.getData());
                        if (!prepared) {
                            Toast.makeText(activity, R.string.error_preparing_stream, Toast.LENGTH_LONG).show();
                            bStartStop.setImageResource(R.drawable.ic_record);
                            unlockScreenOrientation();
                            return;
                        }
                        setPreviewSurfaceSecure(true);

                        if (!service_bound) {
                            activity.bindService(new Intent(activity, Camera2Service.class), mConnection, Context.BIND_IMPORTANT);
                        } else {
                            // Already bound (e.g. camera fallback preview); re-prepare with ScreenSource and start streaming.
                            camera_service.startStream(mode);
                            if (openGlView != null) {
                                openGlView.setVisibility(View.INVISIBLE);
                            }
                        }
                        bStartStop.setImageResource(R.drawable.stop);
                        lockScreenOrientation();
                        if (pref.getBoolean(Preferences.RECORD_VIDEO, Preferences.RECORD_VIDEO_DEFAULT)) {
                            tvRecording.setText(R.string.yes);
                            tvRecording.setTextColor(Color.GREEN);
                        }
                        if (screenCaptureOverlay != null) {
                            screenCaptureOverlay.setVisibility(View.VISIBLE);
                            screenCaptureOverlay.bringToFront();
                        }
                    } else {
                        Toast.makeText(activity, R.string.screen_denied, Toast.LENGTH_LONG).show();
                        bStartStop.setImageResource(R.drawable.ic_record);
                        unlockScreenOrientation();
                    }
                }
        );

        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        if (!BuildConfig.DEBUG) {
            mFirebaseAnalytics = FirebaseAnalytics.getInstance(activity);
            Bundle bundle = new Bundle();
            bundle.putString("Activity", "MainActivity");
            mFirebaseAnalytics.logEvent("Start", bundle);
        }

        String uid = pref.getString(Preferences.UID, null);
        if (uid == null)
            pref.edit().putString(Preferences.UID, Preferences.UID_DEFAULT).apply();

        NetworkRequest networkRequest = new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .build();

        ConnectivityManager connectivityManager = activity.getSystemService(ConnectivityManager.class);
        connectivityManager.requestNetwork(networkRequest, networkCallback);
        networkCallbackRegistered = true;
    }

    private void setZoomRange() {
        if (camera_service != null && camera_service.getStream().getVideoSource() instanceof Camera2Source) {
            Camera2Source camera2Source = (Camera2Source) camera_service.getStream().getVideoSource();
            Range<Float> zoomRange = camera2Source.getZoomRange();
            zoomSlider.range(zoomRange.getLower(), zoomRange.getUpper(), camera_service.getZoom());
        } else {
            zoomSlider.range(1, 1, 1);
        }
    }

    private void setStatusState() {
        if (tvLocationFix == null)
            return;

        if (pref.getBoolean(Preferences.ATAK_SEND_COT, Preferences.ATAK_SEND_COT_DEFAULT)) {
            tvLocationFix.setText(R.string.not_streaming);
            tvLocationFix.setTextColor(Color.YELLOW);
            tvTakServer.setText(R.string.not_streaming);
            tvTakServer.setTextColor(Color.YELLOW);
        } else {
            tvLocationFix.setText(R.string.disabled);
            tvLocationFix.setTextColor(Color.YELLOW);
            tvTakServer.setText(R.string.disabled);
            tvTakServer.setTextColor(Color.YELLOW);
        }

        tvStreamPath.setText(getString(R.string.settings_summary_fps,
                pref.getString(Preferences.VIDEO_FPS, Preferences.VIDEO_FPS_DEFAULT)));
        tvBitrate.setText(getString(R.string.settings_summary_kbps,
                pref.getString(Preferences.VIDEO_BITRATE, Preferences.VIDEO_BITRATE_DEFAULT)));

        if (pref.getBoolean(Preferences.RECORD_VIDEO, Preferences.RECORD_VIDEO_DEFAULT)) {
            tvRecording.setText(R.string.not_streaming);
            tvRecording.setTextColor(Color.YELLOW);
        } else {
            tvRecording.setText(R.string.disabled);
            tvRecording.setTextColor(Color.YELLOW);
        }
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacks(msTimerTick);
        activity.unregisterReceiver(receiver);
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        pref.unregisterOnSharedPreferenceChangeListener(this);
        super.onDestroy();
        handler.removeCallbacks(msTimerTick);
        Log.d(LOGTAG, "onDestroy");
        if (networkCallbackRegistered) {
            try {
                activity.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(networkCallback);
            } catch (IllegalArgumentException e) {
                Log.w(LOGTAG, "Network callback was not registered", e);
            }
            networkCallbackRegistered = false;
        }
        if (camera_service != null && (camera_service.getStream().isRecording()
                || camera_service.getStream().isStreaming()) && activity.isChangingConfigurations()) {
            if (service_bound) activity.unbindService(mConnection);
            return;
        }
        if (camera_service != null) {
            camera_service.stopPreview();
            camera_service.getStream().release();
        }
        activity.stopService(new Intent(activity, Camera2Service.class));
    }

    @Override
    public void onPause() {
        super.onPause();
        handler.removeCallbacks(msTimerTick);
        Log.d(LOGTAG, "onPause");
        if (screenCaptureOverlay != null) {
            screenCaptureOverlay.setVisibility(View.GONE);
        }
        if (openGlView != null) {
            openGlView.setVisibility(View.VISIBLE);
        }
        // Launching the Android screen-capture chooser briefly pauses this fragment; avoid
        // tearing down camera/GL preview during that handoff to reduce dead-thread callback noise.
        if (awaitingScreenCapturePermission) {
            Log.d(LOGTAG, "onPause while awaiting screen-capture permission; keeping preview alive");
            return;
        }
        if (camera_service != null)
            camera_service.stopPreview();
    }

    @Override
    public void onResume() {
        super.onResume();
        zoomSlider.setCinematic(CinematicProfile.enabled(pref));
        if (camera_service != null && camera_service.inPhotoSession()) camera_service.leavePhotoSession();
        handler.removeCallbacks(msTimerTick);
        handler.post(msTimerTick);
        Log.d(LOGTAG, "onResume");
        String videoSource = pref.getString(Preferences.VIDEO_SOURCE, Preferences.VIDEO_SOURCE_DEFAULT);
        boolean isScreenStreaming = Preferences.VIDEO_SOURCE_SCREEN.equals(videoSource)
                && camera_service != null && camera_service.hasScreenCapture()
                && (camera_service.getStream().isStreaming() || camera_service.getStream().isRecording());

        if (isScreenStreaming) {
            setPreviewSurfaceSecure(true);
            // Force preview surface behind our overlay so recursive capture is not visible.
            if (openGlView instanceof SurfaceView) {
                SurfaceView sv = (SurfaceView) openGlView;
                sv.setZOrderOnTop(false);
                sv.setZOrderMediaOverlay(false);
            }
            if (openGlView != null) {
                openGlView.setVisibility(View.INVISIBLE);
            }
            if (screenCaptureOverlay != null) {
                screenCaptureOverlay.setVisibility(View.VISIBLE);
                screenCaptureOverlay.bringToFront();
            }
            if (camera_service != null && openGlView != null && openGlView.getHolder().getSurface().isValid()) {
                camera_service.startPreview(openGlView);
            }
        } else {
            setPreviewSurfaceSecure(false);
            boolean screenIdleWithCapture = Preferences.VIDEO_SOURCE_SCREEN.equals(videoSource)
                    && camera_service != null && camera_service.hasScreenCapture();
            if (openGlView != null) {
                openGlView.setVisibility(screenIdleWithCapture ? View.INVISIBLE : View.VISIBLE);
            }
            if (screenCaptureOverlay != null) {
                screenCaptureOverlay.setVisibility(View.GONE);
            }
            if (!screenIdleWithCapture
                    && camera_service != null && openGlView != null && openGlView.getHolder().getSurface().isValid()) {
                camera_service.startPreview(openGlView);
                Log.d(LOGTAG, "onResume started preview");
            } else {
                Log.d(LOGTAG, "onResume didn't start preview " + (camera_service == null) + " " + (openGlView == null));
            }
        }
    }

    private CaptureMode mode;
    private TextView signal, msRecordingTimer, msPauseButton;
    private View tools, toggle, info, modes;
    private boolean busy;
    private long toolsUntil;

    private CaptureMode preferredMode() {
        return CaptureMode.preferred(pref.getBoolean(Preferences.STREAM_VIDEO, Preferences.STREAM_VIDEO_DEFAULT),
                pref.getBoolean(Preferences.RECORD_VIDEO, Preferences.RECORD_VIDEO_DEFAULT));
    }

    private void selectMode(CaptureMode selected) {
        if (busy || service_bound || awaitingScreenCapturePermission) return;
        mode = selected;
        renderControls(false);
    }

    private void highlight(int id, CaptureMode option) {
        TextView label = activity.findViewById(id);
        label.setSelected(mode == option);
        label.setTextColor(mode == option ? 0xffd4af37 : Color.WHITE);
        label.setTypeface(null, mode == option ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    private void renderControls(boolean active) {
        busy = active;
        toolsUntil = 0;
        highlight(R.id.mode_photo, CaptureMode.PHOTO);
        highlight(R.id.mode_video, CaptureMode.VIDEO);
        highlight(R.id.mode_live, CaptureMode.LIVE);
        info.setVisibility(active ? View.GONE : View.VISIBLE);
        modes.setVisibility(active ? View.GONE : View.VISIBLE);
        toggle.setVisibility(active ? View.VISIBLE : View.GONE);
        tools.setVisibility(active ? View.GONE : View.VISIBLE);
        bStartStop.setVisibility(!active && mode == CaptureMode.PHOTO ? View.GONE : View.VISIBLE);
        bStartStop.setImageResource(active ? R.drawable.stop : R.drawable.ic_record);
        bStartStop.setBackgroundTintList(android.content.res.ColorStateList.valueOf(active ? 0xffc52232 : 0xffd4af37));
        bStartStop.setImageTintList(android.content.res.ColorStateList.valueOf(active ? Color.WHITE : 0xff071426));
        bStartStop.setContentDescription(getString(mode == CaptureMode.LIVE
                ? (active ? R.string.stop_stream : R.string.start_stream)
                : (active ? R.string.stop_record : R.string.start_record)));
        pictureButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                !active && mode == CaptureMode.PHOTO ? 0xffd4af37 : 0xff071426));
        pictureButton.setImageTintList(android.content.res.ColorStateList.valueOf(
                !active && mode == CaptureMode.PHOTO ? 0xff071426 : 0xffd4af37));
    }

    private long clipUntil;
    private final Runnable msTimerTick = new Runnable() {
        @Override public void run() {
            boolean recording = camera_service != null && camera_service.getStream().isRecording();
            boolean streaming = camera_service != null && camera_service.getStream().isStreaming();
            if (busy && recording && !streaming && mode == CaptureMode.LIVE) {
                mode = CaptureMode.VIDEO;
                renderControls(true);
            }
            if (busy != (recording || streaming)) {
                if (streaming) mode = CaptureMode.LIVE;
                else if (recording) mode = CaptureMode.VIDEO;
                renderControls(recording || streaming);
            }
            if (busy && android.os.SystemClock.elapsedRealtime() >= toolsUntil) tools.setVisibility(View.GONE);
            msPauseButton.setVisibility(recording ? View.VISIBLE : View.GONE);
            msRecordingTimer.setVisibility(busy ? View.VISIBLE : View.GONE);
            String status = "";
            int peak = busy ? camera_service.meter.read() : -1;
            if (busy) camera_service.followDisplay();
            if (busy && camera_service.liveStatus() != 0) status = getString(camera_service.liveStatus());
            long now = android.os.SystemClock.elapsedRealtime();
            if (!busy) clipUntil = 0;
            if (peak >= 32760) clipUntil = now + 1500;
            if (peak >= 0) {
                int db = (int) Math.round(20 * Math.log10(Math.max(1, peak) / 32768.0));
                status += "  " + (peak == 0 ? "−∞" : Integer.toString(db)) + " dBFS";
                if (now < clipUntil) status += " " + getString(R.string.ms_clip);
            }
            signal.setText(status);
            signal.setVisibility(status.isEmpty() ? View.GONE : View.VISIBLE);
            signal.setTextColor(now < clipUntil ? 0xffff4955 : peak >= 29204 ? 0xffff9933 : 0xffd4af37);
            if (recording) {
                boolean paused = camera_service.isMsRecordingPaused();
                msPauseButton.setEnabled(camera_service.canPause());
                msPauseButton.setText(paused ? "▶" : "Ⅱ");
                msPauseButton.setContentDescription(getString(paused ? R.string.resume_record : R.string.pause_record));
                long sec = camera_service.getRecordingElapsedMs() / 1000;
                String time = String.format(java.util.Locale.US, "%02d:%02d:%02d",
                        sec / 3600, (sec / 60) % 60, sec % 60);
                android.text.SpannableString text = new android.text.SpannableString((paused ? "Ⅱ  " : "REC  ") + time);
                if (!paused) text.setSpan(new android.text.style.ForegroundColorSpan(0xffff4955), 0, 3, 0);
                msRecordingTimer.setTextColor(0xffd4af37);
                msRecordingTimer.setText(text);
            } else if (streaming) {
                msRecordingTimer.setTextColor(0xffff4955);
                msRecordingTimer.setVisibility(View.GONE);
            }
            handler.postDelayed(this, 250);
        }
    };

    private void getViews() {
        signal = activity.findViewById(R.id.ms_signal);
        msRecordingTimer = activity.findViewById(R.id.ms_timer);
        msPauseButton = activity.findViewById(R.id.ms_pause);
        msPauseButton.setOnClickListener(v -> {
            if (camera_service != null) camera_service.toggleMsRecordingPause();
        });
        pictureButton = requireActivity().findViewById(R.id.pictureButton);
        pictureButton.setOnClickListener(this);

        openGlView = activity.findViewById(R.id.openGlView);
        openGlView.setZOrderOnTop(false);
        openGlView.setZOrderMediaOverlay(false);
        openGlView.getHolder().addCallback(this);
        openGlView.setOnTouchListener(this);

        tvBitrate = activity.findViewById(R.id.bitrate_value);
        tvLocationFix = activity.findViewById(R.id.location_fix_status);
        tvStreamPath = activity.findViewById(R.id.stream_path_name);
        tvRecording = activity.findViewById(R.id.recording_status);
        tvTakServer = activity.findViewById(R.id.atak_connection_status);

        videoSourceButton = activity.findViewById(R.id.videoSource);
        videoSourceButton.setOnClickListener(this);

        zoomSlider = activity.findViewById(R.id.zoom_slider);
        zoomSlider.setCinematic(CinematicProfile.enabled(pref));
        zoomSlider.setListener(value -> {
            if (camera_service != null && camera_service.getStream().getVideoSource() instanceof Camera2Source) {
                ((Camera2Source) camera_service.getStream().getVideoSource()).setZoom(value);
            }
        });
        setZoomRange();

        setStatusState();

        bStartStop = activity.findViewById(R.id.b_start_stop);
        bStartStop.setOnClickListener(this);
        switchCameraButton = activity.findViewById(R.id.switch_camera);
        switchCameraButton.setOnClickListener(this);
        whiteOverlay = activity.findViewById(R.id.white_color_overlay);
        screenCaptureOverlay = activity.findViewById(R.id.screen_capture_overlay);

        flashlight = activity.findViewById(R.id.flashlight);
        flashlight.setOnClickListener(this);

        FloatingActionButton settingsButton = activity.findViewById(R.id.settingsButton);
        settingsButton.setOnClickListener(this);

        tools = activity.findViewById(R.id.ms_tools);
        toggle = activity.findViewById(R.id.ms_tools_toggle);
        info = activity.findViewById(R.id.infoOverlay);
        modes = activity.findViewById(R.id.ms_modes);
        toggle.setOnClickListener(v -> {
            boolean show = tools.getVisibility() != View.VISIBLE;
            toolsUntil = show ? android.os.SystemClock.elapsedRealtime() + 5000 : 0;
            tools.setVisibility(show ? View.VISIBLE : View.GONE);
        });
        activity.findViewById(R.id.mode_photo).setOnClickListener(v -> openPhotoCamera());
        activity.findViewById(R.id.mode_video).setOnClickListener(v -> selectMode(CaptureMode.VIDEO));
        activity.findViewById(R.id.mode_live).setOnClickListener(v -> selectMode(CaptureMode.LIVE));
        activity.findViewById(R.id.mode_more).setOnClickListener(v -> LensReport.show(activity));
        renderControls(busy);

        popupMenu = new PopupMenu(activity, videoSourceButton);
        popupMenu.getMenuInflater().inflate(R.menu.popup_menu, popupMenu.getMenu());
        popupMenu.setOnMenuItemClickListener(this);

        requireActivity().getWindow().setStatusBarColor(Color.TRANSPARENT);
        requireActivity().getWindow().setNavigationBarColor(Color.TRANSPARENT);
    }

    private void setPreviewSurfaceSecure(boolean secure) {
        int flag = android.view.WindowManager.LayoutParams.FLAG_SECURE;
        if (secure) activity.getWindow().addFlags(flag);
        else activity.getWindow().clearFlags(flag);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && openGlView instanceof SurfaceView) {
            ((SurfaceView) openGlView).setSecure(secure);
            Log.d(LOGTAG, "setPreviewSurfaceSecure: " + secure);
        }
    }

    private final ServiceConnection mConnection = new ServiceConnection() {
        public void onServiceConnected(ComponentName className, IBinder service) {
            Log.d(LOGTAG, "onServiceConnected");
            String videoSource = pref.getString(Preferences.VIDEO_SOURCE, Preferences.VIDEO_SOURCE_DEFAULT);
            // For screen mode, don't start preview before startStream; that can leave camera fallback active.
            if (!Preferences.VIDEO_SOURCE_SCREEN.equals(videoSource)) {
                camera_service.startPreview(openGlView);
            }
            service_bound = true;
            bStartStop.setImageResource(R.drawable.stop);
            tvLocationFix.setText(R.string.no);
            tvLocationFix.setTextColor(Color.RED);
            tvTakServer.setText(R.string.no);
            tvTakServer.setTextColor(Color.RED);
            camera_service.startStream(mode);
            if (!camera_service.getStream().isRecording() && !camera_service.getStream().isStreaming()) {
                activity.unbindService(this);
                service_bound = false;
                setPreviewSurfaceSecure(false);
                unlockScreenOrientation();
                renderControls(false);
                screenCaptureOverlay.setVisibility(View.GONE);
                openGlView.setVisibility(View.VISIBLE);
                return;
            }
            renderControls(true);
            setZoomRange();
            if (Preferences.VIDEO_SOURCE_SCREEN.equals(videoSource) && camera_service.hasScreenCapture()) {
                setPreviewSurfaceSecure(true);
                if (openGlView != null) {
                    openGlView.setVisibility(View.INVISIBLE);
                }
                if (screenCaptureOverlay != null) {
                    screenCaptureOverlay.setVisibility(View.VISIBLE);
                    screenCaptureOverlay.bringToFront();
                }
            }
            popupMenuHandler.stopClock();
            popupMenuHandler.toggleText();
        }

        public void onServiceDisconnected(ComponentName className) {
            service_bound = false;
        }
    };

    private void lockScreenOrientation() {
        if (Preferences.VIDEO_SOURCE_DEFAULT.equals(pref.getString(
                Preferences.VIDEO_SOURCE, Preferences.VIDEO_SOURCE_DEFAULT))) {
            unlockScreenOrientation();
            return;
        }
        int orientation;
        switch (CameraHelper.getCameraOrientation(activity)) {
            case 90:
                orientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
                break;
            case 180:
                orientation = ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE;
                break;
            case 270:
                orientation =ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT;
                break;
            default:
                orientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
        }
        Log.d(LOGTAG, "lockScreenOrientation " + orientation);
        activity.setRequestedOrientation(orientation);
    }

    private void unlockScreenOrientation() {
        Log.d(LOGTAG, "unlockScreenOrientation");
        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (camera_service == null && id != R.id.settingsButton) {
            Toast.makeText(activity, R.string.service_wait, Toast.LENGTH_SHORT).show();
            return;
        }
        if (id == R.id.b_start_stop) {
            if (!service_bound) {
                String videoSource = pref.getString(Preferences.VIDEO_SOURCE, Preferences.VIDEO_SOURCE_DEFAULT);
                if (videoSource != null && videoSource.equals(Preferences.VIDEO_SOURCE_SCREEN)) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
                        Toast.makeText(activity, R.string.screen_version, Toast.LENGTH_LONG).show();
                        return;
                    }

                    if (camera_service == null) {
                        Toast.makeText(activity, R.string.service_wait, Toast.LENGTH_LONG).show();
                        return;
                    }

                    if (!camera_service.hasScreenCapture()) {
                        Intent captureIntent = camera_service.createScreenCaptureIntent();
                        if (captureIntent != null) {
                            camera_service.prepareForScreenCapture();
                            awaitingScreenCapturePermission = true;
                            bStartStop.setImageResource(R.drawable.stop);
                            lockScreenOrientation();
                            screenCaptureLauncher.launch(captureIntent);
                        } else {
                            Toast.makeText(activity, R.string.screen_failed, Toast.LENGTH_LONG).show();
                            bStartStop.setImageResource(R.drawable.ic_record);
                            unlockScreenOrientation();
                        }
                        return;
                    } else {
                        // We already have capture permission; set local UI state immediately.
                        setPreviewSurfaceSecure(true);
                        if (openGlView != null) {
                            openGlView.setVisibility(View.INVISIBLE);
                        }
                        if (screenCaptureOverlay != null) {
                            screenCaptureOverlay.setVisibility(View.VISIBLE);
                            screenCaptureOverlay.bringToFront();
                        }
                    }
                }

                activity.bindService(new Intent(activity, Camera2Service.class), mConnection, Context.BIND_IMPORTANT);
                bStartStop.setImageResource(R.drawable.stop);
                lockScreenOrientation();
                if (pref.getBoolean(Preferences.RECORD_VIDEO, Preferences.RECORD_VIDEO_DEFAULT)) {
                    tvRecording.setText(R.string.yes);
                    tvRecording.setTextColor(Color.GREEN);
                }
            } else {
                bStartStop.setImageResource(R.drawable.ic_record);
                camera_service.stopStream(null, null);
                activity.unbindService(mConnection);
                service_bound = false;
                setPreviewSurfaceSecure(false);
                unlockScreenOrientation();
                setStatusState();
                if (screenCaptureOverlay != null) {
                    screenCaptureOverlay.setVisibility(View.GONE);
                }
                // After stopping a screen stream, return to local camera preview.
                String videoSource = pref.getString(Preferences.VIDEO_SOURCE, Preferences.VIDEO_SOURCE_DEFAULT);
                if (videoSource != null && videoSource.equals(Preferences.VIDEO_SOURCE_SCREEN)
                        && openGlView != null && openGlView.getHolder().getSurface().isValid()) {
                    if (camera_service.hasScreenCapture()) {
                        openGlView.setVisibility(View.INVISIBLE);
                        camera_service.stopPreview();
                    } else {
                        openGlView.setVisibility(View.VISIBLE);
                        camera_service.startPreview(openGlView);
                    }
                }
            }
        } else if (id == R.id.switch_camera) {
            zoomSlider.cancelMotion();
            camera_service.switchCamera();
            setZoomRange();
            flashlight.setImageResource(R.drawable.flashlight_off);
        } else if (id == R.id.settingsButton) {
            // Changing settings reconfigures the encoders, which is not possible during a stream
            if (camera_service != null
                    && (camera_service.getStream().isStreaming() || camera_service.getStream().isRecording())) {
                Toast.makeText(activity, R.string.stop_stream_to_change_settings, Toast.LENGTH_SHORT).show();
                return;
            }
            Intent intent = new Intent(activity, SettingsActivity.class);
            startActivity(intent);
        } else if (id == R.id.flashlight) {
            boolean lanternEnabled = camera_service.toggleLantern();

            if (lanternEnabled) flashlight.setImageResource(R.drawable.flashlight_on);
            else flashlight.setImageResource(R.drawable.flashlight_off);

        } else if (id == R.id.pictureButton) {
            if (mode == CaptureMode.PHOTO && !service_bound && !busy) {
                openPhotoCamera();
                return;
            }
            activity.runOnUiThread(() -> whiteOverlay.setVisibility(View.VISIBLE));
            camera_service.take_photo();
        } else if (id == R.id.videoSource) {
            popupMenu.show();
        }
    }

    @Override
    public boolean onMenuItemClick(MenuItem menuItem) {
        return popupMenuHandler.onMenuItemClick(menuItem, flashlight);
    }

    @Override
    public boolean onTouch(View view, MotionEvent motionEvent) {
        int action = motionEvent.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) pinching = false;
        if (zoomSlider.pinch(motionEvent)) pinching = true;
        if (!pinching && action == MotionEvent.ACTION_UP && camera_service != null)
            camera_service.tapToFocus(motionEvent);
        return true;
    }

    @Override
    public void surfaceCreated(@NonNull SurfaceHolder surfaceHolder) {
        Log.d(LOGTAG, "surfaceCreated");
    }

    @Override
    public void surfaceChanged(@NonNull SurfaceHolder surfaceHolder, int format, int width, int height) {
        Log.d(LOGTAG, "surfaceChanged");
        if (camera_service != null && surfaceHolder == openGlView.getHolder() && surfaceHolder.getSurface().isValid()) {
            Log.i(LOGTAG, "surfacechanged starting preview");
            camera_service.startPreview(openGlView);
            setZoomRange();
        }
    }

    @Override
    public void surfaceDestroyed(@NonNull SurfaceHolder surfaceHolder) {
        Log.d(LOGTAG, "surfaceDestroyed");
        if (camera_service != null && openGlView.getHolder() == surfaceHolder) {
            camera_service.stopPreview();
        }
    }

    //Handle screen rotation
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        Log.d(LOGTAG, "onConfig " + newConfig.orientation);

        if (getView() == null) return;
        boolean active = camera_service != null && (camera_service.getStream().isStreaming()
                || camera_service.getStream().isRecording());
        openGlView.getHolder().removeCallback(this);
        if (camera_service != null) camera_service.stopPreview();
        ViewGroup root = (ViewGroup) requireView();
        root.removeAllViews();
        getLayoutInflater().inflate(R.layout.camera2_fragment, root, true);
        getViews();
        if (camera_service == null || camera_service.inPhotoSession()) return;
        if (active) {
            camera_service.followDisplay();
        } else {
            camera_service.prepareEncoders();
            if (popupMenuHandler != null) {
                popupMenuHandler.stopClock();
                popupMenuHandler.toggleText();
            }
        }
        camera_service.startPreview(openGlView);
        setZoomRange();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, @Nullable String s) {
        setStatusState();

        if (Preferences.STREAM_VIDEO.equals(s) || Preferences.RECORD_VIDEO.equals(s)) {
            if (modes != null) selectMode(preferredMode());
        }
        Log.d(LOGTAG, "Got pref " + s);
        if (s != null && s.equals(Preferences.VIDEO_SOURCE)) {
            setZoomRange();
            // If video source is no longer Screen, hide the screen-capture overlay.
            if (screenCaptureOverlay != null) {
                String videoSource = sharedPreferences.getString(Preferences.VIDEO_SOURCE, Preferences.VIDEO_SOURCE_DEFAULT);
                if (videoSource == null || !videoSource.equals(Preferences.VIDEO_SOURCE_SCREEN)) {
                    screenCaptureOverlay.setVisibility(View.GONE);
                    setPreviewSurfaceSecure(false);
                    if (openGlView != null) {
                        openGlView.setVisibility(View.VISIBLE);
                    }
                }
            }
        }
    }

    @Override
    public void onAuthError() {

    }

    @Override
    public void onConnectionStarted(@NonNull String s) {

    }

    @Override
    public void onConnectionSuccess() {

    }

    @Override
    public void onConnectionFailed(@NonNull String s) {

    }

    @Override
    public void onDisconnect() {

    }

    @Override
    public void onAuthSuccess() {

    }
}