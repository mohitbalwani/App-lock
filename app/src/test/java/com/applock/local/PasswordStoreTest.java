package com.applock.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

public class PasswordStoreTest {
    @Test
    public void migratesVerifiedLegacyPasswordWithoutLosingSelectedApps() throws Exception {
        MemoryPreferences preferences = new MemoryPreferences();
        byte[] salt = PasswordHash.newSalt();
        char[] original = "legacy password".toCharArray();
        preferences.edit()
                .putString("password_salt", Base64.getEncoder().encodeToString(salt))
                .putString("password_hash", Base64.getEncoder().encodeToString(PasswordHash.derive(original, salt)))
                .putStringSet("apps", Collections.singleton("com.example.app"))
                .commit();
        PasswordStore store = new PasswordStore(preferences);

        assertTrue(store.isSet());
        assertFalse(store.isPin());
        assertEquals(PasswordStore.Result.MATCH, store.verify(original));
        store.setPin("0123".toCharArray(), true);

        assertTrue(store.isPin());
        assertEquals(PasswordStore.Result.MATCH, store.verify("0123".toCharArray()));
        assertEquals(PasswordStore.Result.WRONG, store.verify(original));
        assertEquals(Collections.singleton("com.example.app"), preferences.getStringSet("apps", null));
        assertThrows(IllegalStateException.class, () -> store.setPin("9876".toCharArray(), true));
    }

    @Test
    public void rejectsInvalidPinsAndProtectsExistingCredentials() throws Exception {
        PasswordStore store = new PasswordStore(new MemoryPreferences());
        assertThrows(IllegalArgumentException.class, () -> store.setPin("12a4".toCharArray(), false));
        assertThrows(IllegalArgumentException.class, () -> store.setPin("123".toCharArray(), false));
        assertFalse(store.isSet());
        store.setPin("1234".toCharArray(), false);
        assertThrows(IllegalStateException.class, () -> store.setPin("5678".toCharArray(), false));
        assertEquals(PasswordStore.Result.MATCH, store.verify("1234".toCharArray()));
    }

    @Test
    public void repeatedWrongPinsTriggerLockout() throws Exception {
        PasswordStore store = new PasswordStore(new MemoryPreferences());
        store.setPin("1234".toCharArray(), false);
        for (int i = 0; i < 5; i++) {
            assertEquals(PasswordStore.Result.WRONG, store.verify("0000".toCharArray()));
        }
        assertEquals(PasswordStore.Result.WAIT, store.verify("1234".toCharArray()));
    }

    @Test
    public void successfulPinClearsPreviousFailedAttempts() throws Exception {
        PasswordStore store = new PasswordStore(new MemoryPreferences());
        store.setPin("1234".toCharArray(), false);
        for (int i = 0; i < 4; i++) {
            assertEquals(PasswordStore.Result.WRONG, store.verify("0000".toCharArray()));
        }
        assertEquals(PasswordStore.Result.MATCH, store.verify("1234".toCharArray()));
        assertEquals(PasswordStore.Result.WRONG, store.verify("0000".toCharArray()));
        assertEquals(PasswordStore.Result.MATCH, store.verify("1234".toCharArray()));
    }

    private static final class MemoryPreferences implements SharedPreferences {
        private final Map<String, Object> values = new HashMap<>();

        @Override public Map<String, ?> getAll() { return new HashMap<>(values); }
        @Override public String getString(String key, String fallback) {
            return (String) values.getOrDefault(key, fallback);
        }
        @Override public Set<String> getStringSet(String key, Set<String> fallback) {
            Object value = values.get(key);
            if (value == null) return fallback;
            Set<String> result = new HashSet<>();
            for (Object element : (Set<?>) value) result.add((String) element);
            return result;
        }
        @Override public int getInt(String key, int fallback) {
            return (Integer) values.getOrDefault(key, fallback);
        }
        @Override public long getLong(String key, long fallback) {
            return (Long) values.getOrDefault(key, fallback);
        }
        @Override public float getFloat(String key, float fallback) {
            return (Float) values.getOrDefault(key, fallback);
        }
        @Override public boolean getBoolean(String key, boolean fallback) {
            return (Boolean) values.getOrDefault(key, fallback);
        }
        @Override public boolean contains(String key) { return values.containsKey(key); }
        @Override public Editor edit() { return new MemoryEditor(); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {}

        private final class MemoryEditor implements Editor {
            private final Map<String, Object> updates = new HashMap<>();
            private final Set<String> removals = new HashSet<>();
            private boolean clear;

            @Override public Editor putString(String key, String value) { updates.put(key, value); return this; }
            @Override public Editor putStringSet(String key, Set<String> value) {
                updates.put(key, new HashSet<>(value));
                return this;
            }
            @Override public Editor putInt(String key, int value) { updates.put(key, value); return this; }
            @Override public Editor putLong(String key, long value) { updates.put(key, value); return this; }
            @Override public Editor putFloat(String key, float value) { updates.put(key, value); return this; }
            @Override public Editor putBoolean(String key, boolean value) { updates.put(key, value); return this; }
            @Override public Editor remove(String key) { removals.add(key); return this; }
            @Override public Editor clear() { clear = true; return this; }
            @Override public boolean commit() {
                if (clear) values.clear();
                for (String key : removals) values.remove(key);
                values.putAll(updates);
                return true;
            }
            @Override public void apply() { commit(); }
        }
    }
}
