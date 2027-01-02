package io.opentakserver.opentakicu;

import org.junit.Test;
import static org.junit.Assert.*;

public class CameraControlsTest {
    @Test public void sessionModesRespectLiveRecordingPreference() {
        assertEquals(CaptureMode.PHOTO, CaptureMode.preferred(false, false));
        assertEquals(CaptureMode.VIDEO, CaptureMode.preferred(false, true));
        assertEquals(CaptureMode.LIVE, CaptureMode.preferred(true, true));
        assertEquals(CaptureMode.LIVE, CaptureMode.preferred(true, false));
        assertFalse(CaptureMode.PHOTO.records(true));
        assertTrue(CaptureMode.VIDEO.records(false));
        assertTrue(CaptureMode.LIVE.records(true));
        assertFalse(CaptureMode.LIVE.records(false));
    }

    @Test public void zoomIsReversibleAndLimitedToLensRange() {
        ZoomScale s = new ZoomScale(.6f, 30f);
        assertEquals(.6f, s.ratio(-1), .0001);
        assertEquals(30, s.ratio(2), .0001);
        for (int i = 0; i <= 100; i++) {
            float f = i / 100f;
            assertEquals(f, s.fraction(s.ratio(f)), .00001);
        }
    }

    @Test public void fixedLensAndInvalidRangesDoNotDivideByZero() {
        assertEquals(0, new ZoomScale(1, 1).fraction(1), 0);
        assertEquals(1, new ZoomScale(0, Float.NaN).ratio(.5f), 0);
    }

    @Test public void everyRollAngleCoversAllOutputCornersWithoutStretch() {
        float[] m = new float[16];
        for (int degrees = -180; degrees <= 180; degrees++) {
            HorizonTransform t = new HorizonTransform();
            double a = Math.toRadians(degrees);
            t.sample(9.81 * Math.sin(a), 9.81 * Math.cos(a), 1);
            t.write(m);
            double det = m[0] * m[5] - m[1] * m[4];
            assertTrue(det >= .99999);
            assertEquals(0, Math.sin(a) * m[0] + Math.cos(a) * m[1] / HorizonTransform.ASPECT, .00001);
            for (int x : new int[]{-1,1}) for (int y : new int[]{-1,1}) {
                assertTrue(Math.abs((m[5] * x - m[4] * y) / det) <= 1.00001);
                assertTrue(Math.abs((m[0] * y - m[1] * x) / det) <= 1.00001);
            }
        }
    }

    @Test public void rollCrossesTheWrapAndIgnoresUnreliableGravity() {
        HorizonTransform t = new HorizonTransform();
        t.sample(.1, -9.8, 1);
        t.sample(-.1, -9.8, 30_000_001);
        float[] m = new float[16], held = new float[16];
        t.write(m);
        assertTrue(m[0] < -.99);
        t.sample(.01, .01, 60_000_001);
        t.write(held);
        assertArrayEquals(m, held, 0);
    }
}
