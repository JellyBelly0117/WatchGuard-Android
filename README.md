
# WatchGuard

WatchGuard is an Android companion app designed to help manage Bluetooth reminders and monitor notifications.

## Current Features

- Scheduled Bluetooth reminders at 12 AM, 4 AM, 8 AM, 12 PM, 4 PM and 8 PM.
- Each scheduled sync window lasts 10 minutes.
- OTP notification detection using notification text.
- Bluetooth ON/OFF reminders based on active sync windows and detected OTP notifications.
- Notification count and possible OTP count displayed in the dashboard.
- Emergency stop to disable scheduled reminders.
- Notification monitoring through Android Notification Access.

## Important Behaviour

Since v0.5 WatchGuard switches Bluetooth itself (targetSdk 31, sideload only).

Android and device manufacturers restrict applications from silently changing Bluetooth state. WatchGuard instead provides notifications that open Android Bluetooth settings so the user can make the change.

OTP detection is based on notification text and may not identify every OTP notification.

Notification Access and notification permission must be granted for the corresponding features to work.

Exact alarm permission may be required for precise scheduled reminders. If unavailable, Android may deliver reminders later than scheduled.

## Not Yet Implemented

- Automatic Bluetooth switching.
- Xiaomi Watch alerts for notification accumulation.
- Sleep detection.
- Mi Fitness integration.
- Finance and spending analysis.

These features must be developed and tested separately.

## Build

The project uses GitHub Actions to build a signed release APK.

1. Open the repository's Actions tab.
2. Select **Build WatchGuard APK**.
3. Run the workflow manually or push changes to the `main` branch.
4. Open the completed workflow run.
5. Download the `WatchGuard-release-v0.4` artifact.

## Release Signing

The release build uses the following GitHub Actions secrets:

- `WATCHGUARD_KEYSTORE_BASE64`
- `WATCHGUARD_KEYSTORE_PASSWORD`

Keep the original signing keystore and password backed up securely.

All future updates must use the same signing key to preserve update compatibility.

## Technical Configuration

- Android application ID: `com.watchguard.app`
- Minimum SDK: 26
- Compile SDK: 35
- Target SDK: 35
- Java: 17
- Kotlin: 2.0.21
- Android Gradle Plugin: 8.7.3
- Gradle: 8.9
