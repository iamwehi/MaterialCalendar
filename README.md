# Material Calendar

An Android calendar in Material You. It has no account and no network access of its own:
[DAVx⁵](https://www.davx5.com) syncs with your CalDAV server, and this app shows and changes what DAVx⁵ keeps on the phone.

## What you need on the phone

1. DAVx⁵, with an account and the calendars you want ticked.
2. For tasks, [Tasks.org](https://tasks.org) or OpenTasks. Android has no place of its own for tasks, so DAVx⁵ keeps them there.
   jtx Board does not work: it lets only sync apps in.

The app asks for each permission when it needs it. The first time you pull down to sync, Android asks you to pick your
DAVx⁵ account. Without that it ignores the request.

## Build

```sh
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest
```

Android 10 or later. Colours come from the wallpaper from Android 12 on; before that it uses the moss palette.
With a pure black wallpaper the dark theme turns pure black as well, for OLED screens.

## Release

Raise `versionCode` and `versionName` in `app/build.gradle.kts`, push that to `main`, then push a tag with the same version:

```sh
git tag -a v0.1.0 -m v0.1.0 && git push origin v0.1.0
```

GitHub Actions runs the checks, signs the APK and attaches it to a GitHub release.

`scripts/android-signing-keys.sh` made the signing keys, once. The certificates are in `signing/`; the private keys are
only in the repository secrets `ANDROID_SIGNING_K0`, `ANDROID_SIGNING_C1` and `ANDROID_SIGNING_PQC1`, and in an offline
backup. Without them no update can be installed over the app.

## How it fits together

| Where | What |
| --- | --- |
| `data/EventStore.kt` | Events, through Android's `CalendarContract`. Only calendars of DAVx⁵ accounts |
| `data/TaskStore.kt` | Tasks, through the OpenTasks provider that OpenTasks and Tasks.org both have |
| `data/Repository.kt` | Both together: loading, changes from outside, asking DAVx⁵ to sync |
| `data/Repeat.kt` | Repeat rules. Rules that the editor does not offer are kept as they are |
| `ui/CalendarModel.kt` | State of the screen, saving, and Undo |
| `ui/DayLayout.kt` | Where overlapping events go in the day columns |
| `reminder/` | Notifications for events, when Android's calendar provider says that one is due |
| `widget/` | The home screen widget, in three sizes |

Deleting something or ticking off a task is written when Undo disappears, or when you leave the app.

Reminders are for events only: your tasks app reminds you of tasks. If another calendar app on the phone also shows
your DAVx⁵ calendars, both remind you, so turn off the notifications of one of them.

## Licences

Roboto Flex is under the SIL Open Font License, see `licenses/RobotoFlex-OFL.txt`.
