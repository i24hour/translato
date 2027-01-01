# Translato

An Android app that puts a small floating bubble over other apps. Copy text, tap the
bubble, and read it in English. It is made mainly for Chinese, and handles the other
languages ML Kit supports too.

- **Good translation:** add your own [Sarvam AI](https://dashboard.sarvam.ai) API key in the
  app to use DeepSeek V4.1 Flash. Text is sent to Sarvam when you ask for a translation,
  and Sarvam bills your account. The key is stored only
  on the phone.
- **Basic translation:** without a key, or without internet, Google ML Kit translates on the
  phone. It is free and private, but much rougher. Each language pack (about 30 MB)
  downloads once.
- **Without copying:** select text, open the ⋮ menu and choose Translato, or share text to it.

## Two ways to show the bubble

- **Only when I copy Chinese:** uses an accessibility service (`CopyWatcherService`) that
  notices a copy, checks the clipboard, and shows the bubble for 15 seconds if it holds
  Chinese. It works best on Android 13+, where the system shows a preview after every
  copy. Older versions rely on a Copy button or "Copied" message, so some copies are
  missed. The service does not request access to screen contents.
- **Always show the bubble:** needs only the "display over other apps" permission.

## Why you have to tap

Since Android 10, an app may read the clipboard only while it has input focus. A bubble
therefore cannot see a copy happen in another app. Tapping it opens a panel that takes
focus, which lets it read the clipboard.

## Build

Needs JDK 17+ and the Android SDK (platform 36).

    ./gradlew testDebugUnitTest assembleDebug

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
