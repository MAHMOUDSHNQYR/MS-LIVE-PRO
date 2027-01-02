package io.opentakserver.opentakicu;

import android.media.MediaCodec;
import com.pedro.library.base.recording.RecordController;
import com.pedro.library.base.recording.RecordController.Status;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class V10RecordingTest {
    private static MediaCodec.BufferInfo sample(long pts, boolean key) {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        info.set(0, 4, pts, key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
        return info;
    }

    @Test public void repeatedPausesGateOnlyLocalSamplesAndKeepOneMuxer() throws Exception {
        List<Long> audio = new ArrayList<>(), video = new ArrayList<>();
        List<Status> events = new ArrayList<>();
        int[] starts = {0};
        RecordController output = (RecordController) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{RecordController.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "startRecord": starts[0]++; return null;
                        case "getVideoCodec": return com.pedro.common.VideoCodec.H264;
                        case "getStatus": return Status.RECORDING;
                        case "isRecording": case "isRunning": return true;
                        case "recordVideo": case "recordAudio":
                            ((ByteBuffer) args[0]).position(3);
                            (method.getName().equals("recordAudio") ? audio : video)
                                    .add(((MediaCodec.BufferInfo) args[1]).presentationTimeUs);
                            return null;
                        default: throw new AssertionError(method.getName());
                    }
                });
        PausableMp4 mp4 = new PausableMp4(30, output);
        mp4.startRecord("fixture.mp4", events::add, RecordController.RecordTracks.ALL);
        ByteBuffer bytes = ByteBuffer.allocate(4);
        long t = 0;
        mp4.recordVideo(bytes, sample(0, true));
        mp4.recordAudio(bytes, sample(100, false));
        for (int i = 1; i <= 20; i++) {
            mp4.pauseRecord();
            mp4.pauseRecord();
            assertTrue(mp4.isRunning());
            assertFalse(mp4.isRecording());
            mp4.recordAudio(bytes, sample(t + 23220, false));
            mp4.recordVideo(bytes, sample(t + 33333, true));
            mp4.resumeRecord();
            mp4.resumeRecord();
            t += 3_000_000;
            mp4.recordVideo(bytes, sample(t - 33333, false));
            mp4.recordAudio(bytes, sample(t - 1024, false));
            assertEquals(Status.RESUMED, mp4.getStatus());
            mp4.recordVideo(bytes, sample(t, true));
            mp4.recordAudio(bytes, sample(t - 1, false)); // delayed pre-IDR sample
            MediaCodec.BufferInfo original = sample(t + 100, false);
            mp4.recordAudio(bytes, original);
            mp4.recordAudio(bytes, original); // duplicate timestamp
            assertEquals(t + 100, original.presentationTimeUs);
            assertEquals(0, bytes.position());
            assertEquals(i + 1, audio.size());
            assertEquals(i + 1, video.size());
            assertEquals(33333, video.get(i) - video.get(i-1));
            assertEquals(100, audio.get(i) - video.get(i));
            assertTrue(mp4.isRecording());
        }
        assertEquals(1, starts[0]);
        assertEquals(60, events.size());
        assertEquals(Status.RECORDING, events.get(59));
    }

    @Test public void simultaneousAudioVideoTimebaseSurvivesJitter() {
        Mp4Timeline timeline = new Mp4Timeline(30);
        assertEquals(1, timeline.sample(0, true, true));
        assertEquals(40001, timeline.sample(40000, false, false));
        timeline.pause();
        timeline.resume();
        assertEquals(Mp4Timeline.DROP, timeline.sample(0, true, true));
        assertEquals(40002, timeline.sample(1_000_000, true, true));
        assertEquals(41002, timeline.sample(1_001_000, false, false));
        assertEquals(Mp4Timeline.DROP, timeline.sample(999_999, false, false));
    }

    @Test public void stabilizationModesAreMutuallyExclusive() {
        assertEquals(LensStabilizer.Mode.OPTICAL, LensStabilizer.choose(true, true, true));
        assertEquals(LensStabilizer.Mode.ELECTRONIC, LensStabilizer.choose(true, false, true));
        assertEquals(LensStabilizer.Mode.OFF, LensStabilizer.choose(false, true, true));
        assertEquals(LensStabilizer.Mode.OFF, LensStabilizer.choose(true, false, false));
    }

    @Test public void unflaggedAnnexBKeysDoNotStallResume() {
        ByteBuffer data = ByteBuffer.wrap(new byte[]{99, 0, 0, 0, 1, 0x65});
        assertTrue(PausableMp4.idr(data, 1, 5, com.pedro.common.VideoCodec.H264));
        assertFalse(PausableMp4.idr(data, 1, 4, com.pedro.common.VideoCodec.H264));
        data.put(5, (byte) 0x26);
        assertTrue(PausableMp4.idr(data, 2, 4, com.pedro.common.VideoCodec.H265));
        assertFalse(PausableMp4.idr(data, 2, 4, com.pedro.common.VideoCodec.H264));
        assertEquals(0, data.position());
    }

    @Test public void cinematicPrefIsOptInAndCameraOnly() {
        android.content.SharedPreferences prefs = org.robolectric.RuntimeEnvironment.getApplication()
                .getSharedPreferences("profile", 0);
        assertFalse(CinematicProfile.enabled(prefs));
        prefs.edit().putBoolean("ms_cinematic", true).apply();
        assertTrue(CinematicProfile.enabled(prefs));
        prefs.edit().putString("video_source", "screen").apply();
        assertFalse(CinematicProfile.enabled(prefs));
        prefs.edit().putString("video_source", "camera2").putBoolean("ms_cinematic", false).apply();
        assertFalse(CinematicProfile.enabled(prefs));
    }

    @Test public void boostRequiresSupportedModeAndFrameRate() {
        int boost = android.hardware.camera2.CameraMetadata.CONTROL_AE_MODE_ON_LOW_LIGHT_BOOST_BRIGHTNESS_PRIORITY;
        int[] both = {1, boost};
        assertEquals(boost, CinematicProfile.exposure(both, 35, 30));
        assertEquals(1, CinematicProfile.exposure(both, 34, 30));
        assertEquals(1, CinematicProfile.exposure(both, 35, 60));
        assertEquals(1, CinematicProfile.exposure(new int[]{1}, 35, 30));
        assertEquals(-1, CinematicProfile.exposure(null, 35, 30));
    }

    @Test public void cinematicZoomConvergesBothWaysWithoutOvershoot() {
        float v = 0;
        for (float goal : new float[]{1, .1f, .7f, 0}) {
            for (int i = 0; i < 120; i++) {
                float next = ZoomDial.nextFraction(v, goal, true);
                assertTrue(Math.abs(v - next) <= .01501f);
                assertTrue(next >= Math.min(v, goal) && next <= Math.max(v, goal));
                v = next;
            }
            assertEquals(goal, v, 0);
        }
    }

    @Test public void introFitsLandscapeCanvasWithoutStretching() {
        assertEquals(new android.graphics.RectF(0, 0, 1280, 720), IntroCard.fit(1920, 1080));
        assertEquals(new android.graphics.RectF(160, 0, 1120, 720), IntroCard.fit(1200, 900));
    }
}
