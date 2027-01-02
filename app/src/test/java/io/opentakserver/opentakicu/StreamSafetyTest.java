package io.opentakserver.opentakicu;

import org.junit.Test;
import static org.junit.Assert.*;

public class StreamSafetyTest {
    @Test public void serverErrorsNeverBecomePublicMessages() {
        assertEquals(StreamFailure.AUTH, StreamFailure.classify("onStatus: NetStream.Publish.BadName"));
        assertEquals(StreamFailure.NETWORK, StreamFailure.classify("Socket timed out"));
        assertEquals(StreamFailure.CONNECTION, StreamFailure.classify("rtmps://example.org/live/private-key"));
    }

    @Test public void pastedPublishingLinksDoNotReachSummaries() {
        assertEquals("live.example.org", StreamUrlUtils.publicHost("live.example.org"));
        assertEquals("[::1]", StreamUrlUtils.publicHost("[::1]"));
        for (String address : new String[]{"rtmps://example.org/live/token","example.org?token=123",
                "example.org/token","user:password@example.org"}) {
            assertEquals("••••", StreamUrlUtils.publicHost(address));
        }
    }

    @Test public void actualSensorRatiosAreReduced() {
        assertEquals(1000, LensReport.gcd(4000,3000));
        assertEquals(120, LensReport.gcd(1920,1080));
    }

    @Test public void disconnectPreservesLocalMuxerAndIgnoresStaleCallbacks() {
        assertEquals(StreamFailure.Action.STOP_NETWORK, StreamFailure.action(true, true, true));
        assertEquals(StreamFailure.Action.STOP_SESSION, StreamFailure.action(true, true, false));
        assertEquals(StreamFailure.Action.IGNORE, StreamFailure.action(true, false, true));
        assertEquals(StreamFailure.Action.IGNORE, StreamFailure.action(false, true, true));
    }

    @Test public void equivalentFieldOfViewDoesNotImplyIndependentLenses() {
        double reference = 5.56 / 8.257;
        assertEquals(R.string.lens_standard, PhotoLens.role((5.56 / 8.257) / reference));
        assertEquals(R.string.lens_wide, PhotoLens.role((2.31 / 5.013) / reference));
        assertEquals(R.string.lens_tele, PhotoLens.role((12.19 / 5.242) / reference));
        assertEquals(0, PhotoLens.role(Double.NaN));
    }
}
