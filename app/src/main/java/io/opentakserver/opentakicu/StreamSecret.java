package io.opentakserver.opentakicu;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import io.opentakserver.opentakicu.contants.Preferences;

/** The wrapping key never leaves this installation's Android Keystore. */
final class StreamSecret {
    private static final String PREFIX = "ms:gcm1:";
    private static final String ALIAS = "ms-live-stream-path";
    private static final String STORE = "AndroidKeyStore";

    private static synchronized SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance("AES", STORE);
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    static String encode(String value) {
        if (value == null || value.isEmpty()) return value;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            return PREFIX + Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":"
                    + Base64.encodeToString(cipher.doFinal(value.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
        } catch (Exception unavailable) {
            return null;
        }
    }

    static String decode(String stored) {
        if (stored == null || !stored.startsWith(PREFIX)) return stored;
        try {
            String[] parts = stored.substring(PREFIX.length()).split(":", 2);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], 0)));
            return new String(cipher.doFinal(Base64.decode(parts[1], 0)), StandardCharsets.UTF_8);
        } catch (Exception unavailable) {
            return "";
        }
    }

    static boolean migrate(SharedPreferences prefs) {
        String old = prefs.getString(Preferences.STREAM_PATH, null);
        if (old == null || old.isEmpty() || old.startsWith(PREFIX)) return true;
        String encrypted = encode(old);
        if (encrypted == null) return false;
        prefs.edit().putString(Preferences.STREAM_PATH, encrypted).apply();
        return true;
    }
}
