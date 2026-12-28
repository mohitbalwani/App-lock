package com.applock.local;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

final class LockedApps {
    private final SharedPreferences preferences;

    LockedApps(Context context) {
        preferences = context.getApplicationContext().getSharedPreferences("lock", Context.MODE_PRIVATE);
    }

    boolean contains(String packageName) {
        return preferences.getStringSet("apps", Collections.emptySet()).contains(packageName);
    }

    void set(String packageName, boolean locked) {
        Set<String> apps = new HashSet<>(preferences.getStringSet("apps", Collections.emptySet()));
        if (locked) apps.add(packageName);
        else apps.remove(packageName);
        if (!preferences.edit().putStringSet("apps", apps).commit()) {
            throw new IllegalStateException("Could not save the app selection.");
        }
    }
}
