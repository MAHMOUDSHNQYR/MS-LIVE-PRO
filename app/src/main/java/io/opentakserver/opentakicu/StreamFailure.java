package io.opentakserver.opentakicu;

import java.util.Locale;

/** The transport may include credentials in its free-form reason. Never display that text. */
enum StreamFailure {
    AUTH, NETWORK, CONNECTION, INVALID;

    enum Action { IGNORE, STOP_NETWORK, STOP_SESSION }

    static Action action(boolean sameSource, boolean streaming, boolean recording) {
        if (!sameSource || !streaming) return Action.IGNORE;
        return recording ? Action.STOP_NETWORK : Action.STOP_SESSION;
    }

    static StreamFailure classify(String reason) {
        String message = reason.toLowerCase(Locale.ROOT);
        if (message.contains("malformed") || message.contains("invalid endpoint")) return INVALID;
        if (message.contains("unauthorized") || message.contains("authentication")
                || message.contains("forbidden") || message.contains("badname")) return AUTH;
        if (message.contains("timed out") || message.contains("timeout")
                || message.contains("unreachable") || message.contains("unknownhost")) return NETWORK;
        return CONNECTION;
    }
}
