package io.opentakserver.opentakicu;

/** Per-session choices. Never overwrite saved streaming or simultaneous recording settings. */
enum CaptureMode {
    PHOTO, VIDEO, LIVE;

    static CaptureMode preferred(boolean stream, boolean record) {
        return stream ? LIVE : record ? VIDEO : PHOTO;
    }

    boolean records(boolean saveLive) {
        return this == VIDEO || (this == LIVE && saveLive);
    }
}
