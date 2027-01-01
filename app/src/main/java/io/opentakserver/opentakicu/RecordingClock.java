package io.opentakserver.opentakicu;

/** Uses monotonic milliseconds. Resume waits for the muxer's first keyframe. */
final class RecordingClock {
    private long elapsed;
    private long since = -1;
    private boolean paused;

    synchronized void recording(long now) {
        if (since < 0) since = now;
        paused = false;
    }

    synchronized void pause(long now) {
        if (since < 0) return;
        elapsed += now - since;
        since = -1;
        paused = true;
    }

    synchronized void resuming() { paused = false; }
    synchronized boolean paused() { return paused; }
    synchronized boolean running() { return since >= 0; }
    synchronized long elapsed(long now) {
        return elapsed + (since < 0 ? 0 : now - since);
    }
}
