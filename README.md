# pomodoro_app

A personal Android Pomodoro timer with editable focus history and visual progress
over weeks, months, and years.

## Project status

The first Kotlin/Compose implementation is available as a development build.
It targets Android 16 and newer. Device validation is in progress; this is an
early personal project, not a production release.

See the [design document](docs/design.md) for requirements, proposed behavior,
screen structure, data transfer, and open decisions.

## Intended first version

- Configurable focus and break durations; every session starts manually.
- Circular one-time picker: focus 5–120 minutes in five-minute steps; breaks 1–30 minutes in one-minute steps.
- Icon-only Start/Skip and Pause/Discard/Save & continue controls.
- Countdown and inline Pause/Resume, Save/Finish, and Discard icons in the compact timer notification; no expansion needed.
- Foreground countdown service and idle-waking deadline alarms, with nonnegative remaining time and manual next-cycle controls.
- Pause/resume during focus and breaks; paused time does not count toward focus totals.
- One optional tag per focus session.
- Saving advances to the next mode; discarding keeps the current mode. All starts remain manual.
- Editable history, including adding and deleting past events.
- Daily progress shown as colored rectangles in week, month, and year views.
- Full-screen progress views with navigation controls at the bottom for one-handed use.
- System sounds and vibration at the end of a timer.
- Local storage with portable backup and restore.
- Minimal white interface, tag-colored focus timers, red breaks, and expandable settings.

The initial test device is a HONOR 600 running Android 16.

## Build and test

Use JDK 17 and an Android SDK containing platform 36 and Build Tools 36.0.0.
Set `JAVA_HOME` to your JDK and `ANDROID_HOME` to your SDK, or set `sdk.dir` in
an untracked `local.properties` file. Android Studio is optional.

```sh
./gradlew :core:test :app:assembleDebug :app:lintDebug
```

The installable development package is generated at
`app/build/outputs/apk/debug/app-debug.apk`.

See [development notes](docs/development.md) for the architecture, device tests,
backup format, and current limitations.

## License

[MIT](LICENSE).
