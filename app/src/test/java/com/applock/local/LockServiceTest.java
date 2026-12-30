package com.applock.local;

import static android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME;
import static android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowWindowManagerImpl;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class LockServiceTest {
    private static final String CHAT = "chat";
    private static final String HOME = "home";
    private ServiceController<LockService> controller;
    private LockService service;

    @Before
    public void setUp() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        new PasswordStore(context).setPin("1234".toCharArray(), false);
        new LockedApps(context).set(CHAT, true);
        controller = Robolectric.buildService(LockService.class).create();
        service = controller.get();
        service.onServiceConnected();
        openApp(CHAT);
        assertNotNull(overlay());
    }

    @After
    public void tearDown() {
        controller.destroy();
    }

    @Test
    public void overlayLetsAndroidReportTheWindowsBelowIt() {
        WindowManager.LayoutParams params = (WindowManager.LayoutParams) overlay().getLayoutParams();
        assertTrue((params.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) != 0);
    }

    @Test
    public void closeKeepsTheAppCoveredUntilHomeAppearsAndLocksItAgain() {
        click(R.string.close_lock);
        assertEquals(Collections.singletonList(GLOBAL_ACTION_HOME), actions());
        assertNotNull(overlay());

        openApp(HOME);
        assertFalse(isLocked());
        assertEquals(Collections.singletonList(GLOBAL_ACTION_HOME), actions());

        openApp(CHAT);
        assertTrue(isLocked());
    }

    @Test
    public void backClosesTheLockScreen() {
        overlay().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
        overlay().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
        openApp(HOME);
        assertFalse(isLocked());
    }

    @Test
    public void notificationsOpenOnlyAfterTheAppIsOffScreen() {
        click(R.string.open_notifications);
        assertEquals(Collections.singletonList(GLOBAL_ACTION_HOME), actions());

        openApp(HOME);
        assertFalse(isLocked());
        assertEquals(Arrays.asList(GLOBAL_ACTION_HOME, GLOBAL_ACTION_NOTIFICATIONS), actions());
    }

    @Test
    public void swipingDownFromTheTopOpensNotifications() {
        touch(MotionEvent.ACTION_DOWN, 5);
        touch(MotionEvent.ACTION_MOVE, 200);
        touch(MotionEvent.ACTION_UP, 200);
        openApp(HOME);
        assertEquals(Arrays.asList(GLOBAL_ACTION_HOME, GLOBAL_ACTION_NOTIFICATIONS), actions());
    }

    @Test
    public void closesWithoutALauncherEventOnceTheAppIsGone() {
        click(R.string.close_lock);
        showWindow(HOME);
        waitForFallback();
        assertFalse(isLocked());
        openApp(CHAT);
        assertTrue(isLocked());
    }

    @Test
    public void staysLockedIfTheAppIsStillVisible() {
        click(R.string.open_notifications);
        // The service recycles windows after reading them, so supply a fresh copy as Android does.
        showWindow(CHAT);
        waitForFallback();
        assertTrue(isLocked());

        // The failed request must not open the shade on a later, unrelated trip Home.
        openApp(HOME);
        assertEquals(Collections.singletonList(GLOBAL_ACTION_HOME), actions());
    }

    @Test
    public void screenOffCancelsAPendingExit() {
        click(R.string.open_notifications);
        showWindow(HOME);
        RuntimeEnvironment.getApplication().sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        waitForFallback();
        assertTrue(isLocked());
        assertEquals(Collections.singletonList(GLOBAL_ACTION_HOME), actions());
    }

    private void openApp(String packageName) {
        showWindow(packageName);
        AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        event.setPackageName(packageName);
        Shadows.shadowOf(event).setWindowId(1);
        service.onAccessibilityEvent(event);
    }

    private void showWindow(String packageName) {
        AccessibilityNodeInfo root = AccessibilityNodeInfo.obtain();
        root.setPackageName(packageName);
        AccessibilityWindowInfo window = AccessibilityWindowInfo.obtain();
        Shadows.shadowOf(window).setId(1);
        Shadows.shadowOf(window).setType(AccessibilityWindowInfo.TYPE_APPLICATION);
        Shadows.shadowOf(window).setRoot(root);
        Shadows.shadowOf(service).setWindows(Collections.singletonList(window));
    }

    private View overlay() {
        ShadowWindowManagerImpl windows = Shadow.extract(service.getSystemService(Context.WINDOW_SERVICE));
        List<View> views = windows.getViews();
        return views.isEmpty() ? null : views.get(0);
    }

    private boolean isLocked() {
        return overlay() != null;
    }

    private void click(int label) {
        ArrayList<View> found = new ArrayList<>();
        overlay().findViewsWithText(found, service.getString(label), View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, found.size());
        found.get(0).performClick();
    }

    private void touch(int action, float y) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, 100, y, 0);
        overlay().dispatchTouchEvent(event);
        event.recycle();
    }

    private List<Integer> actions() {
        return Shadows.shadowOf(service).getGlobalActionsPerformed();
    }

    private void waitForFallback() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LockService.EXIT_FALLBACK_MS));
    }
}
