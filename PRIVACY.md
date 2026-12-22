# DhakDhak privacy policy

Last updated: 22 December 2026

DhakDhak is made by Shoyab Siddique. It keeps your data on your phone. It has no account, no
ads and no analytics. It has internet access only so that custom rules you write can call the
addresses you give them. With no such rule, it sends nothing over the internet.

## What the app handles

| Data | Why |
|---|---|
| Heart rate, blood oxygen, steps and sleep from your watch | To show your history, goals and widgets |
| Heart rate variability measured with the phone camera | To show your readings. Camera pictures are not saved |
| Reminders, workouts, goals and rules you enter | To run them on your phone and watch |
| Your watch's name and Bluetooth address | To reconnect to it |
| Notification titles and text, only if you allow notification access | To pass one-time codes, messages from people you name and callers' names to your watch, and to react to your alarm. Not saved or logged |
| Calendar events, only if you allow calendar access | To run your calendar rules on the watch |
| Your voice, only if you turn on the watch assistant and after you press its button, or during a call with the assistant that you answered | To understand what you asked. The sound is not saved. It is turned into text by your phone's speech service, on the phone when it can; otherwise that service's privacy policy applies |
| Your question as text, only if you turn on AI answers and it has no answer of its own | To answer it. A model on your phone keeps it on the phone. If you choose Gemini online and add your own key, the question is sent to Google under Google's terms; on the free tier Google may use it to improve its products. Health readings and meetings are not sent. Downloading a model fetches the file from huggingface.co |
| What you asked the assistant and its last ten answers | To show them in the app. Left out of backups |
| Addresses, keys and text in custom rules | To make the requests you set up. Stored encrypted and left out of backups |

## Where it goes

Data stays in the app's private storage and travels over Bluetooth to your own watch. The
developer receives none of it. It leaves your phone only if you export a report as a PDF and
share that file yourself, or through a custom rule you create. A custom rule sends only what you
write into its request, which can include heart rate, steps, sleep score and hours, watch battery
and the time, to the address you choose. That service's own privacy policy then applies.
Notification text and one-time codes are never available to custom rules. The app's data is excluded from Android cloud backup.

## Permissions

Bluetooth connects to the watch (Android 11 and older also require location permission to
search for it; your location is not read or stored). Camera is used for variability readings.
Notifications, exact alarms and background running deliver reminders on time. Calendar and
notification access are optional. Internet is used only by custom rules.

## Keeping and deleting

Data stays until you delete it. Uninstalling DhakDhak, or clearing its storage in Android
settings, deletes all of it.

## Not a medical device

Readings come from a consumer watch and a phone camera. Do not use them to diagnose or treat
any condition.

## Contact

Questions: https://github.com/shoyabsiddique/DhakDhak-Your-day-on-your-wrist/issues
