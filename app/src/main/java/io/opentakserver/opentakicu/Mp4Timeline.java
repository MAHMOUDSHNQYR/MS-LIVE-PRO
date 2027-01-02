package io.opentakserver.opentakicu;

/** Encoder timestamps are microseconds on one clock. Only the local copy is retimed. */
final class Mp4Timeline {
    static final long DROP = -1;
    private final long frameUs;
    private long audio = -1, video = -1, removed, segmentStart = -1;
    private boolean paused, waiting;

    Mp4Timeline(int fps) { frameUs = 1_000_000L / Math.max(1, fps); }

    void pause() { paused = true; }
    void resume() { paused = false; waiting = true; }
    boolean paused() { return paused; }
    boolean waiting() { return waiting; }

    long sample(long pts, boolean picture, boolean key) {
        if (paused || pts < segmentStart) return DROP;
        if (waiting) {
            if (!picture || !key || pts <= video + removed) return DROP;
            // Cut through the actual IDR, including the wait after the button press.
            long next = Math.max(video + frameUs, audio + 1);
            removed = Math.max(removed, pts - next);
            segmentStart = pts;
            waiting = false;
        }
        long adjusted = pts - removed;
        if (adjusted <= (picture ? video : audio)) return DROP;
        if (picture) video = adjusted;
        else audio = adjusted;
        // The underlying muxer treats a zero origin as uninitialized.
        return adjusted + 1;
    }
}
