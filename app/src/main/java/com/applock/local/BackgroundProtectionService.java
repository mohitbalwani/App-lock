package com.applock.local;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

public final class BackgroundProtectionService extends Service {
    private static final String TAG = "AppLockBackground";
    private static final String CHANNEL = "background_protection";
    private static final int NOTIFICATION_ID = 1;
    private ContentObserver settingsObserver;

    static void start(Context context) {
        try {
            context.startForegroundService(new Intent(context, BackgroundProtectionService.class));
        } catch (IllegalStateException | SecurityException e) {
            Log.e(TAG, "Could not start background protection", e);
            Toast.makeText(context, R.string.background_start_error, Toast.LENGTH_LONG).show();
        }
    }

    static boolean isConfigured(Context context) {
        // ACCESSIBILITY_ENABLED can briefly become zero while enabled services reconnect.
        String services = Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (services == null) return false;
        ComponentName expected = new ComponentName(context, LockService.class);
        for (String service : services.split(":")) {
            if (expected.equals(ComponentName.unflattenFromString(service))) return true;
        }
        return false;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL, getString(R.string.background_channel), NotificationManager.IMPORTANCE_LOW));
        settingsObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                if (!isConfigured(BackgroundProtectionService.this)) stopSelf();
            }
        };
        getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
                false, settingsObserver);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!isConfigured(this)) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openApp = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification_lock)
                .setContentTitle(getString(R.string.background_notification_title))
                .setContentText(getString(R.string.background_notification_text))
                .setContentIntent(openApp)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setOngoing(true)
                .build();
        try {
            startForeground(NOTIFICATION_ID, notification);
            return START_STICKY;
        } catch (IllegalStateException | SecurityException e) {
            Log.e(TAG, "Could not promote background protection", e);
            Toast.makeText(this, R.string.background_start_error, Toast.LENGTH_LONG).show();
            stopSelf(startId);
            return START_NOT_STICKY;
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (settingsObserver != null) getContentResolver().unregisterContentObserver(settingsObserver);
        super.onDestroy();
    }
}
