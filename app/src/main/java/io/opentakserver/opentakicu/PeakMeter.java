package io.opentakserver.opentakicu;

import com.pedro.encoder.input.audio.CustomAudioEffect;

/** Read-only signed PCM16 LE peak hold, shared between microphone and UI. */
final class PeakMeter extends CustomAudioEffect {
    private final java.util.concurrent.atomic.AtomicInteger peak = new java.util.concurrent.atomic.AtomicInteger(-1);

    @Override public byte[] process(byte[] pcm) {
        int max = 0;
        for (int i = 1; i < pcm.length; i += 2) {
            int sample = (pcm[i] << 8) | (pcm[i - 1] & 255);
            max = Math.max(max, Math.abs(sample));
        }
        int previous;
        do {
            previous = peak.get();
        } while (previous < max && !peak.compareAndSet(previous, max));
        return pcm;
    }

    int read() { return peak.getAndSet(-1); }
}
