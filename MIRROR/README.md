# MIRROR

A personal notification system for Android. You choose which apps to watch and write your own messages;
MIRROR sends them when your rules say so. Kotlin, Jetpack Compose, Room, DataStore, WorkManager.
No internet permission, no account, no ads, no cloud, no AI. Android 8.0 or newer.

## Status: read this first

| Area | State |
|---|---|
| Trigger logic, message choice, backup codec, rule building (`engine/`) | **Tested**: 53 JUnit tests run on a plain JVM |
| Room, DataStore, repository, service, notifications, screens | **Written but not yet compiled or run.** There was no Android SDK where this was written. The first GitHub build is the first compile. |
| Device tests (`androidTest/RepositoryTest`) | Written, never run (need an emulator or phone) |

Treat the first build and the checklist below as part of testing. Do not rely on MIRROR until you have
done the phone checklist.

## What it does

- **Apps**: pick from your installed apps, or add one by package name. Add or remove any time; no coding,
  no rebuild. Each app has its own switch and rules.
- **Per-app rules**: first notification (on opening, or after N minutes of use), repeat on/off, repeat
  interval, maximum per visit, cooldown, how long away still counts as the same visit, and which message
  collection to use.
- **Messages**: any number of collections (limits: 50 collections, 1,000 messages). Add, edit, delete,
  enable or disable each message. Each collection is *random* (never the same one twice in a row when
  there is a choice) or *in order*. An app uses the collection you assign.
- **Setup**: master switch, quiet hours, permission status, monitoring status.
- **Backup**: save or restore everything as a file or as text.

Changes apply without reinstalling. The service reads the saved configuration on every check (about every
2 seconds while the screen is on) and is woken immediately when you change something. A message is chosen at
the moment it is sent, so a new message can be used at once and a deleted one can never be chosen.

## How a reminder is decided

A **visit** starts when you open a monitored app. Leaving briefly (to pay, reply, copy a code) continues the
same visit; time away is not counted. Locking the phone counts as leaving.

- First notification = 0 means *on opening*: sent only if the opening just happened (never late), and not
  again while you stay in the app.
- Otherwise it is sent when used time in the visit reaches N minutes. Usage is counted per app.
- Repeats (if on) come every *interval* minutes of use, up to *maximum* per visit (the first one counts).
- *Cooldown* is the least time between two notifications for the same app, also across reopenings.
- Quiet hours and the master/app switches suppress sending.
- Changing a rule mid-visit applies at once (raise 10 to 20 minutes and the 10-minute mark no longer fires).
- Removing an app forgets its state; disabling it keeps it.
- A notification Android refused to show is not counted as sent.

## Architecture

```
app/src/main/java/com/mirrordiscipline/tracker/
  engine/    Pure Kotlin, no Android. Rules, per-visit state machine, message picker, quiet hours,
             config models and limits, defaults, backup codec. Unit tested.
  data/      Room entities and DAO (mirror2.db), DataStore preferences, ConfigRepository.
  monitor/   UsageStatsManager event source, foreground service, notifications, permissions,
             boot receiver, WatchdogWorker.
  ui/        Compose screens and a small ViewModel. The UI only talks to ConfigRepository.
legacy/      Old diary screens and the Netlify trial. Not built. The v1 project is in Git history.
```

Configuration storage (`data/`), the interface (`ui/`) and the engine (`engine/`) are separate. The engine
receives plain rules and events and returns "send for this app"; it knows nothing about Room or Android.
`ConfigRepository` is the only reader and writer of configuration, used by both the UI and the service.

## Permissions

| Permission | Why |
|---|---|
| Usage access | See which app is in front and for how long. It cannot see what you do inside an app. |
| Notifications | Show your reminders. |
| Foreground service (special use) | Keep monitoring. Android requires a permanent status notification. |
| Run at startup | Resume after a restart or an update. |
| Ignore battery optimization | Reduce the chance Android stops monitoring and allow MIRROR to restart itself. |

There is no INTERNET permission, so the app cannot send data anywhere.

## Android limits (honest list)

- There is no "app opened" broadcast for other apps. MIRROR polls usage events about every 2 seconds, so
  reminders can be a few seconds late.
- **WorkManager cannot do the monitoring**: Android allows periodic work only every 15 minutes at best.
  It is used only as a watchdog. On Android 12+ a background app may not start a foreground service
  unless it is exempt from battery optimization, so grant that. If a restart is refused, MIRROR posts a
  "stopped monitoring" notification instead of staying silent.
- Some makers (Xiaomi, Oppo, Vivo, Realme, OnePlus, Samsung) stop background apps anyway. Allow auto-start
  and background activity for MIRROR. **Force stop** always stops it until you open it again.
- Do Not Disturb or Focus modes can hide or silence the banner.
- Gemini and Google Lens often run inside the Google app and may be detected as **Google**. A page opened in
  another app's built-in browser counts as that app.
- Picture-in-picture and background audio are not counted. In split screen only the most recently active
  app counts. Work-profile, Secure Folder and cloned apps may not be detected.
- Android 13+ lets you swipe away the status notification.
- Play Store release would need Google's review for the special-use service and battery request. This build
  is for your own phone.

## Build and install (no Android Studio needed)

1. Put this project in a **private** GitHub repository (it contains the signing key).
2. Open **Actions > Build APK**. It runs on every push to `main` and can be started with **Run workflow**.
3. When green, open the run and download **MIRROR-debug-apk**, unzip it, and install `app-debug.apk`.
   If the build is red, the first lines starting with `e:` in the log say what failed.
4. In MIRROR open **Setup** and allow Notifications, Usage access (if greyed out: App info > ⋮ >
   **Allow restricted settings**) and Unrestricted battery.

Android Studio also works: open the folder, sync, press Run.

### Releases
Actions > **Release APK** > Run workflow > type a tag like `v2.0.0`. (Or push a tag `v2.0.0`.) The APK is
attached to a GitHub Release named *MIRROR v2.0.0*.

### Updating without losing data
Every build uses the same app ID (`com.mirrordiscipline.tracker`) and the committed signing key, and the
version code is a timestamp, so each new build installs **over** the old one and keeps your configuration.
Never uninstall first, never change the app ID, never replace the keystore. Table changes in future need
an explicit Room migration (there is deliberately no destructive fallback). The Room schema is written to
`app/schemas` during a build; the workflow uploads it as an artifact so it can be committed.

## Your data
Stored in the app's private storage and never uploaded. Android's cloud backup is off, so uninstalling or
clearing storage **permanently deletes everything**: save a backup first (Backup tile). Preferences survive
restarts and updates. The first v1 build used a different file (`mirror.db`); it is left untouched and is
not imported.

## Phone checklist
Use short times first (for example 1 minute) and restore them afterwards.
1. Setup: all three permissions show Allowed; status shows Running.
2. App settings > Send a test notification: a banner appears with one of your messages.
3. Open a food app (on-opening rule): one notification in a few seconds; staying 3 minutes and moving
   between its screens sends no more.
4. Switch away 30 seconds and back: no new one. Stay away over the "new visit after away" time: a new one.
5. Use an app with an N-minute rule: one notification at N minutes of use. Repeats on, interval 1, max 3,
   cooldown 0: exactly 3, then none; leaving the app stops them.
6. **Live changes**, without leaving MIRROR running in a stale state: change the minutes while an app is
   open and confirm the new timing applies; turn the app switch off and confirm nothing arrives; remove the
   app and confirm nothing arrives; add Reddit (or another app) and confirm it works.
7. Messages: add one, disable the others, trigger: the new one appears. Delete one: it never appears.
   Switch a collection to *In order* and confirm the order.
8. Master switch off and quiet hours around the current time: nothing arrives.
9. Lock the phone mid-visit for 2 minutes: the locked time is not counted.
10. Restart the phone, unlock, do not open MIRROR, trigger a reminder; then open MIRROR and confirm all
    settings are still there.
11. Backup tile: save a file, change things, restore the file, confirm everything returned; try restoring a
    wrong file and confirm nothing changed.
12. Install a newer build over the old one: everything is still there.

Device tests: `./gradlew connectedDebugAndroidTest` (use an emulator; Android Studio may uninstall the app
afterwards, which erases its data).

## Local logic tests
`./gradlew testDebugUnitTest` runs the JVM tests in `app/src/test`.
