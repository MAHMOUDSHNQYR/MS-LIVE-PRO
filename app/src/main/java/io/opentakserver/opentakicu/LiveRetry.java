package io.opentakserver.opentakicu;

/** Called on the main thread. Ignore duplicate failures until the transport starts its next attempt. */
final class LiveRetry {
    private int failures;
    private boolean waiting;

    void connected() { failures = 0; waiting = false; }
    void starting() { waiting = false; }
    long delay(StreamFailure failure) {
        if (failure == StreamFailure.AUTH || failure == StreamFailure.INVALID) return -1;
        if (waiting) return 0;
        waiting = true;
        return 1000L << Math.min(5, failures++);
    }
}
