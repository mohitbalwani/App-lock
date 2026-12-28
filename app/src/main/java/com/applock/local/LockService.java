package com.applock.local;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.os.Build;
import android.util.Log;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.ScrollView;
import android.widget.Toast;
import java.util.List;

public final class LockService extends AccessibilityService {
    private static final String TAG = "AppLockService";
    private final ForegroundTracker tracker = new ForegroundTracker();
    private WindowManager windows;
    private LockedApps lockedApps;
    private ScrollView overlay;
    private boolean receiverRegistered;

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                String current = tracker.current();
                if (tracker.screenOff(current != null && lockedApps.contains(current))
                        == ForegroundTracker.Action.SHOW) {
                    showOverlay(current);
                }
            }
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        lockedApps = new LockedApps(this);
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (!receiverRegistered) {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenReceiver, filter);
            receiverRegistered = true;
        }
        // Android 12+ restricts background starts; MainActivity starts it while visible instead.
        if (Build.VERSION.SDK_INT < 31) BackgroundProtectionService.start(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || event.getPackageName() == null || lockedApps == null
                || !isApplicationWindow(event.getWindowId())) return;
        String packageName = event.getPackageName().toString();
        boolean locked = !packageName.equals(getPackageName())
                && new PasswordStore(this).isSet() && lockedApps.contains(packageName);
        ForegroundTracker.Action action = tracker.onForeground(packageName, locked);
        if (action == ForegroundTracker.Action.SHOW || action == ForegroundTracker.Action.REPLACE) {
            showOverlay(packageName);
        } else if (action == ForegroundTracker.Action.HIDE) {
            hideOverlay();
        }
    }

    private boolean isApplicationWindow(int windowId) {
        List<AccessibilityWindowInfo> visibleWindows = getWindows();
        boolean application = false;
        for (AccessibilityWindowInfo window : visibleWindows) {
            if (window.getId() == windowId
                    && window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) {
                application = true;
            }
            window.recycle();
        }
        return application;
    }

    private void showOverlay(String packageName) {
        hideOverlay();
        ScrollView view = new ScrollView(this) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    performGlobalAction(GLOBAL_ACTION_HOME);
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        view.setFillViewport(true);
        view.addView(new AuthView(this, false, getString(R.string.app_locked), () -> {
            if (tracker.unlock(packageName)) hideOverlay();
        }));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.OPAQUE);
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        try {
            windows.addView(view, params);
            overlay = view;
        } catch (WindowManager.BadTokenException | IllegalArgumentException
                 | IllegalStateException | SecurityException e) {
            tracker.overlayFailed();
            Log.e(TAG, "Could not display the lock screen", e);
            Toast.makeText(this, R.string.overlay_error, Toast.LENGTH_LONG).show();
        }
    }

    private void hideOverlay() {
        if (overlay != null) {
            windows.removeView(overlay);
            overlay = null;
        }
    }

    @Override
    public void onInterrupt() {
        Log.w(TAG, "Accessibility protection was interrupted.");
    }

    @Override
    public void onDestroy() {
        hideOverlay();
        if (receiverRegistered) unregisterReceiver(screenReceiver);
        super.onDestroy();
    }
}
