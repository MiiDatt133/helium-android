# Helium for Android

Privacy, fast, and honest web browser — Android build.

## What this is

A native Android app (`computer.helium.android`) that ships the Helium philosophy on
top of the platform WebView engine. It is a **port of Helium's behaviour and UX**, not
a build of the Chromium/Helium desktop codebase: Helium's desktop tree carries ~700
patches, ~400 of which touch `chrome/browser/ui/views`, a toolkit that does not exist
on Android. A real Chromium-Android fork build needs ~100 GB of source and hours of
compute, which does not fit a GitHub-hosted runner.

## Features

- **Ad & tracker blocking** — bundled host blocklist (3559 entries), applied per
  request in `shouldInterceptRequest`, parent-domain matching.
- **HTTPS-only** — cleartext traffic disabled at the manifest level; mixed content
  never allowed; non-http(s) schemes are handed to the system.
- **Third-party cookie blocking**, **Do Not Track** header, no telemetry, no accounts,
  no background sync, no analytics.
- **Incognito tabs** — separate cookie jar, no history, no cache.
- **Tabs** — tab strip with per-tab close, new tab, new incognito tab.
- **New tab page** — bundled, offline, theme-aware (follows system dark/light).
- **Bookmarks** — add/remove with star toggle in the toolbar.
- **History** — recorded for non-incognito tabs, browsable, clearable.
- **Downloads** — system `DownloadManager`, scoped-storage aware.
- **Find in page**, **share**, **copy link**, **open in new tab**, **desktop site**.
- **Light & dark theme** — `values/` + `values-night/`, follows the system setting.
- **Opens links** — `VIEW`, `WEB_SEARCH`, `SEND` intent filters.

## Build

GitHub Actions builds and publishes the APK on every push that touches `android/`:

    .github/workflows/android-release.yml

Local build (needs JDK 17 + Android SDK 34):

    cd android && gradle assembleRelease

## Scope

Deliberately absent, because they cannot be honest on this engine: Helium's
`chrome://` internals, extensions, native PGO tuning, split-process sandboxing.
This app does not claim those.
