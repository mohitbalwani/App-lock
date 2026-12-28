package com.applock.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Looper;
import android.provider.Settings;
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
import org.robolectric.shadows.ShadowService;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class BackgroundProtectionServiceTest {
    private Context context;
    private ServiceController<BackgroundProtectionService> controller;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        Settings.Secure.putInt(context.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        Settings.Secure.putString(context.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                new ComponentName(context, LockService.class).flattenToString());
    }

    @After
    public void tearDown() {
        if (controller != null) controller.destroy();
    }

    @Test
    public void staysForegroundWhenTaskIsRemoved() throws Exception {
        controller = Robolectric.buildService(BackgroundProtectionService.class).create();
        BackgroundProtectionService service = controller.get();
        assertEquals(Service.START_STICKY, service.onStartCommand(null, 0, 1));
        ShadowService shadow = Shadows.shadowOf(service);
        Notification notification = shadow.getLastForegroundNotification();
        assertNotNull(notification);
        assertTrue((notification.flags & Notification.FLAG_ONGOING_EVENT) != 0);

        service.onTaskRemoved(new Intent());
        assertFalse(shadow.isStoppedBySelf());
        assertFalse(shadow.isForegroundStopped());
        ServiceInfo info = context.getPackageManager().getServiceInfo(
                new ComponentName(context, BackgroundProtectionService.class), 0);
        assertEquals(0, info.flags & ServiceInfo.FLAG_STOP_WITH_TASK);
    }

    @Test
    public void staysRunningWhileEnabledServiceIsTemporarilyDisconnected() {
        controller = Robolectric.buildService(BackgroundProtectionService.class).create();
        BackgroundProtectionService service = controller.get();
        service.onStartCommand(null, 0, 1);
        Settings.Secure.putInt(context.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(Shadows.shadowOf(service).isStoppedBySelf());
        assertEquals(Service.START_STICKY, service.onStartCommand(null, 0, 2));
    }

    @Test
    public void stopsWhenThisServiceIsRemovedButAccessibilityRemainsEnabled() {
        controller = Robolectric.buildService(BackgroundProtectionService.class).create();
        BackgroundProtectionService service = controller.get();
        service.onStartCommand(null, 0, 1);
        Settings.Secure.putString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "another.app/.OtherService");
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void accessibilityConnectionStartsBackgroundServiceOnAndroid11() {
        ServiceController<LockService> lockController = Robolectric.buildService(LockService.class).create();
        try {
            LockService lockService = lockController.get();
            lockService.onServiceConnected();
            Intent started = Shadows.shadowOf(lockService).getNextStartedService();
            assertNotNull(started);
            assertEquals(new ComponentName(context, BackgroundProtectionService.class), started.getComponent());
        } finally {
            lockController.destroy();
        }
    }

    @Test
    public void doesNotStartWithoutConfiguredAccessibilityService() {
        Settings.Secure.putString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "");
        controller = Robolectric.buildService(BackgroundProtectionService.class).create();
        BackgroundProtectionService service = controller.get();
        assertEquals(Service.START_NOT_STICKY, service.onStartCommand(null, 0, 9));
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf());
    }
}
