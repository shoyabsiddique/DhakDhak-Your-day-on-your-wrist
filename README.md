# DhakDhak

**Your day on your wrist**

An Android app for MoYoung-based Bluetooth smartwatches, built and tested with a Noise watch.
The phone keeps the master copy of everything, so nothing is lost when the watch runs flat.
It looks and feels like Apple Fitness: black background, rings, lime accents.

Not a medical device. Not affiliated with Noise or MoYoung.

## What it does

**Summary**
- Activity rings for steps, reminders done and hours with a reading
- Tap any card for a detail page: day, week and month charts, highlights, recent readings
- Step goal, reading hours and maximum heart rate are adjustable in Goals
- Recovery, strain, stress and energy bank scores, each with its own page

**Workouts**
- Workouts recorded on the watch sync to the phone, with time, distance, energy, steps and average heart rate
- Detail page with a heart rate chart per workout
- Strength routines with a rest timer, plate calculator, personal records, progression and muscle freshness
- Cardio intervals with a buzz on the watch at each change, and weekly training plans

**Health**
- Heart rate, SpO2 and steps, including the watch's own automatic readings
- Resting heart rate and heart rate zones (Rest, Light, Cardio, Hard, Peak) for today
- Heart rate variability measured with the phone camera
- Tap a heart rate, SpO2, variability or steps graph to read the time and value; pinch or double tap to zoom
- Fitness age and lifestyle age from your awake resting heart rate, activity, sleep and body measurements
- Vitals against your usual range, a habit journal, optional cycle tracking and a daily timeline
- Lab results, biological age from blood tests, health records with attached files
- Backup and restore to a single file (not encrypted)

**Sleep**
- Nights recorded by the watch: time asleep, stage chart (Awake, REM, Light, Deep), 7 day view and a sleep goal
- Tap a stage for its times, zoom into the night, and overlay your heart rate on it
- Sleep score, efficiency, wake-ups, a weekly schedule chart and each stage against your usual
- An I'm in bed button, so the time it takes to fall asleep can be measured

**Meetings and calls**
- A heads-up before a meeting, a warning when another follows, a morning agenda and caller names on the watch

**Watch assistant** (watches with a mic and speaker)
- Press the watch's assistant button and ask about meetings, sleep, heart rate or steps, set a reminder, or run a rule by name
- Optional AI answers for anything else, from a model on your phone or from Gemini with your own key
- An AI question rings the watch: answer it and keep talking, turn by turn, until you say "bye" or hang up (Android 13 or later)

**Custom rules**
- When a watch button, reading, night, workout, reminder or time comes up, run steps: call your own API, show the reply on the watch, ring, notify, toggle the torch
- Conditions, a Test now button and a run history; keys are stored encrypted on the phone

**Schedule and rules**
- Reminders, alarms and habits delivered to the wrist, with plain-language entry
- Time and next alarm restored when the watch reconnects
- Rules: low battery, disconnection, important people, one-time codes, sitting, meetings
- Weekly report and a one-page PDF of the last 30 days
- Watch buttons control music and find the phone

## Home-screen widgets

Thirteen widgets, drawn on a canvas in the same style as the app. Tap one to open the matching
screen; the checklist and quick actions have their own tap areas. The pictures below use made-up
sample data.

**Activity rings** (2x2), **Step goal** (2x2) and **Streak** (2x2)

<img src="docs/widget-Rings.png" width="150" alt="Activity rings"> <img src="docs/widget-StepGoal.png" width="150" alt="Step goal"> <img src="docs/widget-Streak.png" width="150" alt="Streak">

**Steps and heart rate** (4x2) and **Resting rate and zones** (4x2)

<img src="docs/widget-StepsHeart.png" width="320" alt="Steps and heart rate"> <img src="docs/widget-RestingZones.png" width="320" alt="Resting rate and zones">

**Last workout** (4x2) and **Weekly steps** (4x2)

<img src="docs/widget-LastWorkout.png" width="320" alt="Last workout"> <img src="docs/widget-WeeklySteps.png" width="320" alt="Weekly steps">

**Heart rate line** (4x2) and **Reminder checklist** (4x3, tap a row to mark it done)

<img src="docs/widget-HeartLine.png" width="320" alt="Heart rate line"> <img src="docs/widget-Checklist.png" width="320" alt="Reminder checklist">

**Next up and goals** (4x1) and **Quick actions** (4x1: measure, sync, find watch, add reminder)

<img src="docs/widget-NextGoals.png" width="320" alt="Next up and goals"> <img src="docs/widget-Quick.png" width="320" alt="Quick actions">

**Blood oxygen** (2x1) and **Variability** (2x1)

<img src="docs/widget-Oxygen.png" width="150" alt="Blood oxygen"> <img src="docs/widget-Variability.png" width="150" alt="Variability">

Long-press the home screen, open Widgets and look under DhakDhak.

## Install

Download the APK from [Releases](../../releases) and open it on your phone (Android 10 or later).

Releases are signed with the repository's key when `SIGNING_KEYSTORE_BASE64` is set. Without it
they use a throwaway key and will not install over an existing copy.

## Build

```
./gradlew testDebugUnitTest assembleDebug     # debug build
./gradlew testDebugUnitTest assembleRelease   # release build
```

Pushing to `main` publishes a release through GitHub Actions, numbered `0.2.N`. To sign releases
with your own key, add it as the repository secret `SIGNING_KEYSTORE_BASE64` (a keystore with the
standard Android debug alias and passwords).

## How it works

| Area | Where |
|---|---|
| Bluetooth link and MoYoung frames | `watch/` |
| Workout list, info and heart rate packets (command `0xB2`) | `workout/Workout.kt` |
| Storage (SQLite and preferences) | `data/Store.kt` |
| Resting rate, zones, streaks | `health/Metrics.kt` |
| Sleep packets (commands `0x32`, `0x33`) | `health/Sleep.kt` |
| Reminders and plain-language parser | `reminders/` |
| Notification rules | `rules/` |
| Screens (Jetpack Compose) | `ui/` |
| Widgets | `widget/` |

Watch frames look like `FE EA 10 <length> <command> <payload>`, with replies as `FE EA 20 ...`.
Workout times arrive as China-time epochs and are shifted to the phone's zone. The watch is slow
to answer (30 to 60 seconds) and drops workouts shorter than about a minute.

## Debug builds

The debug build adds a receiver for trying things from a computer:

```
adb shell am broadcast -n site.shoyabsiddique.wristplanner/.DebugReceiver --es hex feea100561
adb shell am broadcast -n site.shoyabsiddique.wristplanner/.DebugReceiver --es dump all
adb shell am broadcast -n site.shoyabsiddique.wristplanner/.DebugReceiver --es pin Rings
```

They send a raw packet to the watch, render every widget to PNG files (`--es dump sample` uses
made-up data, which is how the README pictures were made), and ask the launcher to
pin a widget.
