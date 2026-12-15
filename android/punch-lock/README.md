# Punch Lock (Android)

Local-first on-duty punch clock for Amazon DSP fleet work. Data stays on the phone (SharedPreferences). No server.

## Install

1. Download the signed APK from the latest [GitHub Release](https://github.com/ExplodedQuill9/Quill/releases/tag/punch-lock-v1.0.0):
   - Direct: https://github.com/ExplodedQuill9/Quill/releases/download/punch-lock-v1.0.0/punch-lock-1.0.0.apk
2. On Android, allow **Install unknown apps** for the browser/file app that opens the APK.
3. Open **Punch Lock** and grant **Display over other apps** so the floating IN/OUT bubble can sit over Maps / Flex / etc.
4. Allow notifications if prompted (keeps the overlay foreground service alive).

Works on Android 8+ (`minSdk 26`), including Android 15 (Fossibot F113, Galaxy S25).

## Features

- One center control: tap **IN** → becomes **OUT**; tap **OUT** → becomes **IN**
- Unlimited punches per day (split shifts / mid-day call-ins)
- Off-duty gaps shown; only on-duty blocks count (van wait included)
- No post-punch time edits
- Sunday–Saturday weeks with progress toward ~40 hours
- Share today or the full week as plain text
- Prior week auto-deletes starting Wednesday
- Floating overlay bubble (`SYSTEM_ALERT_WINDOW`) with live running shift timer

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

## CI

`.github/workflows/punch-lock.yml` runs unit tests, an API 35 emulator smoke install, then publishes `punch-lock-1.0.0.apk` to the `punch-lock-v1.0.0` GitHub Release.
