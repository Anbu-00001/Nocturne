# Redesign plan: fewer words (23 Dec 2026)

Status: approved and built on 23 Dec 2026 (steps 2 and 4 to 6 below), not yet on the phone: it waits for Google Pay to pass with the build installed that evening. Step 3 is undecided. What was built is in [PHASES.md](PHASES.md). Mock-ups with sample data: https://claude.ai/artifact/G6UKCFkZNqGrAhY3BvvSAm

## What the evidence says

- The app holds about 3,260 words in 317 sentences or labels of three words or more. The check-in and Rhythm text alone is 651 words.
- Opens per week from the first install: 27, 6, 5, 6, 2, 3, 1, 0, 1.
- Answers went the other way. Of the 62 recorded nights from 5 Sept to 8 Nov, 2 have your times. Of the 13 from 9 to 21 Nov, once "About right" and the widget existed, 11 do: 7 tapped, 4 typed. The history cannot say whether the taps came from the widget or the app.
- So one tap worked and reading did not. The widget is the product; the app is where you go when it is wrong.
- 36 of 75 nights had low confidence (under 0.4). Uncertainty has to be visible without a sentence each time.

## The idea: one shape

A night is a ribbon from 18:00 to 12:00 with sleep as a solid block.

- **Soft edges**: estimated. The wider the blur, the less sure.
- **Crisp edges**: you said so.
- **Dark nicks**: phone used during the night.

Last night is one large ribbon, a week is seven, a month is twenty-eight stacked, so a drifting schedule shows as a drifting edge. The widgets use the same shape. A sleepless night is an empty track. Sleep outside 18:00 to 12:00 (eight nights on record ended after 12:00) widens the scale to noon to noon for that view.

## Screens: five tabs become two

| Now | Becomes |
|---|---|
| Last night, Tonight | **Night**: last night until the evening window opens, then this evening |
| Patterns | **Month**: ribbons, one length, one onset range; the statistics behind "Details" |
| Settings | An icon. "All working", or the one thing that is not |
| Focus | A row in Settings (one block was ever recorded by 10 Nov) |
| Gap cards | "Details" only; no card above the screen |

- **Morning**: length, times, ribbon, "Right" and "Fix".
- **Evening**: "How was today?", then light as low, medium or high against the 10 lux line. Colours turn from violet to dim amber when the evening window opens.
- **Explanations**: each figure in Details keeps its limits and sources behind an info tap. Nothing about uncertainty is deleted, only moved.

## Widgets

| Size | Shows |
|---|---|
| 4x1 | Length, ribbon, tick, pencil |
| 2x2 | Length, times, ribbon |
| 4x2 | Seven ribbons |
| 4x2, unsure night | "Asleep from?" and two times to tap |

One provider picks the layout by size (`RemoteViews(Map<SizeF, RemoteViews>)`, API 31; the 4x1 layout below that). Ribbons are small bitmaps drawn at the widget's own size. After a tap the tick becomes "Undo" until the next redraw. The app offers to place the widget itself (`requestPinAppWidget`, API 26, if ColorOS supports it).

## New behaviour

1. **"Which looks right?"** On an unsure night the model already works out a second-best answer (`rivalOnsetTs`, `rivalWakeTs`) and never shows it. Offer both. This also guards against tapping "Right" out of habit. Needs two nullable columns (schema 11).
2. **Fix by dragging.** Drag an edge of the ribbon. It catches on moments the phone was really used, so most corrections are one drag, not two clock dials. The dials stay for exact times.
3. **Speak only on change.** Month shows a sentence only when the shift detector finds a lasting shift.
4. **Silent when healthy.** Harvester, classifier and sync details move to Advanced. A fault shows as one line with one button.

## Tested on your history and rejected

- **"Later than usual" headlines.** Onset varied by about 2.5 h (standard deviation) over the last 28 nights, and nights split almost evenly over every later, earlier, longer and shorter combination. It would be noise.
- **Bedtime counted back from your usual wake.** Only 9 of the last 25 Sunday to Thursday nights ended within 45 minutes of the median wake.
- **Sleep score, streaks, hormone readings, extra reminders.** A score claims certainty the data lacks; the rest nag or claim what is not measured.

## Word budget

- At most 25 words on Night, Month and Settings, not counting numbers, day letters and hour labels.
- At most 8 words in any string on those screens. Longer text only in Details, info sheets, onboarding and delete confirmation.
- `ToneAuditTest` enforces the second rule, so the words cannot creep back.

## Plain words

harvest: save. Sleep onset: fell asleep. Median: usual. Standard deviation: spread. Social jetlag: weekend shift. Glance: quick look. Sampler: light sensor. Battery optimisation: battery saver. IS, IV, RA, CFI and CPD appear only in Details and exports.

## Must be fixed whatever the design

- **Onboarding is untrue.** It says "Nothing leaves the phone: the app has no internet permission". Wi-Fi sync added that permission in October. New text: "Your data stays on this phone and your paired laptop."
- **The regularity index is misdescribed.** The text calls 0 "no pattern" as if it were the floor; the index can go below 0.
- **A reinstall would erase the laptop's history.** `rebuild_buckets` deletes and rebuilds both history buckets from the phone, so the first sync from an empty phone wipes them. Change it to keep nights and sessions older than the phone's first. A copy was saved on 23 Dec in `~/.local/share/nocturne-backup/2026-12-23` (75 nights, 9,600 sessions).
- **Restore.** Import those nights, estimates still marked as estimates, so Month is not empty. The raw events, light samples and check-ins went with the app and cannot be rebuilt; Android itself keeps about 10 days of events. One typed night looks like a slip and should be checked: 14 Nov, 07:20 to 07:44.

## Order of work

1. **Google Pay first.** It worked again after every app you built was removed, Nocturne and ZAlarm included, so the trigger is one of them or something they share. Google blocks payments when a downloaded app has accessibility access switched on. Nocturne and ZAlarm declare no accessibility service; ORCA, SheSafe and ContextLens do. Install Nocturne alone and test Google Pay before any of the others goes back.
2. Safe sync and restore, with tests.
3. A non-debug build signed with your own key, so the installed app is not marked debuggable. Whether that matters to Google Pay is unknown. It gives up the debug receiver and database copies over USB.
4. Ribbon, Night and Month.
5. Widgets, then "Which looks right?" and drag to fix.
6. Settings, word budget test, onboarding text.
7. Install, open Google Pay, wait a day, open it again. If it blocks, remove Nocturne and note the exact message.

## Checks

- Every existing test, plus: ribbon geometry over midnight, empty and sleepless nights, each widget size inflated, sync from an empty phone keeping old nights, schema 10 to 11.
- Screenshots of each screen at the A18's size and at 200% font.
- Success after two weeks: at least 10 of 14 nights answered, and Google Pay still working.
