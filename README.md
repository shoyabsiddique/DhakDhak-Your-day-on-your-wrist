# Wrist Planner

An Android app for MoYoung-based Bluetooth smartwatches (built and tested with a Noise watch).
The phone keeps the master copy, so nothing is lost when the watch runs flat.

- Reminders, alarms and habits delivered to the wrist, with plain-language entry
- Time and next alarm restored when the watch reconnects
- Heart rate, SpO2 and steps, including the watch's own automatic readings
- Heart rate variability measured with the phone camera
- Rules: low battery, disconnection, important people, one-time codes, sitting, meetings
- Weekly report and a one-page PDF of the last 30 days
- Watch buttons control music and find the phone

Not a medical device. Not affiliated with Noise or MoYoung.

## Install

Download the APK from [Releases](../../releases) and open it on your phone (Android 10 or later).

## Build

```
./gradlew testDebugUnitTest assembleRelease
```

Pushing to `main` publishes a release through GitHub Actions. To sign releases with your own
key, add it as the repository secret `SIGNING_KEYSTORE_BASE64` (a keystore with the standard
Android debug alias and passwords).
