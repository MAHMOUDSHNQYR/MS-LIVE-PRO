package io.opentakserver.opentakicu;

import org.junit.Test;
import static org.junit.Assert.*;

public class LiveSessionTest {
    @Test public void outageBacksOffWithoutEndingLocalCapture() {
        LiveRetry retry = new LiveRetry();
        for (long delay : new long[]{1000,2000,4000,8000,16000,32000,32000}) {
            assertEquals(delay, retry.delay(StreamFailure.NETWORK));
            assertEquals(0, retry.delay(StreamFailure.CONNECTION));
            retry.starting();
        }
        retry.connected();
        assertEquals(1000, retry.delay(StreamFailure.NETWORK));
        assertEquals(-1, retry.delay(StreamFailure.AUTH));
        assertEquals(StreamFailure.Action.IGNORE, StreamFailure.action(true, false, true));
    }

    @Test public void pcmUnchangedAndBothPolaritiesMeasured() {
        PeakMeter meter = new PeakMeter();
        byte[] input = {0, 0, -1, 127, 0, -128};
        byte[] copy = input.clone();
        assertSame(input, meter.process(input));
        assertArrayEquals(copy, input);
        meter.process(new byte[]{1, 0});
        assertEquals(32768, meter.read());
        assertEquals(-1, meter.read());
        meter.process(new byte[]{-1, 127});
        assertEquals(32767, meter.read());
    }

    @Test public void rollFollowsGravityAcrossWrapAndHoldsWhenFlat() {
        Horizon h = new Horizon();
        h.sample(9, 0);
        assertEquals(0, h.angle(), .01);
        for (int deg = 0; deg <= 360; deg += 15) {
            double r = Math.toRadians(deg);
            for (int i = 0; i < 30; i++) h.sample((float)Math.cos(r)*9, (float)-Math.sin(r)*9);
            assertEquals(1, Math.cos(Math.toRadians(h.angle() - deg)), .0001);
            float last = h.angle();
            h.sample(0, 0);
            assertEquals(last, h.angle(), 0);
            assertTrue(Horizon.crop(deg) >= 1);
        }
        assertEquals(16f/9, Horizon.crop(90), .001);
        assertEquals(1, Horizon.crop(180), .001);
    }

    @Test public void malformedCiphertextNeverUsedAsStreamKey() {
        assertEquals("", StreamSecret.decode("ms:gcm1:bad"));
        assertEquals("legacy", StreamSecret.decode("legacy"));
    }
}
