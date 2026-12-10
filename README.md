# YouTube Lite (Android)

Minimal Java/Android WebView client restricted to YouTube.

- Video speeds from 0.5x to **4x**, including speeds above 2x.
- Focus controls for Shorts, home feed, related videos, and comments.
- Best-effort ad host filtering (not a full AdGuard replacement).
- Remembers the last video URL and playback position (best effort).
- Fullscreen playback, single WebView, no tabs, no embedded browser engine.

## Build

The included GitHub Actions workflow uses JDK 17, Android SDK 35, and Gradle 8.10.2 to build a debug-installable APK. Download the `YouTubeLite-debug-apk` artifact from Actions after a successful run.

## Limitations

YouTube may change its markup and break focus controls. Network blocking cannot reliably eliminate in-stream ads. Google may restrict sign-in from WebView. Android may kill the app process in the background. This is an early prototype, not a tested AdGuard/Unhook binary.
