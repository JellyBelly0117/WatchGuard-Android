# WatchGuard Android build starter

This repository is a minimal Android project with a GitHub Actions workflow that builds a debug APK in the cloud.

## Upload to GitHub
Create a private repository named `WatchGuard-Android`, then use **Add file → Upload files** in the repository page to upload the contents of this folder. Make sure `.github/workflows/build-apk.yml` is included.

## Build
Open the **Actions** tab, select **Build WatchGuard APK**, and choose **Run workflow**. When it completes, open the run and download the `WatchGuard-debug-apk` artifact.

## Important
This is only a buildable starter shell. It does not yet implement Bluetooth automation, OTP notification lifecycle tracking, sleep detection, Mi Fitness integration, or Finance account connections. It is not validated on the user's Xiaomi / HyperOS device. Modern Android restricts ordinary apps from silently enabling/disabling Bluetooth; any viable route must be tested on-device before promising automation.
