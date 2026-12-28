package com.applock.local;

import android.content.Context;
import android.content.SharedPreferences;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;

final class PasswordStore {
    enum Result { MATCH, WRONG, WAIT }

    private static final Object LOCK = new Object();
    private static final int MAX_FAILURES = 5;
    private static final long WAIT_MILLIS = 30_000;
    private final SharedPreferences preferences;

    PasswordStore(Context context) {
        this(context.getApplicationContext().getSharedPreferences("lock", Context.MODE_PRIVATE));
    }

    PasswordStore(SharedPreferences preferences) {
        this.preferences = preferences;
    }

    boolean isSet() {
        return preferences.contains("password_hash") || preferences.contains("password_salt")
                || preferences.contains("numeric_pin");
    }

    boolean isPin() {
        return preferences.getBoolean("numeric_pin", false);
    }

    void setPin(char[] pin, boolean migrating) throws GeneralSecurityException {
        synchronized (LOCK) {
            if (!PinEntry.isValidPin(pin)) {
                throw new IllegalArgumentException("The PIN must contain exactly four digits.");
            }
            if (migrating ? !isSet() || isPin() : isSet()) {
                throw new IllegalStateException("Credential state changed.");
            }
            byte[] salt = PasswordHash.newSalt();
            byte[] hash = PasswordHash.derive(pin, salt);
            try {
                boolean saved = preferences.edit()
                        .putString("password_salt", Base64.getEncoder().encodeToString(salt))
                        .putString("password_hash", Base64.getEncoder().encodeToString(hash))
                        .putBoolean("numeric_pin", true)
                        .remove("failures")
                        .remove("wait_until")
                        .commit();
                if (!saved) throw new IllegalStateException("Could not save the password.");
            } finally {
                Arrays.fill(hash, (byte) 0);
            }
        }
    }

    Result verify(char[] password) throws GeneralSecurityException {
        synchronized (LOCK) {
            long now = System.currentTimeMillis();
            if (now < preferences.getLong("wait_until", 0)) return Result.WAIT;
            String salt = preferences.getString("password_salt", null);
            String hash = preferences.getString("password_hash", null);
            if (salt == null || hash == null) throw new IllegalStateException("Password is not set.");
            boolean matches = PasswordHash.matches(password, Base64.getDecoder().decode(salt),
                    Base64.getDecoder().decode(hash));
            if (matches && !preferences.contains("failures") && !preferences.contains("wait_until")) {
                return Result.MATCH;
            }
            SharedPreferences.Editor edit = preferences.edit();
            if (matches) {
                edit.remove("failures").remove("wait_until");
            } else {
                int failures = preferences.getInt("failures", 0) + 1;
                if (failures >= MAX_FAILURES) {
                    edit.putInt("failures", 0).putLong("wait_until", now + WAIT_MILLIS);
                } else {
                    edit.putInt("failures", failures);
                }
            }
            if (!edit.commit()) throw new IllegalStateException("Could not save login state.");
            return matches ? Result.MATCH : Result.WRONG;
        }
    }
}
