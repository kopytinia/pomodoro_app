# Pomodoro app: product and design document

Version: 0.1 · 2026-12-18 · Status: draft for product review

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
and installed. No Android app has been built or installed for this project.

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
- During focus, provide two distinct actions: **End & save** and **Discard**.
- End & save records the actual focus time already spent, even if the planned
  duration has not elapsed. Discard excludes that session from saved history
  and progress statistics.
- Finished events can be edited: modify start/end times, delete an event, or
  add a missing event manually.

### Proposed screen content

- Current mode: Focus or Break.
- Large remaining-time display and a simple progress indicator.
- Duration controls while idle.
- Optional tag selector for focus.
- One primary Start focus / Start break button while idle.
- Separate End & save and Discard controls while focus is running.
- A short summary of today's recorded focus time.

“Break duration” is the interpretation of the original request's “pause length.”
Pausing and resuming an individual countdown is a separate open decision.

### Proposed session lifecycle

| State or action | Result |
| --- | --- |
| Idle → Start focus | Create one active session and begin the selected duration. |
| Focus reaches zero | Save the session once, issue the configured alert, and wait. |
| End & save | End now, save actual elapsed focus time, cancel the pending alert, and wait. |
| Discard | Cancel this session and its pending alert; save no focus event. |
| Waiting after focus | Offer Start break; also allow choosing focus again. |
| Break reaches zero | Issue the configured alert and wait for a manual action. |
| End break early | Stop the break without adding focus time. |

No transition starts another countdown automatically. Proposed initial durations
are 25 minutes for focus and 5 minutes for a break. Both are editable and
remembered; a future preference change affects the next session, not an already
running session. Only one timer can be active at a time.

### Proposed reliability requirements

- Locking the phone, changing pages, and switching apps do not reset the timer.
- Returning to the app shows the correct remaining time.
- A persisted active session and an Android alarm support recovery when the app
  process is recreated. The visible countdown is calculated from a deadline.
- Finishing through the UI or an alarm produces at most one saved focus event.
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

### Proposed first visualization

- One upright bar per day; total height represents recorded focus duration.
- Colored segments show the contribution of each tag. Untagged time has its own
  neutral color. Color is supplemented with text labels and exact durations.
- All bars in the selected period share a linear scale. Display the scale and
  exact values; do not imply that heights in independently scaled periods are
  directly comparable.
- Days with no focus remain visible as an empty baseline marker.
- Week view contains seven daily bars. Month view contains every date. Year view
  groups daily bars by month, using a scrollable layout to keep days selectable.
- The period selector supports Week / Month / Year and moving to earlier or
  later periods. The screen also shows the period's total focus duration.
- Tapping a day shows its total, tag breakdown, and saved focus events. This is
  also the entry point for adding or editing history.

Themes receive the same daily totals and tag breakdown. Forest and jar artwork
must not change stored events or how time is counted. The proposed initial theme
system supports selecting built-in themes. Whether users should also be able to
create or import their own themes is an open decision. The rectangles theme is
the only theme required for version one.

### Proposed counting rules

- Count recorded focus time, including manually added events and sessions ended
  using End & save. Breaks and discarded sessions do not contribute.
- Edits immediately update all relevant daily totals and period views.
- A session crossing midnight contributes the relevant portion to each day.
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

**Proposed settings groups**

| Group | Controls |
| --- | --- |
| Timer | Default focus and break durations. |
| Tags | Create, rename, color, and archive tags. |
| Alerts | Independent sound and vibration switches, system sound picker, preview. |
| Progress theme | Rectangles initially; additional built-in themes later. |
| Data | Export backup, restore backup, last successful export time. |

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

The app works offline. A backend, account, subscription, and automatic multi-device
synchronization are not required for the first version. Android's normal device
storage protection remains in place; add no custom encryption layer.

### Proposed portable backup

- Export a plain, versioned **JSON file** containing all saved focus events,
  tags (including archived tags), app settings, and a format version.
- Include event IDs, timestamps, and provenance so restore preserves history.
- Export a consistent snapshot. Explain if a running timer is excluded; do not
  silently export a partly written event. Proposed rule: active countdowns are
  excluded, while completed history and settings are included.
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
4. End focus early with End & save and see its actual duration in statistics.
5. Discard a focus session and verify no focus time is added and no stale alarm fires.
6. Add, edit, and delete history, including a session crossing midnight; verify
   that affected day bars and period totals update correctly.
7. Swipe left from Timer to Settings and right from Timer to Statistics.
8. Inspect week, month, and year views, including empty days and untagged time.
9. Export history, tags, and settings; restore into a fresh app installation and
   verify matching data. Corrupt or unsupported backups do not damage existing data.
10. Verify the app's primary flow with notification permission denied and with
    system sound/vibration disabled, without crashes or misleading status.

## 9. Remaining product decisions

- Is pause/resume within an active focus session needed? If yes, exclude paused
  time from focus totals and preserve the individual active intervals.
- Do breaks need editable event history, or are editable focus events sufficient?
- Should any daily focus goal influence the visualization, or should the first
  version display time without a target? No target or penalty is assumed yet.
- Review the proposed navigation interpretation, daily time-zone grouping,
  overlap rule, and replace-only restore behavior.
- Does a custom theme mean selecting a built-in theme, or should users also be
  able to create or import their own? The architecture should keep that path open.
- Choose the visual direction: colors, typography, spacing, and bar styling.
  Forest and jar themes remain future artwork rather than first-version promises.

Next deliverable: a visual mockup of the three main pages using the rectangle
theme, before implementing the Android app.
