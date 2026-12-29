# Pomodoro app: product and design document

Version: 0.7 · 2026-12-18 · Status: first implementation in development

This document records the owner's requirements and a proposed first version.
Sections marked **Confirmed** capture explicit requests. Sections marked
**Proposed** describe implementation or product choices that can be revised.
Open decisions are collected at the end.

## 1. Purpose and scope

**Confirmed**

Build a personal, open-source Android Pomodoro app. The owner defines behavior
and visual design; the coding assistant handles implementation and verification.
Reading or writing code is optional for the owner. Explain changes through their
purpose, visible behavior, and verification results.

The app combines a focus timer with a satisfying visual record of time spent.
Support for many Android versions or devices is not a priority. The current test
device is a HONOR 600, model VKJ-NX9, running Android 16 / API 36, with a
1264 × 2728 physical display. Layouts must respect system insets and display
scaling rather than treating physical pixels as layout units.

Installing additional apps or toolkits on the laptop or phone requires the
owner's permission. GitHub CLI and Android Platform-Tools are already approved
and installed. The owner has also approved JDK 17, Android command-line SDK/build
tools, and Gradle/library downloads. Installing the app or test package on the
phone required separate permission, which the owner has now granted for this
development build, its temporary test package, and device checks.

### Visual style and copy

**Confirmed**

- Use a minimal interface, especially on Timer. Remove slogans, motivational
  sentences, decorative headlines, and instructions that repeat visible controls.
- Use pure white backgrounds and black general text. Neutral gray is for borders
  and secondary values. General primary controls and untagged focus use green;
  the timer uses its selected tag color for focus and red for breaks.
- Text must convey a value, a state, an action, a constraint, or a consequence.
  Keep factual errors and data-replacement warnings concise.
- Settings use compact expandable branches rather than large explanatory cards.

## 2. Three main pages

**Confirmed**

- Timer is the main page and the initial screen.
- A left swipe from Timer opens Settings.
- A right swipe from Timer opens Statistics.

**Proposed interpretation of gestures**

The physical page order is **Statistics — Timer — Settings**. “Left swipe” means
moving a finger left, revealing the page to the right. Return swipes go back to
Timer. The page sequence does not wrap at either end.

Small, labeled navigation controls also allow tapping a destination. Editing an
event, managing tags, or picking a sound uses a sheet or dialog within these
pages, keeping exactly three top-level pages.

## 3. Timer page

### Confirmed behavior

- The user can set focus duration and break duration independently.
- Every focus session and every break must be started manually.
- A focus session can have **one optional tag**, such as Reading, Working,
  Pet-projecting, or Studying.
- The user can define their own tags.
- Both focus sessions and breaks support **Pause** and **Resume**.
- During a running or paused period, show three icon controls: Pause/Resume,
  Discard (X), and Save & continue (checkmark).
- Save & continue records the actual focus time already spent, even if the planned
  duration has not elapsed. Discard excludes that session from saved history
  and progress statistics.
- Finished events can be edited: modify start/end times, delete an event, or
  add a missing event manually.

### Proposed screen content

- Current mode: Focus or Break.
- Large remaining-time display and a 6 dp progress ring.
- Focus uses the selected tag's exact color for the ring, handle, and primary
  Start/Pause/Resume button. Untagged focus uses the existing green. Breaks use
  red independently of any selected focus tag.
- Timer text uses a readable darker shade of the same hue when a tag is pale.
  Primary button icons use whichever of black or white gives better contrast.
  Starting, pausing, and resuming retain the active session's assigned color.
- Center the remaining-time digits themselves in the ring. Position the mode
  and status above them, and the optional tag/reset control below; these labels
  must not shift the clock.
- Duration controls while idle.
- Optional tag selector for focus.
- Idle: two bottom icon controls, Start (play) and Skip (next).
- Running or paused: X (discard), Pause/Resume, and a checkmark (save/finish and
  continue). Keep accessible action labels without visible button text.
- Remove the top Focus/Break selector. Show the current mode as a small label
  inside the ring; use Skip to change modes while idle.
- One compact Today row at the top with recorded focus time in whole minutes
  (rounded down, including `0 min`). No greeting or page slogan.
- The circular timer fills the available content width, up to 340 dp. Use a
  48 dp tag selector below it. Center the 112 dp Start button on the screen;
  place the less-used 64 dp Skip button on its right. Keep the content near the
  top and the actions near the bottom with less unused space.
- Running controls use an 88 dp Pause/Resume button and 80 dp side buttons so
  all three remain comfortably visible together. Small viewports can scroll.

“Break duration” is the interpretation of the original request's “pause length.”
Pausing an active focus session is a separate control from starting a break.

### One-time duration dial

**Confirmed**

- Before starting a period, use a circular slider around the countdown to change
  the next period's duration once. Focus uses **5 minutes to 2 hours** in
  **5-minute steps**. Breaks use **1–30 minutes** in **one-minute steps**.
- The override applies to the selected focus session or break without changing
  saved duration preferences. A running or paused session cannot be resized.

**Interaction**

- Use a 270-degree arc with separate minimum/maximum endpoints, short step ticks,
  and a draggable handle in the timer color. The center immediately shows the selected time.
- Touching or dragging the ring adjusts time. Swiping through the middle still
  changes pages. Suspend dial input during page transitions, and ignore initial
  touches in the gap between the endpoints.
- Show a small “Next only” state and reset control when a one-time value is set.
  Reset returns to the saved value. Skip changes Focus/Break and clears an unused override.
- Starting successfully consumes the override. Later periods use their saved
  defaults; manual starts remain required.
- Saved defaults outside the dial's range/grid remain valid. Show “Saved default”
  without a misleading handle position until the user chooses a dial value.
- After starting, the ring becomes the existing progress indicator. Screen-reader
  adjustment and arrow keys use the same mode-specific increments as touch.

### Proposed session lifecycle

| State or action | Result |
| --- | --- |
| Idle → Start focus | Create one active session and begin the selected duration. |
| Pause focus | Freeze remaining time, close the current active interval, and cancel the pending completion alert. |
| Resume focus | Continue the same session and tag with the saved remaining duration; open a new active interval and schedule its completion alert. |
| Focus reaches zero | Save once, issue the alert, and select Break without starting it. |
| Save & continue, running or paused | Save active focus intervals, cancel the alert, and select Break; finishing a break selects Focus without adding focus history. |
| Discard (X) | Cancel the session and alert; record nothing and keep the same mode. |
| Skip while idle | Select the other mode, clear the unused duration override, and wait for Start. |
| Waiting after focus | Show Start for Break; Skip returns to Focus. |
| Break reaches zero | Issue the alert and select Focus without starting it. |
| Finish break early (checkmark) | Stop the break, add no focus time, and select Focus. |

No transition starts another countdown automatically. Proposed initial durations
are 25 minutes for focus and 5 minutes for a break. Both are editable and
remembered; a future preference change affects the next session, not an already
running session. Only one timer can be active at a time. The selected mode is persisted separately
from preferences and survives reopening the app. New break-duration settings use
a 1–30 minute range; existing imported legacy defaults are not silently rewritten.

Pausing never starts a break or another session. Resuming always requires a user
action. Proposed counting rule: paused time is excluded from all focus totals.
For example, focus from 09:00 to 09:10, pause until 09:15, then focus until 09:30
records one session with 25 minutes of focus across a 30-minute overall span.
A session with no active elapsed time adds no focus event.

### Notification controls

- While a focus session or break is running or paused, show a silent ongoing
  notification with its mode, remaining time, and three inline icon controls:
  Pause/Resume, checkmark (Save & break or Finish), and X (Discard). All controls
  must be visible and clickable in the compact notification without expansion.
- Give each icon a 48 dp touch target and an accessible action description.
  Keep the same compact controls when expanded, without a second action row.
- Use circular blue outlines, with a smaller X on the left, Pause/Resume in
  the center, and Save/Finish on the right, matching the in-app control order.
- Actions operate without opening the app. Saving selects the next mode but
  does not start it. Discard keeps the same mode and records nothing.
- Bind each action to its session ID. Ignore actions from earlier sessions,
  and make repeated or simultaneous saves harmless.
- Remove the ongoing notification when the session ends. Natural completion
  shows a completion alert with a circular Play control: Start break after focus,
  or Start focus after a break. It works in the compact notification without
  opening the app. Use the saved duration for the next mode and retain the last
  focus tag if it is still available and unarchived. Waiting time is not counted.
- Completion never starts the next cycle automatically. Persist a completion
  token so the action survives process recreation; consume it once, and invalidate
  it on an in-app start, Skip, or restore. Repeated taps and obsolete notifications
  cannot replace an active timer or restart one that has been discarded.
- Preserve the completion alert's sound/vibration settings. Timer controls have
  their own silent notification channel and use the existing notification permission.
- A running countdown uses a foreground service tied to its ongoing notification.
  Pause and completion stop that service; a paused notification remains available.
  Remaining time is clamped at zero and refreshed while the screen is awake,
  rather than using a notification clock that can continue into negative time.
- With precise-alarm permission, schedule the deadline as a user-visible alarm-clock
  event so Android can wake from idle for it. Cancel it on Pause/Discard/completion,
  and recompute its wall-clock deadline after a clock change using elapsed time.
  Without that permission, the fallback alarm can still be delayed by Android.

### Proposed reliability requirements

- Locking the phone, changing pages, and switching apps do not reset the timer.
- Returning to the app shows the correct remaining time.
- A paused focus session stays paused after locking the phone, changing pages,
  or restarting the app process. Preserve its remaining time and active intervals.
- A persisted active session and an Android alarm support recovery when the app
  process is recreated. The visible countdown is calculated from a deadline.
- Loading an overdue session finishes and saves it once before publishing a
  running notification. Delivery delay never adds time beyond its planned focus
  duration, and no subsequent cycle starts by itself.
- Finishing through the UI or an alarm produces at most one saved focus event.
- Ignore obsolete completion alarms after pause, resume, save, or discard. If
  a timer has already reached zero when Pause is pressed, finish it once rather
  than creating a paused, already-completed session.
- Reboot and clock-change recovery must have an explicit, tested behavior before
  release. Until that behavior is agreed, do not claim uninterrupted operation
  across a reboot or after the user force-stops the app.
- Permission-denied states explain what is needed for alerts and permit retrying.

## 4. Statistics and visual progress

### Confirmed behavior

- Show progress over a week, month, or year.
- A visual object represents one calendar day, and its length or height reflects
  focus time on that day.
- The first version uses rectangles of different colors and lengths.
- Make the progress visualization replaceable with user-selectable themes.
- Possible later themes include a forest, where each tree represents a day and
  grows with focus time, and jars whose liquid level reflects focus time.
- The final artistic appearance has not been chosen.
- The app uses a **light appearance by default**, independently of the phone's
  system theme. This applies to every page, dialog, launch screen, and system bar.

### Proposed first visualization

- One upright bar per day; total height represents recorded focus duration.
- Colored segments show the contribution of each tag. Untagged time has its own
  neutral color. Color is supplemented with text labels and exact durations.
- All daily bars use the same fixed linear scale: 12 hours fills the available
  bar height, 6 hours fills half, and 3 hours fills one quarter. This applies to
  Week, Month, and Year, regardless of the period's busiest day. Displayed height
  is capped at 12 hours; exact recorded durations and period totals remain intact.
  Keep exact values and tag breakdowns in the day details sheet.
- Use sharp rectangular corners on bars and tag segments, including empty-day
  markers; do not round the progress rectangles.
- Days with no focus remain visible as an empty baseline marker.
- Week view contains seven daily bars. Month view is a Monday-first calendar
  grid with four to six rows that fits entirely above bottom navigation. Year
  view is a compact three-column, four-row arrangement of monthly bar groups;
  tapping a month opens its calendar. None of these overview pages scroll.
- The period selector supports Week / Month / Year and moving to earlier or
  later periods. The screen also shows the period's total focus duration.
- The main page shows only Week / Month / Year, period navigation, total minutes,
  and the visualization. Omit the repeated page heading, Recorded focus title,
  scale caption, global tag legend, Today button, and inline session management.
  Tapping the period title returns to the current period.
- Keep period navigation and Week / Month / Year at the bottom, above the app's
  navigation bar. The progress display occupies the space above them. In day
  details, keep the Add control at the bottom of the sheet as well.
- Tapping a day opens a details sheet with its total, tag breakdown, and saved
  focus events. Add, edit, and delete history remain available there.

Themes receive the same daily totals and tag breakdown. Forest and jar artwork
must not change stored events or how time is counted. The proposed initial theme
system supports selecting built-in themes. Whether users should also be able to
create or import their own themes is an open decision. The rectangles theme is
the only theme required for version one.

### Proposed counting rules

- Count recorded focus time, including manually added events and sessions ended
  using Save & continue. Breaks, paused time, and discarded sessions do not contribute.
- Edits immediately update all relevant daily totals and period views.
- A session crossing midnight contributes each active interval's relevant portion
  to each day. Paused intervals contribute nothing on either day.
- Store timestamps as absolute instants. Calendar grouping uses the phone's
  current local time zone, so travel can change which day a boundary event falls
  into; this is a proposed rule to review.
- Sum elapsed time before rounding for display.
- Prevent overlapping focus intervals from being saved or imported, so the same
  elapsed minute is not counted twice. Explain conflicts before changing data.

## 5. History editing and tags

**Confirmed:** add, edit, and delete finished events; define tags; allow one
optional tag per focus session.

**Proposed**

- Event form: start date/time, end date/time, optional tag, and computed duration.
- For a session with pauses, show editable active intervals in an expandable
  section. Editing the session start/end adjusts its first/last active boundary
  only when valid; reject changes that would leave intervals out of bounds,
  reversed, or overlapping. Preserve pause exclusions. A manually added event
  defaults to one uninterrupted active interval.
- End must be after start, and finished events cannot extend into the future.
- Preserve event identity when editing; statistics are derived from events.
- Distinguish timer-completed, ended-early, and manually entered records.
- Tag management supports creating, renaming, choosing a color, and archiving.
- Renaming a tag updates its displayed name in history. Archived tags remain
  visible on historical events but are hidden from the normal selection list.
- Deleting a saved event requires an explicit delete action with a confirmation.

Whether breaks also need an editable event history remains open. Focus history
is required in the first version; break history is not yet a confirmed requirement.

## 6. Settings page

**Confirmed**

- Configurable focus and break durations.
- End-of-timer feedback: **system sounds and vibration** in the first version.

**Settings hierarchy**

Branches start collapsed. Expanding one top-level branch collapses the previous
one. Child rows are indented with a tree guide, and branch headers show current
values. Archive management is a nested branch under Tags.

| Group | Controls |
| --- | --- |
| Timer | Focus and break duration rows; each opens its own editor. |
| Tags | Create, rename, color, and archive tags; nested archived tags. |
| Alerts | Sound/vibration switches, system tone, notification and exact-alarm status. |
| About | Version, appearance, current progress theme, and license. |
| Data | Export backup and restore backup. |

Use the system's notification and sound controls where applicable. Explain when
notification permissions, channel settings, or Do Not Disturb affect feedback.
Custom audio files are deferred beyond the first version.

## 7. Data storage and transfer

**Confirmed:** storage implementation is delegated to the coding assistant. Data
must be easy to move to a new phone or restore after a reset. No application-level
encryption is requested.

### Proposed implementation choice

Use **Room over SQLite** for local structured storage. Keep saved focus events,
tags, settings, and recoverable active-timer state locally. Keep visualization
themes separate from the event model. Define versioned database migrations so
app updates preserve existing history.

Saved focus events retain their active intervals so pauses remain excluded after
editing, day-boundary splitting, or restoring a backup. Active-timer state also
records whether it is running or paused and the saved remaining duration.

The app works offline. A backend, account, subscription, and automatic multi-device
synchronization are not required for the first version. Android's normal device
storage protection remains in place; add no custom encryption layer.

### Proposed portable backup

- Export a plain, versioned **JSON file** containing all saved focus events,
  tags (including archived tags), app settings, and a format version.
- Include event IDs, timestamps, active intervals, and provenance so restore
  preserves history and paused-time exclusions.
- Export a consistent snapshot. Explain if a running or paused session is
  excluded; do not silently export a partly written event. Proposed rule:
  unfinished sessions are excluded, while completed history and settings are included.
- Use Android's file picker to save to a location selected by the user, such as
  local storage or an available cloud document provider.
- To survive a phone reset, the user must copy the file off the phone or save it
  to cloud storage before resetting. A local database alone does not provide this.
- On the new phone, install the app, choose Restore backup, and select the file.
- Validate format, supported version, timestamps, tag references, and overlaps
  before applying changes. A failed restore leaves existing data unchanged.
- Proposed initial restore mode: preview event count and date range, then replace
  saved history and settings only after confirmation. It is not a merge operation.
  Cancel active countdowns as part of a confirmed restore and recompute statistics.
- Sound identifiers may differ between phones. Restore other preferences and
  fall back to the new phone's default system sound if the old sound is unavailable.

Automatic scheduled backups can be considered later. History exports are user
data and must never be committed to the public source repository.

Technical references:

- [Room local database guidance](https://developer.android.com/training/data-storage/room)
- [Android document export/import](https://developer.android.com/training/data-storage/shared/documents-files)
- [Android alarm behavior](https://developer.android.com/develop/background-work/services/alarms)

## 8. First-version acceptance scenarios

1. Configure focus and break durations; restart the app and see them preserved.
2. Create a tag, start focus with it, lock the phone, and receive the configured
   alert when the timer ends. Return to exactly one saved focus event.
3. Finish a focus session or break and verify that no next timer starts by itself.
4. End focus early with Save & continue and see its actual duration in statistics.
5. Discard a focus session and verify no focus time is added and no stale alarm fires.
6. Add, edit, and delete history, including a session crossing midnight; verify
   that affected day bars and period totals update correctly.
7. Swipe left from Timer to Settings and right from Timer to Statistics.
8. Inspect week, month, and year views, including empty days and untagged time.
9. Export history, tags, and settings; restore into a fresh app installation and
   verify matching data. Corrupt or unsupported backups do not damage existing data.
10. Verify the app's primary flow with notification permission denied and with
    system sound/vibration disabled, without crashes or misleading status.
11. Pause focus, wait, lock and reopen the phone, then resume. Verify that the
    countdown stayed frozen, no completion alert fired while paused, and only
    active time is counted. Repeat Save & continue and Discard while paused; verify
    correct totals and no stale alerts. Check a pause that spans midnight and
    confirm the same totals after editing and backup/restore.

## 9. Remaining product decisions

- Do breaks need editable event history, or are editable focus events sufficient?
- Should any daily focus goal influence the visualization, or should the first
  version display time without a target? No target or penalty is assumed yet.
- Review the proposed navigation interpretation, daily time-zone grouping,
  overlap rule, and replace-only restore behavior.
- Does a custom theme mean selecting a built-in theme, or should users also be
  able to create or import their own? The architecture should keep that path open.
- Refine the light visual direction: colors, typography, spacing, and bar styling.
  Forest and jar themes remain future artwork rather than first-version promises.

The owner has authorized implementation. The first implementation uses the
rectangle theme across the three main pages. See [development notes](development.md)
for build and verification status; further visual refinement follows device review.
