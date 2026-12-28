package com.applock.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.security.GeneralSecurityException;
import java.util.Arrays;

final class PasswordStore {
    enum Result { MATCH, WRONG, WAIT }

    private static final Object LOCK = new Object();
    private static final int MAX_FAILURES = 5;
    private static final long WAIT_MILLIS = 30_000;
    private final SharedPreferences preferences;

    PasswordStore(Context context) {
        preferences = context.getApplicationContext().getSharedPreferences("lock", Context.MODE_PRIVATE);
    }

    boolean isSet() {
        return preferences.contains("password_hash") || preferences.contains("password_salt");
    }

    void set(char[] password) throws GeneralSecurityException {
        synchronized (LOCK) {
            if (isSet()) {
                throw new IllegalStateException("A password is already set.");
            }
            byte[] salt = PasswordHash.newSalt();
            byte[] hash = PasswordHash.derive(password, salt);
            try {
                boolean saved = preferences.edit()
                        .putString("password_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                        .putString("password_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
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
            boolean matches = PasswordHash.matches(password, Base64.decode(salt, Base64.NO_WRAP),
                    Base64.decode(hash, Base64.NO_WRAP));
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
