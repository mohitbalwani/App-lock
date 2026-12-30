# App Lock

An offline Android app for password-protecting selected launchable apps. It has no ads, account, analytics, or internet permission.

## Install and set up

1. Install the APK on an Android 8.0 or newer phone and open App Lock.
2. Set and confirm a four-digit PIN. Keep it somewhere safe: there is no PIN recovery. Clearing App Lock's data removes the PIN and all selections.
3. Select **Enable protection** and enable **App Lock protection** in Android's accessibility settings. The service uses window information to detect the current app; it does not read or store screen content.
4. Return to App Lock, unlock it with the PIN, and select the apps to protect. The PIN is submitted automatically after the fourth digit.
5. On MIUI, allow App Lock to autostart and set its battery use to unrestricted/no restrictions. MIUI settings names may differ by version.
6. Open a selected app and verify that the PIN prompt appears. Try leaving and returning to it and switching the screen off and on.

### Leaving the lock screen

You do not need the PIN to leave a locked app. Select **Close** or press Back to go to the home screen. Select **Notifications**, or swipe down from the top edge, to go to the home screen with the notification shade open. The app stays locked. App Lock goes home first because the shade is translucent and would otherwise reveal the locked app behind it.

When accessibility protection is enabled, App Lock uses a foreground service and an ongoing notification to help it stay available after you leave or swipe away the app. On Android 13 or later, allow notifications to see the status in the notification shade. The notification does not guarantee that the accessibility service is connected: test a selected app after swiping App Lock away. Turning off the accessibility service stops background protection. MIUI can still stop the app despite these settings; if that happens, reopen App Lock and re-enable its accessibility service.

When updating from the earlier password-based version, install the new APK without uninstalling the old app. Enter your existing password once, then set and confirm your new PIN. Your selected apps remain unchanged.

A four-digit PIN is easier to guess than a strong password. App Lock limits guessing by pausing for 30 seconds after five wrong attempts, and keeps PIN verification light so that apps open quickly. After updating from a version with slower verification, the first correct PIN entry still takes a moment; later ones are fast.

Android may also require allowing installation from the app used to open the APK. On some MIUI versions, additional background pop-up permissions may be needed. Check accessibility and battery settings again if protection stops working.

## Protection limits

App Lock uses an accessibility overlay, not encryption or Android's device lock. Android may briefly show the target app before the overlay appears, and behavior varies with the device, multi-window mode, keyboards, and system dialogs. Protection cannot prevent someone from force-stopping or uninstalling App Lock, disabling its accessibility service, or clearing its data. It is not a substitute for a strong device screen lock. Verify it works on your phone before relying on it.

## Build

Use Android Studio with JDK 17, Android SDK Platform 35, and Build Tools 35.0.0. Run `./gradlew :app:assembleDebug :app:testDebugUnitTest`. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Keep the debug signing key used to build it: an APK signed with a different key cannot update it without uninstalling and resetting the app.
