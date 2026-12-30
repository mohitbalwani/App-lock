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
            SharedPreferences.Editor edit = preferences.edit()
                    .putBoolean("numeric_pin", true)
                    .remove("failures")
                    .remove("wait_until");
            putPinHash(edit, pin);
            if (!edit.commit()) throw new IllegalStateException("Could not save the password.");
        }
    }

    /** Adds the salt, hash and cost to one edit, so they are always saved together. */
    private static void putPinHash(SharedPreferences.Editor edit, char[] pin)
            throws GeneralSecurityException {
        byte[] salt = PasswordHash.newSalt();
        byte[] hash = PasswordHash.derive(pin, salt, PasswordHash.PIN_ITERATIONS);
        try {
            edit.putString("password_salt", Base64.getEncoder().encodeToString(salt))
                    .putString("password_hash", Base64.getEncoder().encodeToString(hash))
                    .putInt("hash_iterations", PasswordHash.PIN_ITERATIONS);
        } finally {
            Arrays.fill(hash, (byte) 0);
        }
    }

    Result verify(char[] password) throws GeneralSecurityException {
        synchronized (LOCK) {
            long now = System.currentTimeMillis();
            if (now < preferences.getLong("wait_until", 0)) return Result.WAIT;
            String salt = preferences.getString("password_salt", null);
            String hash = preferences.getString("password_hash", null);
            if (salt == null || hash == null) throw new IllegalStateException("Password is not set.");
            int iterations = preferences.getInt("hash_iterations", PasswordHash.LEGACY_ITERATIONS);
            boolean matches = PasswordHash.matches(password, Base64.getDecoder().decode(salt),
                    iterations, Base64.getDecoder().decode(hash));
            // Rehash-on-login pattern: the PIN is only known here, so an older, slow PIN hash is
            // replaced now without asking for a new PIN. Text passwords keep their stronger hash.
            boolean upgrade = matches && isPin() && iterations != PasswordHash.PIN_ITERATIONS;
            boolean clearFailures = matches
                    && (preferences.contains("failures") || preferences.contains("wait_until"));
            if (matches && !upgrade && !clearFailures) return Result.MATCH;
            SharedPreferences.Editor edit = preferences.edit();
            if (matches) {
                edit.remove("failures").remove("wait_until");
                if (upgrade) putPinHash(edit, password);
            } else {
                int failures = preferences.getInt("failures", 0) + 1;
                if (failures >= MAX_FAILURES) {
                    edit.putInt("failures", 0).putLong("wait_until", now + WAIT_MILLIS);
                } else {
                    edit.putInt("failures", failures);
                }
            }
            // The upgrade is only an optimization, so failing to save it must not block a correct PIN.
            if (!edit.commit() && (!matches || clearFailures)) {
                throw new IllegalStateException("Could not save login state.");
            }
            return matches ? Result.MATCH : Result.WRONG;
        }
    }
}
