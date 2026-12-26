# Android-Ads-Library

Automatic Android ads and consent integration.

## Install

Add the public Maven repository in `settings.gradle.kts` under `dependencyResolutionManagement.repositories`.

```kotlin
maven { url = uri("https://raw.githubusercontent.com/Dodiya-Vivek/Android-Ads-Library/maven-releases/") }
```

Add this dependency in the app module.

```kotlin
implementation("com.github.dodiya-vivek.android_ads:ads-kit:1.0.1")
```

Requires Android API 26 or later and JDK 17 to build. The library registers its components through the merged manifest.

## Ads setup

Configure the host Firebase project and Google Services plugin. Add application metadata `com.google.android.gms.ads.APPLICATION_ID` with the AdMob App ID. Set `app_open_id`, `banner_id`, `native_id`, `interstitial_id` and `interstitial_every_launches` in Firebase Remote Config. Values may also be in the `final_config` JSON. Individual values take precedence. Configure UMP messages in AdMob. Empty IDs disable placements. The library uses a bottom banner or native slot and manages consent automatically.

## Publish

Push source to the default branch, then push a version tag such as `v1.0.1`. The GitHub Actions workflow publishes Maven artifacts to the `maven-releases` branch. Check the workflow result before consuming the version. Use a new tag and version for each release.

## Related repositories

- [Messages Launcher](https://github.com/Dodiya-Vivek/Messages_Launcher) â€” Android SMS/MMS app.
- [Android-Launcher-Library](https://github.com/Dodiya-Vivek/Android-Launcher-Library) â€” companion Android library.

## Build locally

~~~powershell
.\gradlew.bat assembleRelease publishReleasePublicationToMavenLocal
~~~
