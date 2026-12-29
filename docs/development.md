# Development notes

## First implementation

The initial app implements the three swipeable pages, manual focus and break
starts, focus pause/resume, separate save/discard actions, optional tags, editable
focus history, daily rectangle statistics, alert settings, and JSON backup/restore.

The design is intentionally the initial rectangles theme. Forests, jars, and
user-authored themes are future work. Break history is not recorded as focus.

Light appearance is the app default and does not follow system dark mode. Compose
surfaces, native date/time dialogs, the launch background, and system-bar contrast
use white surfaces and black text, with green primary controls. Progress visualization themes remain separate from this
appearance choice.

## Source structure

- `core/`: Android-independent Kotlin models, timer transitions, history
  validation, calendar aggregation, and backup serialization. This module has
  JVM unit tests and does not require installing anything on a phone.
- `app/`: Compose screens, a Room database, transactional repository, Android
  alarms/notifications, and system file-picker integration.
- `app/schemas/`: exported Room database schemas, committed so future migrations
  can be checked against the data format that shipped.
- `app/src/androidTest/`: integration checks for persistence, duplicate completion,
  discarded sessions, and backup/restore. They use an isolated in-memory database
  and fake alerts, never a user's saved focus history.

## Build tools

The repository includes the official Gradle 8.13 wrapper. Its JAR was checked
against Gradle's published SHA-256; the distribution checksum is also pinned in
the wrapper configuration. Build/library versions are pinned together rather
than automatically following the newest release of each dependency.

The app's source is Kotlin. The JDK runs Gradle and the Kotlin/Android build
tools; it does not mean that the application is written in Java.

Required locally:

- JDK 17.
- Android SDK platform 36 and Build Tools 36.0.0.
- An Android SDK path through `ANDROID_HOME` or untracked `local.properties`.

```sh
./gradlew :core:test :app:assembleDebug :app:lintDebug
```

The app's minimum and target Android API level are both 36. No emulator is needed
when testing on the owner's phone. SDKs, caches, local paths, signing keys, build
outputs, and real user backups must remain outside source control.

## Device checks

Running this command installs the app and its test package on a connected device.
Obtain the owner's permission before running it:

```sh
./gradlew :app:connectedDebugAndroidTest
```

In addition to automated tests, inspect all pages on the actual device. Verify
timer pause/resume, save/discard, event editing, period changes, tag management,
backup export/import through the system picker, and alerts with the screen locked.
Enable notifications and precise alarms through Settings → Alerts for on-time
background alerts. Android channel settings and Do Not Disturb remain effective.

## Timer persistence

A running timer uses Android's elapsed realtime clock. A screen redraw or delayed
callback does not extend the planned focus time. Pauses close an active interval;
resuming opens another. Statistics sum those intervals rather than subtracting
the session's outer start/end times.

Room transactions persist each action before publishing its new UI state.
Foreground polling and background alarms use the same synchronized completion
operation. The event keeps the timer's ID, and stale callbacks cannot save it twice.
If exact-alarm permission is missing, the countdown remains correct but Android
may deliver the background alert late; the UI explains that limitation.

After a phone restart, an unfinished session is recovered paused at its last
persisted transition. Previously closed active intervals survive; an in-flight
interval since the last transition is not guessed or counted. The app explains
this recovery rather than silently counting powered-off time. Force-stopping an
app suppresses its background execution until it is opened again.

This alpha does not fully handle manually changing the system clock during an
active session. Elapsed-time countdowns remain monotonic, but history timestamps
may need correction. Do not promise full clock-change recovery until implemented
and tested. Changing the time zone changes calendar grouping without changing
recorded elapsed durations.

## Data and transfer

Room database version 1 stores tags, focus events and active intervals, settings,
and active-timer state. The schema must evolve with explicit migrations; never
enable destructive migration as a substitute for preserving history.

Export uses Android's system file picker and writes plain JSON with format version
1, an export timestamp, tags, saved focus events (including active intervals), and
preferences. Running and paused sessions are excluded. Export while a timer is
running therefore copies completed history without changing the current timer.

Restore is deliberately a replacement operation. A preview gives event/tag
counts and asks the user to confirm replacement before any mutation. The file is
validated first, including supported version, IDs, tag references, past ordered
timestamps, and non-overlapping active intervals. Replacement occurs in one
transaction and cancels any current timer. Invalid files leave existing data alone.

System sound URIs are device-specific. A missing sound uses the new phone's
system default. No custom encryption or account is required. Automatic Android
backup is disabled for this alpha; portable transfer uses explicit JSON backups.
Keep backups on a laptop or cloud provider before resetting the phone.

## Verification status

The 19 core unit tests cover pause/resume, early stop, late completion, breaks,
zero-duration sessions, monotonic countdown, reboot recovery, midnight and daylight
saving aggregation, backup round trips, invalid references, overlap validation, and circular-dial
range, snapping, endpoint, and angle-wrap behavior.

The debug APK and integration test APK build successfully. Android lint has no
errors; remaining advisories include available dependency upgrades and style
suggestions. The owner approved installing and testing the app on the HONOR 600.
All 14 device integration tests pass: concurrent completion, paused-session
recovery, discarded-session late callbacks, invalid-restore preservation, and
backup/restore with timer cancellation, focus/break one-time overrides, invalid
override rejection, and saved defaults outside the dial range. An initial tag-ordering discrepancy after
reload was corrected by applying a consistent sort order to repository snapshots.
The temporary test package has been removed. Notifications and precise alarms
are enabled for the installed app. Phone smoke checks confirmed that focus can
start with a tag, pause across navigation with a frozen countdown, resume, and
be discarded without adding history. Left/right swipes reach the intended pages.
Timer, Settings, Statistics, and the duration dialog were inspected in the default
light appearance; week/month/year selectors were exercised. Status-bar icon
contrast was corrected during this inspection. The app was left idle on Timer
with the original 25-minute focus and 5-minute break preferences.

Development APKs use a local Android debug signing key. Keep that key private and
use a backed-up stable signing key before treating builds as a long-term release.

## Minimal interface revision

The timer retains mode selection, remaining time, an optional assigned tag,
pause state when applicable, session controls, and a single Today total. Decorative
headlines, status labels that repeat the buttons, and motivational copy were removed.
Statistics use compact titles and concise empty states. Only tags with data in the
selected period need a legend. Category colors continue to encode tag data.

Settings have collapsed Timer, Alerts, Tags, Data, and About branches. Headers show
current values; child rows use indentation and tree guides. Only one root branch
is expanded at a time. Focus and break duration editors change their respective
preference independently. Archived tags are a nested branch.

The application database, timer transitions, and backup format are unchanged.

The revision builds successfully with no Android lint errors. On the HONOR 600,
all five settings branches and the focus-duration editor were opened and closed,
and the simplified Timer and Statistics layouts were inspected. Durations and
saved history were not changed during these checks.

## One-time duration dial

The idle timer ring doubles as a circular slider. Focus uses 5–120 minutes in
five-minute steps; breaks use 5–30 minutes in one-minute steps. It uses a 270-degree arc so minimum and maximum never share a point. Only
pointer gestures that begin on the ring are claimed; swipes through the middle
remain available to the page navigator. Dial input is suspended during page
transitions so moving page coordinates cannot accidentally nudge its value. Angles are unwrapped across the top of the circle and clamped at the endpoints. Accessibility progress actions and keyboard
arrows use the same range and snapping rules.

The pending override is UI state for the selected mode. Skip changes modes and clears it;
starting successfully consumes it. Repository start accepts a validated optional
one-session duration and never writes it to preferences. The selected duration
is persisted as part of the active timer, so normal pause/resume and process
recovery preserve it. Backup and database formats are unchanged. Existing saved
defaults outside the picker range/grid remain available without an override.

Verification for this change: all 19 core tests and 14 phone integration tests
pass, the APK builds, and Android lint reports no errors. Live HONOR 600 checks
covered both endpoints, five-minute snapping, dragging through the top of the arc,
reset, mode changes, and preserving an override across page swipes. A temporary
five-minute focus was started, paused, and discarded; the following focus returned
to the saved 25-minute duration and the saved break remained five minutes. The
test package was removed and the app was left idle with no test history added.

## Mode controls

The top Focus/Break selector is replaced by a small mode label inside the ring.
Idle controls are icon-only Start and Skip. Running and paused controls are X
(discard), Pause/Resume, and a checkmark (save/finish and continue). Accessible
content descriptions name each action and its destination mode.

Skip toggles the idle mode without starting a timer or recording time. Discard
stays in the current mode. Save & continue records active focus intervals and
selects Break; finishing a break selects Focus without recording focus time.
Natural completion also selects the other mode. Every next period still waits
for a manual Start. The selected mode is persisted in the existing Room state
table under next_mode, including across process recreation. No database schema
or JSON backup-format change is required; restoring a backup returns to idle Focus.

Phone verification for the mode-control revision: all 19 core tests and 14 isolated
integration tests pass, and Android lint has no errors. Live checks verified break
endpoints of 5 and 30 minutes, distinct 7- and 8-minute values, reset to the saved
five-minute break, Start/Skip, three icon-only running controls, break pause/resume,
the checkmark returning a break to idle Focus, and X discarding focus while keeping
Focus selected. Temporary sessions added no focus history. The test package was
removed and the app was left idle in Focus with the original 25/5-minute defaults.

## Timer layout refinement

Today now appears above the circular timer and displays total recorded focus
time in whole minutes, rounded down, instead of seconds. History retains its
original precision. The dial grows with the available width up to 340 dp and
the countdown uses larger type on the owner's phone. The tag selector has a
48 dp minimum height. Idle Start and Skip buttons are both 100 dp across,
approximately one quarter smaller than the reviewed large-button mockup.
During a session the primary control is 88 dp and the two side controls are
80 dp so all three fit together. Top alignment removes the former large empty
header area; short viewports remain scrollable.

The debug APK builds, the existing core tests pass, and Android lint reports
no errors. The duration dial, timer transitions, saved data, and backup format
are unchanged.

Live HONOR 600 checks confirmed the whole-minute Today total at the top,
idle Focus/Break layouts, Start, Pause/Resume, Discard, and navigation to Settings
and back. Both idle buttons and all three active controls fit on screen. The
temporary break was discarded and the app was left idle in Focus at the saved
25-minute duration, with no focus history added.

## Progress showcase and control hierarchy

Idle Start is now 112 dp and centered on the screen. The less-used Skip action
is 64 dp and aligned on the right, independently of the centered primary action.
Running controls retain their existing sizes and positions.

Statistics is a fixed-height overview with a period selector, date navigation,
total minutes, and daily bars. Week has seven bars; Month uses a Monday-first
calendar that allocates the remaining height across four to six rows. Year
fits twelve monthly groups into a three-column, four-row grid. Bars in the
displayed period share a scale based on its busiest day. Tag segments retain
their relative contributions without minimum-height inflation.

Repeated titles, scale copy, the global legend, and inline session management
are removed from the overview. Tap a date for a details sheet with exact totals,
tag contributions, saved sessions, and access to the existing add/edit/delete
dialog. Tap a year month to open its calendar, or the period title to return
to the current period. The saved history and its counting rules are unchanged.

Verification: the APK builds, existing core tests pass, and Android lint has no
errors. On the HONOR 600, all 31 dates in December and six-row August 2026 fit
above bottom navigation. Week and all twelve Year groups are visible, selecting
a year month opens its calendar, and tapping the period title returns to the
current period. A day's details sheet and Add/Cancel were exercised without
saving an event. Start's center matches the screen center and Skip is smaller
and on its right. The app was left idle in Focus with the original 25-minute
duration and Studying tag selected; saved history was unchanged.

## Reachable controls and timer notifications

Statistics places its period navigation and Week/Month/Year controls below the
progress visualization, just above the app navigation bar. The day sheet also
keeps Add in a fixed bottom row and opens fully so that row remains visible.
The countdown text is independently centered in the timer ring; mode and status
sit above it, while tag/reset controls sit below. Their appearance cannot move
the numeric clock off center.

An active or paused timer posts a silent ongoing notification on a separate
Timer controls channel. Android's chronometer renders its running countdown;
paused notifications show a fixed remaining time. Expanded notifications offer
Pause/Resume, Save & break (Finish during breaks), and Discard. Each immutable
PendingIntent targets a non-exported receiver and includes the session ID in
its identity. The receiver uses the application coroutine scope and the same
transactional repository as the UI; it does not depend on a visible activity.
Obsolete session actions and repeated Resume/Pause calls do nothing. Concurrent
saves persist one event. An action arriving at the deadline completes the timer
once instead of leaving a paused zero-second timer. Ending a timer removes the
ongoing notification; natural completion keeps its existing completion alert.

AlarmManager still schedules completion, so this does not add a polling service
or a new permission. Standard Android notification/channel permissions apply.
There is no database-schema or backup-format change.

Verification: the core tests and all 19 isolated phone repository tests pass.
Five new tests cover notification pause/resume accounting, obsolete actions,
concurrent saves, repository recreation, and actions at the completion deadline.
The phone tests were run through AndroidJUnitRunner directly, using the built
test APK rather than downloading Gradle's optional unified test platform host
plugin. The final APK builds and Android lint has no errors.

On the HONOR 600, the expanded notification's live countdown and three actions
were inspected. Pause switched to Resume and froze the remaining time. Resume
worked after killing the background application process. Finish selected idle
Focus; Discard kept Break selected. Both removed the ongoing notification and
the temporary breaks added no focus history. The owner's current 60/10-minute
saved durations were preserved. The centered countdown's layout bounds match
the ring center within one physical pixel.

Final layout checks confirmed all 31 dates in both five- and six-row months,
all twelve Year groups, and the period controls in the bottom reach area. Day
details expose Add at the bottom without an extra sheet expansion; Add/Cancel
works without saving. The app was left idle in Focus, the temporary test package
was removed, and no focus history was added or changed.

## Inline compact notification controls

The compact notification now embeds Pause/Resume, Save/Finish, and Discard icon
controls directly beside its mode and countdown. It uses a 48 dp RemoteViews
layout with DecoratedCustomViewStyle, shared between compact and expanded views.
The action row that required expansion is removed. Each icon has a 48 dp target
and a descriptive accessibility label, and reuses the existing immutable,
session-bound PendingIntent and guarded repository actions. System notification
text appearances preserve contrast against the phone's notification background.
The running countdown is a native Chronometer based on elapsed realtime; a
paused timer uses fixed remaining-time text.

The implementation follows Android's custom notification content API:
https://developer.android.com/develop/ui/views/notifications/custom-notification

The APK builds and Android lint has no errors. Compared the installed Focusmeter
notification and verified all three Pomodoro controls are visible on the HONOR
600 without expansion. Notification metadata confirms no expansion occurred.
The owner had an active focus session during this update: its original deadline
was recorded before installation and matched after reopening the updated app.
No timer action was pressed and the running session was preserved. Action
handling and persistence code are unchanged from the previously tested version.

## Demo history for visual review

`scripts/demo_history.py` creates synthetic history in the existing portable
backup format. It preserves genuine sessions, tags, and preferences from the
supplied original backup, and adds four clearly named Demo tags plus sessions
with the `demo-statistics-v1` source and ID prefix. Daily totals vary by weekday
and season; some days are empty, and some sessions include excluded pause time.
It generates only past events, skips conflicts with genuine history, and validates
IDs, references, timestamps, and non-overlapping intervals before writing a new
file. Import through Settings → Data → Restore while no timer is active.

```sh
python3 scripts/demo_history.py --base original-backup.json --output demo-backup.json --timezone Europe/Moscow --through 2026-12-18
```

To remove samples later, export the current app data and filter that current
backup, preserving any genuine work recorded since samples were loaded:

```sh
python3 scripts/demo_history.py --base current-backup.json --output cleaned-backup.json --remove
```

Import the cleaned file through the same restore flow. The removal also drops
unused Demo tags but retains them if genuine sessions refer to them. Never use
an old empty backup to remove samples after recording new genuine history.

The initial visual fixture contains 732 demo sessions and 29,790 focus minutes
across 2026 through December 18. The phone had no saved events or active timer
when this fixture was prepared. An original portable backup was saved outside
the repository; import preserved the original four tags and 60/10-minute
duration preferences. A generation/removal round trip reproduces the original
tags, sessions, and preferences exactly.

Notification controls now use matching blue vector outlines rather than font
glyphs, with consistent 2 dp strokes, rounded ends, 24 dp artwork, and existing
48 dp touch targets. Pause/Resume, checkmark, and X retain their original actions.

Verified the fixture through the app's validated restore flow and inspected
Week (670 minutes), Month (2,015 minutes), and Year (29,790 minutes) on the
phone. All 732 stored events have the demo source. Original tags and preferences
remain intact. Cleanup also preserves a simulated genuine event added after
seeding, including a Demo tag that event references. The APK builds and lint
has no errors. A temporary break confirmed the compact icon buttons are native
clickable ImageButtons and Discard works without expansion; it added no focus
record. The app was left on Month with no running timer, and the previous idle
Break mode was preserved.

## Fixed daily scale and circular notification buttons

Every progress bar now uses a fixed 12-hour daily scale in Week, Month, and
Year. A 3-hour day fills one quarter of its available bar height, 6 hours half,
and 12 hours the full height. Changing the selected period or its busiest day
does not change that scale. Heights cap at the chart limit while recorded time
and totals retain their original precision. Bar segments, empty-day markers,
and tag-color marks use sharp rectangular edges.

Notification controls have blue circular outlines inside their existing 48 dp
touch targets. Their order is Discard on the left, Pause/Resume in the center,
and Save/Finish on the right. The X artwork is reduced from a 12-unit to an
8-unit diagonal span with the same stroke width as the other icons, balancing
its visual weight. Circle borders include a bounded touch ripple.

Each vector icon is rendered explicitly at the same 24 dp size and device
density before being supplied to RemoteViews, so updates carry the current
artwork rather than depending on the notification host's inflated XML images.

The APK builds and Android lint has no errors. Live checks verified circular
outlines, the smaller X, left-to-right Discard/Resume/Finish order, and direct
Discard from the compact notification. Week, Month, and Year were inspected
with the existing demo data: four-hour days occupy one third of the available
bar height and all progress rectangles have sharp corners. The full month and
year still fit without scrolling. Month and year totals remain 2,015 and 29,790
minutes. Temporary breaks were discarded without adding focus history.

## Tag-colored focus and red breaks

The focus ring, dial handle, and primary Start/Pause/Resume button use the
selected tag's color. Untagged focus retains the original green. Breaks use
red for the ring and primary button independently of the pending focus tag.
During a session the color comes from its persisted tag ID; while idle it comes
from the valid pending selection. An archived pending tag falls back to No tag,
matching the tag that Start would assign. The tag picker's leading icon also
shows the selected tag color.

The clock and mode label use the same hue, darkened only as needed for readable
contrast on white. Filled-button icons choose the higher-contrast black or
white foreground. The ring stroke increases from 3 dp to 6 dp, with a slightly
larger handle; its radius, input band, and duration steps are unchanged.
There is no timer, history, database, or backup-format change.

Verification: the APK builds and Android lint has no errors. Live HONOR 600
checks covered untagged green focus, Reading green, Working purple, and red
breaks. A temporary Working session retained its assigned tag through Start,
Pause, Resume, and Discard. Dark icons remain clear on the pastel primary
buttons and white icons remain clear on red. The ring and centered clock were
visually inspected. The app was left idle in Working focus with saved 60/10-minute
durations and existing demo history unchanged.

## Start the next cycle from a completion notification

Natural completion now keeps an inline circular Play control in both compact
and expanded notifications. Focus complete offers Start break; Break complete
offers Start focus. The broadcast action starts the saved duration without
opening the activity. A new focus reuses the last focus tag when it still exists
and is not archived. No cycle starts automatically, and waiting after completion
adds no focus time.

The completed cycle's ID and last focus tag are persisted as new entries in the
existing state table. No Room schema or portable-backup-format change is needed.
Starting consumes the completion ID under the repository mutex; repeated taps,
old notifications, Skip, an in-app start, and backup restore cannot restart or
replace a newer timer. Completion alerts are posted inside the same synchronized
transition as alarm cancellation, so a late alert cannot overwrite a newer
session's notification. Refreshing an existing completion after process recovery
preserves its timestamp and does not sound or vibrate again. Dismissed completion
notifications are not reposted. An old-version completion that survives an app
update receives the new controls on first initialization.

Verification: all 19 core tests and 28 Android repository tests pass; the debug
app and test APK build, and Android lint has no errors. Nine additional device
tests cover both next-cycle modes, saved durations and tag reuse, waiting time,
process recreation, concurrent starts, stale controls, restored data, archived
tags, untagged sessions, and upgrading a pre-existing completion. Tests use an
isolated in-memory database. A user-data backup was saved before installing the
update; personal history, tags, and duration/alert preferences were preserved.
On the HONOR 600, a one-time five-minute break completed in the background after
normal process eviction. Both collapsed and expanded completion notifications
showed the circular Play control. Tapping Start focus in the collapsed version
started the saved 60-minute duration with the previous focus tag while the
launcher remained the foreground activity. The temporary focus was paused and
discarded; the app was left idle with the original 60-minute Today total. The
temporary test package was removed.

## Background deadline recovery and one-minute breaks

A notification clock could keep counting below zero while Honor suspended the
application. Exact-alarm permission was already granted on the affected phone;
logs showed the app entering the manufacturer's fast hibernation path. A running
countdown now has a `specialUse` foreground service tied to its existing silent
notification. It runs only while counting: Pause detaches the service while
retaining notification controls, and completion/discard stops it. No wake lock
is held for the duration of a session.

With precise-alarm permission, the deadline uses `setAlarmClock`, Android's
user-visible wake-from-idle alarm. This can appear in the system's upcoming-alarm
indicator. The elapsed clock remains the source of remaining time; a system
clock change rebuilds the wall-clock alarm deadline. Without permission, the
inexact fallback remains subject to Android delivery delays. Alarm intents have
session-specific URIs, and rescheduling retires the app's previous alarm,
including the older shared PendingIntent.

The notification now renders clamped remaining time as text. The foreground
service refreshes it once per second while the screen is awake; an autonomous
system Chronometer can no longer display negative overtime. Timer transitions,
notification refreshes, and alarm refreshes share the repository mutex, so a
late tick cannot overwrite Pause or completion. Android foreground notification
ownership is detached before removing an ended timer's notification.

Cold initialization finishes an overdue timer before scheduling a running
notification. Focus records retain exactly their planned active duration;
breaks add no focus history. Completion still offers a manual next-cycle Play
button. The break dial and saved-duration editor now accept 1–30 minutes, in
one-minute increments. Existing saved durations are preserved.

Verification: 19 core tests and 35 Android tests pass, and the APK build and lint
complete without errors. New regression checks cover cold-start overdue focus
and break completion, paused recovery, alarm refresh, simultaneous completion
and notification refresh, and locally inflated notification content at the
reported 2:14 overtime. They use isolated databases or local view inflation,
without starting a user's focus timer. The minimum-break tests cover the full
1–30-minute dial range and a one-minute override without changing defaults.

On the HONOR 600, Start created the foreground service, Pause stopped it while
keeping Resume available, and Resume recreated it. A one-minute break was then
tested with charging simulated as unplugged and the device's deep-idle test
command applied (observed state: `IDLE_MAINTENANCE`). Its completion notification
was posted 26 ms after the scheduled deadline. The ongoing notification and
foreground service were removed, with Start focus available and no automatic
next session. Temporary battery/idle test settings were restored. The previous
five-minute test break was discarded without adding focus history.

References:

- [Alarm scheduling and idle delivery](https://developer.android.com/develop/background-work/services/alarms)
- [Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types#special-use)
- [Foreground starts from notification actions and exact alarms](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
