package io.opentakserver.opentakicu;

import org.junit.Test;
import static org.junit.Assert.*;

public class CameraTimingTest {
    @Test public void waitsForMuxerAndExcludesMultiplePauses() {
        RecordingClock clock = new RecordingClock();
        clock.pause(10);
        assertFalse(clock.paused());
        assertEquals(0, clock.elapsed(99));
        clock.recording(100);
        clock.recording(200);
        clock.pause(1100);
        assertTrue(clock.paused());
        assertEquals(1000, clock.elapsed(6000));
        clock.resuming();
        assertFalse(clock.running());
        assertEquals(1000, clock.elapsed(6099));
        clock.recording(6100);
        clock.pause(7100);
        clock.recording(9000);
        assertFalse(clock.paused());
        assertEquals(2500, clock.elapsed(9500));
    }

    @Test public void tickerCrossesLeftToRightThenHidesForFiveSeconds() {
        // 1800 pixels at 90 pixels per second.
        assertEquals(-800, TickerMotion.left(1000, 800, 0), .01);
        assertEquals(100, TickerMotion.left(1000, 800, 10000), .01);
        assertTrue(TickerMotion.left(1000, 800, 19999) > 999);
        assertTrue(Float.isNaN(TickerMotion.left(1000, 800, 20000)));
        assertTrue(Float.isNaN(TickerMotion.left(1000, 800, 24999)));
        assertEquals(-800, TickerMotion.left(1000, 800, 25000), .01);
    }
}
