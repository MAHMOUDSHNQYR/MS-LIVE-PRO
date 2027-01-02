package io.opentakserver.opentakicu;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.Toast;
import androidx.preference.EditTextPreference;

public final class StreamPathPreference extends EditTextPreference {
    public StreamPathPreference(Context context, AttributeSet attrs) { super(context, attrs); }

    @Override protected String getPersistedString(String fallback) {
        return StreamSecret.decode(super.getPersistedString(fallback));
    }

    @Override protected boolean persistString(String value) {
        if (java.util.Objects.equals(value, getPersistedString(null))) return true;
        String encrypted = StreamSecret.encode(value);
        if (value != null && encrypted == null) {
            Toast.makeText(getContext(), R.string.ms_secret_failed, Toast.LENGTH_LONG).show();
            return false;
        }
        return super.persistString(encrypted);
    }
}
