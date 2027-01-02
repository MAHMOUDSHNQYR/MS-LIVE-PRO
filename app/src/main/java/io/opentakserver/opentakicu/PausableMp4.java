package io.opentakserver.opentakicu;

import android.media.MediaCodec;
import android.media.MediaFormat;
import com.pedro.common.AudioCodec;
import com.pedro.common.VideoCodec;
import com.pedro.library.base.recording.RecordController;
import com.pedro.library.util.AndroidMuxerRecordController;
import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Keep one AndroidMuxer running. Gate samples BEFORE its asynchronous queue so queued
 * pre-pause frames cannot become part of the next segment. Never mutate transport buffers.
 * The service installs a fresh controller before each encoder start.
 */
final class PausableMp4 implements RecordController {
    private final RecordController output;
    private final Mp4Timeline timeline;
    private Listener listener;

    PausableMp4(int fps) { this(fps, new AndroidMuxerRecordController()); }

    PausableMp4(int fps, RecordController output) {
        this.output = output;
        timeline = new Mp4Timeline(fps);
    }

    @Override public void startRecord(String path, Listener listener, RecordTracks tracks) throws IOException {
        this.listener = listener;
        output.startRecord(path, listener, tracks);
    }

    @Override public void startRecord(FileDescriptor fd, Listener listener, RecordTracks tracks) throws IOException {
        this.listener = listener;
        output.startRecord(fd, listener, tracks);
    }

    @Override public synchronized void pauseRecord() {
        if (getStatus() != Status.RECORDING) return;
        timeline.pause();
        if (listener != null) listener.onStatusChange(Status.PAUSED);
    }

    @Override public synchronized void resumeRecord() {
        if (getStatus() != Status.PAUSED) return;
        timeline.resume();
        if (listener != null) listener.onStatusChange(Status.RESUMED);
    }

    @Override public synchronized Status getStatus() {
        if (!output.isRecording()) return output.getStatus();
        if (timeline.paused()) return Status.PAUSED;
        return timeline.waiting() ? Status.RESUMED : Status.RECORDING;
    }

    // Some encoders omit the sync flag on an Annex B IDR. Inspect the first NAL without
    // changing buffer position. Other codecs still require MediaCodec's sync flag.
    static boolean idr(ByteBuffer data, int offset, int size, VideoCodec codec) {
        if (offset < 0 || size < 4 || offset > data.limit() - size) return false;
        if (data.get(offset) != 0 || data.get(offset + 1) != 0) return false;
        int prefix = data.get(offset + 2) == 1 ? 3 :
                data.get(offset + 2) == 0 && data.get(offset + 3) == 1 ? 4 : 0;
        if (prefix == 0 || prefix >= size) return false;
        int header = data.get(offset + prefix) & 255;
        if (codec == VideoCodec.H264) return (header & 31) == 5;
        int type = (header >> 1) & 63;
        return codec == VideoCodec.H265 && (type == 19 || type == 20);
    }

    private synchronized void submit(ByteBuffer buffer, MediaCodec.BufferInfo info, boolean video) {
        if (!output.isRunning() || info.size <= 0 || (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) return;
        boolean waiting = timeline.waiting();
        boolean key = video && ((info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                || waiting && idr(buffer, info.offset, info.size, getVideoCodec()));
        long pts = timeline.sample(info.presentationTimeUs, video, key);
        if (pts == Mp4Timeline.DROP) return;
        MediaCodec.BufferInfo local = new MediaCodec.BufferInfo();
        local.set(info.offset, info.size, pts, key ? info.flags | MediaCodec.BUFFER_FLAG_KEY_FRAME : info.flags);
        if (video) output.recordVideo(buffer.duplicate(), local);
        else output.recordAudio(buffer.duplicate(), local);
        if (waiting && listener != null) listener.onStatusChange(Status.RECORDING);
    }

    @Override public void recordAudio(ByteBuffer b, MediaCodec.BufferInfo info) { submit(b, info, false); }
    @Override public void recordVideo(ByteBuffer b, MediaCodec.BufferInfo info) { submit(b, info, true); }
    @Override public boolean isRunning() { return output.isRunning(); }
    @Override public boolean isRecording() { return getStatus() == Status.RECORDING; }
    @Override public void stopRecord() { output.stopRecord(); }
    @Override public void setAudioFormat(MediaFormat format) { output.setAudioFormat(format); }
    @Override public void setVideoFormat(MediaFormat format) { output.setVideoFormat(format); }
    @Override public void resetFormats() { output.resetFormats(); }
    @Override public void setRequestKeyFrame(RequestKeyFrame request) { output.setRequestKeyFrame(request); }
    @Override public void setAudioCodec(AudioCodec codec) { output.setAudioCodec(codec); }
    @Override public void setVideoCodec(VideoCodec codec) { output.setVideoCodec(codec); }
    @Override public AudioCodec getAudioCodec() { return output.getAudioCodec(); }
    @Override public VideoCodec getVideoCodec() { return output.getVideoCodec(); }
    @Override public void updateInfo(VideoCodec video, AudioCodec audio) { output.updateInfo(video, audio); }
}
