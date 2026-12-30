package com.applock.local;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;
import java.util.List;

public final class LockService extends AccessibilityService {
    private static final String TAG = "AppLockService";
    // Longer than a normal Home transition: this only runs when the launcher sends no event.
    static final long EXIT_FALLBACK_MS = 1000;
    private final ForegroundTracker tracker = new ForegroundTracker();
    private WindowManager windows;
    private LockedApps lockedApps;
    private LockScreenView overlay;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable exitFallback = this::finishExitWithoutEvent;
    private boolean openNotificationsAfterExit;
    private boolean receiverRegistered;

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                cancelExit();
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
            finishExit();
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
        LockScreenView view = new LockScreenView(this, () -> {
            if (tracker.unlock(packageName)) hideOverlay();
        }, new LockScreenView.Listener() {
            @Override
            public void onClose() {
                leaveLockedApp(false);
            }

            @Override
            public void onOpenNotifications() {
                leaveLockedApp(true);
            }
        });
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                // A touch-modal overlay makes Android omit the windows below it from getWindows(),
                // so leaving the app would go unnoticed and the lock would stay on screen.
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_SECURE,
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

    /**
     * Leaves the lock without a PIN. The overlay stays up until the app is off screen, so its
     * content is never revealed. Notifications also go through Home: the shade is translucent and
     * is drawn below accessibility overlays, so opening it in place would expose the locked app.
     * TODO: Return to the locked app when the shade closes, if Android gains an overlay type that
     * covers apps but not the shade without the extra "display over other apps" permission.
     */
    private void leaveLockedApp(boolean openNotifications) {
        cancelExit();
        if (!performGlobalAction(GLOBAL_ACTION_HOME)) {
            Log.w(TAG, "Could not go Home; keeping the lock screen");
            return;
        }
        openNotificationsAfterExit = openNotifications;
        handler.postDelayed(exitFallback, EXIT_FALLBACK_MS);
    }

    /** Some launchers send no window event, so check directly instead of leaving the lock stuck. */
    private void finishExitWithoutEvent() {
        if (isAppVisible(tracker.current())) {
            Log.w(TAG, "Locked app is still visible; keeping the lock screen");
            cancelExit();
            return;
        }
        tracker.dismiss();
        finishExit();
    }

    private void finishExit() {
        boolean openNotifications = openNotificationsAfterExit;
        hideOverlay();
        if (openNotifications && !performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)) {
            Log.w(TAG, "Could not open notifications");
        }
    }

    private void cancelExit() {
        handler.removeCallbacks(exitFallback);
        openNotificationsAfterExit = false;
    }

    private boolean isAppVisible(String packageName) {
        boolean visible = false;
        for (AccessibilityWindowInfo window : getWindows()) {
            if (!visible && window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) {
                AccessibilityNodeInfo root = window.getRoot();
                if (root != null) {
                    visible = root.getPackageName() != null
                            && root.getPackageName().toString().equals(packageName);
                    root.recycle();
                }
            }
            window.recycle();
        }
        return visible;
    }

    private void hideOverlay() {
        // Any change to the overlay ends a pending exit, so a stale one cannot remove a newer lock.
        cancelExit();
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
