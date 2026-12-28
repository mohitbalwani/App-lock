package com.applock.local;

import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String TAG = "AppLockActivity";
    private static final int REQUEST_NOTIFICATIONS = 1;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean authenticated;
    private boolean active;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        active = true;
        if (!authenticated) showAuth();
        else showHome();
    }

    @Override
    protected void onStop() {
        super.onStop();
        active = false;
        authenticated = false;
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void showAuth() {
        boolean setup = !new PasswordStore(this).isSet();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(new AuthView(this, setup,
                getString(setup ? R.string.set_pin_title : R.string.unlock_settings), () -> {
            if (!active) return;
            authenticated = true;
            showHome();
        }));
        setScreenContent(scroll);
    }

    private void showHome() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, 0);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        root.addView(title);

        boolean enabled = isServiceEnabled();
        TextView status = new TextView(this);
        status.setText(enabled ? R.string.service_enabled : R.string.service_disabled);
        status.setTextSize(16);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.setMargins(0, dp(12), 0, dp(8));
        root.addView(status, statusParams);

        if (!enabled) {
            Button settings = new Button(this);
            settings.setText(R.string.enable_protection);
            settings.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            root.addView(settings, new LinearLayout.LayoutParams(-1, -2));
        }

        TextView note = new TextView(this);
        note.setText(R.string.miui_note);
        note.setTextSize(14);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(-1, -2);
        noteParams.setMargins(0, dp(8), 0, dp(12));
        root.addView(note, noteParams);

        TextView appsTitle = new TextView(this);
        appsTitle.setText(R.string.apps);
        appsTitle.setTextSize(18);
        appsTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        root.addView(appsTitle);

        ListView list = new ListView(this);
        TextView empty = new TextView(this);
        empty.setText(R.string.loading_apps);
        empty.setGravity(Gravity.CENTER);
        root.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setEmptyView(empty);
        setScreenContent(root);
        if (enabled) {
            BackgroundProtectionService.start(this);
            requestNotificationPermission();
        }
        worker.execute(() -> {
            try {
                List<AppEntry> apps = findApps();
                runOnUiThread(() -> {
                    if (!authenticated || isFinishing() || isDestroyed()) return;
                    empty.setText(R.string.no_apps);
                    list.setAdapter(new AppsAdapter(apps));
                });
            } catch (SecurityException e) {
                Log.e(TAG, "Could not list apps", e);
                runOnUiThread(() -> empty.setText(R.string.apps_error));
            }
        });
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        android.content.SharedPreferences settings = getSharedPreferences("background_settings", MODE_PRIVATE);
        if (settings.getBoolean("notification_requested", false)) return;
        if (!settings.edit().putBoolean("notification_requested", true).commit()) {
            Log.e(TAG, "Could not save notification permission state");
            Toast.makeText(this, R.string.background_start_error, Toast.LENGTH_LONG).show();
            return;
        }
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_NOTIFICATIONS && grantResults.length > 0
                && grantResults[0] != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, R.string.notification_permission_denied, Toast.LENGTH_LONG).show();
        }
    }

    private void setScreenContent(View view) {
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            int left = view.getPaddingLeft();
            int top = view.getPaddingTop();
            int right = view.getPaddingRight();
            int bottom = view.getPaddingBottom();
            view.setOnApplyWindowInsetsListener((v, insets) -> {
                v.setPadding(left + insets.getSystemWindowInsetLeft(),
                        top + insets.getSystemWindowInsetTop(),
                        right + insets.getSystemWindowInsetRight(),
                        bottom + insets.getSystemWindowInsetBottom());
                return insets;
            });
        }
        setContentView(view);
    }

    private boolean isServiceEnabled() {
        AccessibilityManager manager = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        for (AccessibilityServiceInfo info : manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (info.getResolveInfo().serviceInfo.packageName.equals(getPackageName())
                    && info.getResolveInfo().serviceInfo.name.equals(LockService.class.getName())) {
                return true;
            }
        }
        return false;
    }

    private List<AppEntry> findApps() {
        PackageManager manager = getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<AppEntry> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo resolve : manager.queryIntentActivities(launcher, 0)) {
            ApplicationInfo info = resolve.activityInfo.applicationInfo;
            if (info.packageName.equals(getPackageName()) || !seen.add(info.packageName)) continue;
            result.add(new AppEntry(info, manager.getApplicationLabel(info).toString()));
        }
        result.sort(Comparator.comparing(entry -> entry.label, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    private static final class AppEntry {
        final ApplicationInfo info;
        final String label;

        AppEntry(ApplicationInfo info, String label) {
            this.info = info;
            this.label = label;
        }
    }

    private final class AppsAdapter extends BaseAdapter {
        private final List<AppEntry> apps;
        private final LockedApps selections = new LockedApps(MainActivity.this);

        AppsAdapter(List<AppEntry> apps) {
            this.apps = apps;
        }

        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int position) { return apps.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            LinearLayout row;
            if (recycled == null) {
                row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(64));
                ImageView icon = new ImageView(MainActivity.this);
                row.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));
                TextView label = new TextView(MainActivity.this);
                label.setTextSize(16);
                LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
                labelParams.setMargins(dp(16), 0, dp(8), 0);
                row.addView(label, labelParams);
                row.addView(new Switch(MainActivity.this));
            } else {
                row = (LinearLayout) recycled;
            }
            AppEntry entry = apps.get(position);
            ImageView icon = (ImageView) row.getChildAt(0);
            TextView label = (TextView) row.getChildAt(1);
            Switch toggle = (Switch) row.getChildAt(2);
            icon.setImageDrawable(entry.info.loadIcon(getPackageManager()));
            label.setText(entry.label);
            toggle.setContentDescription(getString(R.string.lock_app, entry.label));
            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(selections.contains(entry.info.packageName));
            toggle.setOnCheckedChangeListener((button, checked) -> {
                try {
                    selections.set(entry.info.packageName, checked);
                } catch (IllegalStateException e) {
                    button.setOnCheckedChangeListener(null);
                    button.setChecked(!checked);
                    Toast.makeText(MainActivity.this, R.string.selection_error, Toast.LENGTH_LONG).show();
                    notifyDataSetChanged();
                }
            });
            row.setOnClickListener(v -> toggle.performClick());
            return row;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
