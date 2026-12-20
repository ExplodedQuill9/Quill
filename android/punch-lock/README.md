# Punch Lock (Android)

Local-first on-duty punch clock for Amazon DSP fleet work. Data stays on the phone (SharedPreferences). No server.

## Install

1. Download the signed APK from the latest Punch Lock GitHub Release:
   https://github.com/ExplodedQuill9/Quill/releases
2. On Android, allow **Install unknown apps** for the browser/file app that opens the APK.
3. Open **Punch Lock** and use the center **IN** / **OUT** control.

Works on Android 8+ (`minSdk 26`), including Android 15 (Fossibot F113, Galaxy S25).

## Features

- One center control: tap **IN** → becomes **OUT**; tap **OUT** → becomes **IN**
- Unlimited punches per day (split shifts / mid-day call-ins)
- Off-duty gaps shown; only on-duty blocks count (van wait included)
- No post-punch time edits
- Sunday–Saturday weeks with progress toward ~40 hours
- History tab to browse earlier weeks (punches and expenses are kept)
- Expenses: start/end odometer with live miles and automatic amount (miles × remembered rate), or a manual amount

## Signing secrets (repo maintainers)

Never commit the keystore. Set these GitHub Actions secrets for stable update signatures:

| Secret | Value |
| --- | --- |
| `SIGNING_KEYSTORE_BASE64` | `base64 -w0 punch-lock-release.jks` |
| `SIGNING_STORE_PASSWORD` | keystore password |
| `SIGNING_KEY_ALIAS` | key alias |
| `SIGNING_KEY_PASSWORD` | key password |

If secrets are missing, CI generates an ephemeral keystore so a signed APK still ships (reinstall required if the key changes later).

## Local build

```bash
cd android/punch-lock
export SIGNING_STORE_FILE=/path/to/punch-lock-release.jks
export SIGNING_STORE_PASSWORD=...
export SIGNING_KEY_ALIAS=punchlock
export SIGNING_KEY_PASSWORD=...
./gradlew test assembleRelease
```

Unit tests use Robolectric. If Maven Central rate-limits the android-all jar, place
`android-all-instrumented-15-robolectric-12650502-i7.jar` in `robolectric-deps/` and rerun tests.

## CI

`.github/workflows/punch-lock.yml` runs unit tests, an API 35 emulator smoke install, then publishes the signed `punch-lock-<version>.apk` as a workflow artifact and GitHub Release.
