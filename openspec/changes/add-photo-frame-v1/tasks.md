# Tasks

## 1. Build bootstrap

- [x] 1.1 Bootstrap the Gradle 9.9.4 wrapper as in design D1, checking the distribution's SHA-256. Create `:core` (Kotlin JVM plugin 2.2.10, `-Xjdk-release=1.8`, Java `release 8`) and `:app` (AGP 9.5.3, built-in Kotlin, minSdk 27, targetSdk 27, compileSdk 36, release `local.photoframe`, debug suffix `.debug`). Verify:
  - `./gradlew assembleDebug` succeeds;
  - a deliberate JDK 9+ call in `:core` (for example `List.of`) fails to compile and is then removed.
- [x] 1.2 Add `.gitignore` (build output, `local.properties`, keystores), and set `sdk.dir` and the Gradle JDK through `local.properties` and `gradle.properties` so that the build doesn't depend on the shell environment. Verify: `./gradlew assembleDebug` succeeds from a shell without `JAVA_HOME` or `ANDROID_HOME` set.

## 2. Verify the device and the inputs

- [x] 2.1 Write `scripts/device/inspect.sh` and run it on the connected tablet. It reports:
  - Android version and security patch level;
  - `adb` authorisation state;
  - accounts and users;
  - the current device owner;
  - mounted volumes with their filesystem;
  - whether a secure lock screen (PIN, pattern or password) is set, which must be removed before provisioning (design D7);
  - Wi-Fi bands.

  Record the output in `docs/device-facts.md`. Verify: every item is listed, with none left unknown.
- [x] 2.2 **Removal gate.** With the owner's go-ahead for provisioning (and separately for a factory reset, if `dpm` demands one), install an empty `android:testOnly` device admin with `adb install -t`, set it as device owner, and remove it with `dpm remove-active-admin`. Verify: `dumpsys device_policy` shows no owner afterwards. If removal fails, stop here and re-plan recovery with the owner. Task 2.3 doesn't start until this passes.
- [x] 2.3 **Kiosk spike.** Run a throwaway `android:testOnly` spike APK, installed with `adb install -t` and provisioned as device owner. Record each of the following in `docs/device-facts.md`:
  - removable-root detection (D5);
  - the self-granted storage permission, with no prompt;
  - `setKeyguardDisabled` accepted;
  - the HOME alias plus lock task surviving a reboot;
  - the time between boot and card mount, compared with when the app starts;
  - `lockNow()` turning the screen off inside lock task mode;
  - the screen turning on again by itself after a 30-minute wait (the idle case that power saving could break).

  The owner chose this short form on 2026-12-16. Steps that the emulator rehearsal already proved, and that plain Android behaviour decides, are not repeated on the tablet: repeated short night cycles, and the crash-at-start recovery with `adb install -r -t`.

  Choose the D8 primary approach or the fallback, and update the kiosk spec in this change if the fallback is chosen. Then remove the spike as device owner, uninstall it, and delete the spike code. Verify: `dumpsys device_policy` shows no owner, the spike is no longer installed, and Home opens the stock launcher.
- [x] 2.4 (Changed by D-020: fixtures in the layout of real exported photos, not the photos themselves.) Get at least 6 real exported photos with their metadata: a named person, two people, an accented name, a hierarchical keyword, no keywords, and a photo without a capture date if one exists. Store generated fixtures in their layout under `core/src/test/resources/fixtures/exports/` and dump their XMP and EXIF with a script in `scripts/fixtures/`. Verify: the dump shows the person keywords in `dc:subject`, the date in EXIF `DateTimeOriginal`, and orientation 1. If not, revise design D4 before group 6.
- [x] 2.5 With the owner's approval, install the Android emulator and `system-images;android-27;default;arm64-v8a`, and create an API 27 virtual device with a 1280×800 screen and an SD card image, started by `scripts/dev/emulator.sh`. Verify: `adb devices` lists it and the card shows as removable. If it doesn't boot or the card isn't removable, record that, and use the fallback from design D12 for the instrumented tests in later groups: run them on the tablet before provisioning.

## 3. Quality gates and signing

- [x] 3.1 Configure Android Lint (warnings as errors, no baseline, the expired-target-SDK check suppressed with its reason) and ktlint 1.8.0 through a detached Gradle configuration, both wired into `./gradlew check`. Verify:
  - `./gradlew check` passes on the scaffold;
  - it fails when a ktlint violation is introduced on purpose;
  - ktlint parses Kotlin 2.2 syntax. Otherwise apply the D1 fallback.
- [x] 3.2 Add release signing as in design D12, with a clear build error when the properties are missing. Create the keystore with the owner, outside the repository, and have the owner confirm the backup. Verify:
  - `./gradlew assembleRelease` produces an APK signed with that key (`apksigner verify --print-certs`);
  - the build fails with the expected message when the properties are removed;
  - the debug and release builds install side by side.
- [x] 3.3 Add `scripts/dev/build.sh`, `scripts/dev/check.sh` and `scripts/device/install.sh`. Write `docs/development.md` with the build, test, single-test, lint and install commands and the two-module layout. Verify: each command in `docs/development.md` runs as written.
- [x] 3.4 Wire the `:core` test sources and test resources into the `:app` instrumented tests so every `:core` suite also runs on API 27 (design D2), and add a rule that `:core` tests load fixtures only as classpath resources. Verify: a sample `:core` test that reads a classpath fixture passes under `./gradlew :core:test` and under `./gradlew connectedDebugAndroidTest` on the emulator, or on the tablet under the 2.5 fallback. From then on, every later group runs its `:core` suites on API 27 as part of its own verification.

## 4. Diagnostics

- [x] 4.1 Implement the structured logger in `:core` (JSON line format, levels, event names, fields, relative photo paths only). Verify with unit tests for the line format, escaping, and the rule that keywords and captions are never written.
- [x] 4.2 Implement the logcat and rotating file sinks in `:app` (5 × 1 MB, oldest first, a bounded queue that drops `debug` first) and the uncaught-exception handler. Verify with an instrumented test that writes more than 5 MB and checks that the total stays within 5 MB and keeps the newest entry.
- [x] 4.3 Add `scripts/device/pull-logs.sh`. Verify with a release build that it copies the log files to the Mac.

## 5. Configuration file

- [x] 5.1 Implement the RFC 8259 JSON parser in `:core`, keeping the position of each value. Verify with unit tests that include the RFC conformance cases (valid and invalid), Unicode escapes, deep nesting and the reported error positions.
- [x] 5.2 Write `config/frame.schema.json` (JSON Schema for version 1) and an annotated `config/frame.example.json`. The example covers interval, night period, a birthday mode, a Christmas range mode, a person filter and a capture-range filter.
- [x] 5.3 Implement validation in `:core`: `schemaVersion`, unknown fields, types, ranges, `MM-DD` dates, times, and effect and intensity names. Every problem is reported with its JSON path. Verify with unit tests for each rule and for the reporting of several problems at once, plus a test that validates `config/frame.example.json` without errors.
- [x] 5.4 Implement the behaviour when the file is missing or rejected (defaults, no modes, a notice state exposed to the user interface). Verify with unit tests for the missing, invalid and corrected cases.

## 6. Photo library

- [x] 6.1 Implement the JPEG segment reader, the XMP `dc:subject` parser (SAX with namespaces) and the EXIF reader (`DateTimeOriginal`, `Orientation`) in `:core`, with the XMP date fallback and keyword normalisation (NFC, trim, case-fold). Verify with unit tests against the export fixtures from 2.4 and generated edge cases: no XMP, malformed XMP, truncated file, decomposed accents, invalid dates, and all eight orientations.
- [x] 6.2 Implement scanning (folder and subfolders, `.jpg`/`.jpeg` in any case, skipping names that start with a dot) and the incremental index (atomic writes, versioned format, one index per volume, at most 3). Verify with unit tests on a temporary folder:
  - added, changed and deleted files;
  - an unchanged rescan that reads no metadata;
  - a corrupt or old-format index that triggers a rebuild.
- [x] 6.3 Implement removable-root detection and the card mount and removal handling in `:app`, including a card that is mounted after the app starts, with the missing-card and no-photos screens. Verify:
  - with an instrumented test on the emulator's card image (or on the tablet under the 2.5 fallback): mount, remove and remount;
  - on the emulator (D-019), by removing the card during the slideshow: the message appears within 5 seconds, with no crash (`scripts/device/check-card-removal.sh`: 1 s, same process, slideshow back after remount, 2026-12-16).
- [x] 6.4 Verify that indexing the generated card folder works end to end in an instrumented test, and that `library.indexed` is logged with its fields.

## 7. Modes

- [x] 7.1 Implement the clock interface and the mode rules in `:core`: single date, leap day, ranges across the new year, priority with ties broken by order in the file, and the implausible clock using the build year. Verify with unit tests for every scenario in the modes spec, including the 23:59:59 and 00:00:00 boundaries.
- [x] 7.2 Implement photo selection (keywords OR capture ranges, unknown dates matching by keyword only, fallback to all photos) and the manual override that expires at midnight. Verify with unit tests for each selection and fallback scenario and for the override expiry.
- [x] 7.3 Implement re-evaluation in `:app` (alarm at midnight, receivers for time, time zone and date changes) and the debug-only clock-shift receiver (design D10). Verify with `scripts/device/check-midnight.sh`, which uses `adb shell am broadcast` to shift the debug build to 23:59:50 before a mode's date. It checks that the mode changes without a restart and that a `mode.changed` event is logged. Also verify, with `aapt2 dump xmltree`, that the release APK has no such receiver.

## 8. Slideshow

- [x] 8.1 Implement the shuffle playlist in `:core`: each photo once per cycle, no back-to-back repeat between cycles, a single photo, and switching selection at the next transition. Verify with unit tests, including a property-style test over many random seeds.
- [x] 8.2 Implement the full-screen view in `:app`:
  - fit to screen on black, with immersive mode;
  - a two-view, 1-second crossfade;
  - decoding ahead of time on a background thread, with `inSampleSize` and bitmap reuse;
  - applying the EXIF orientation;
  - skipping and logging undecodable files.

  Verify with instrumented tests for:
  - a 6000×4000 JPEG (no out-of-memory error, correct size);
  - a truncated JPEG (skipped and logged);
  - a portrait photo (500×800, centred);
  - an orientation-6 photo shown upright.
- [x] 8.3 Show the active mode's caption in a readable style. Verify on the emulator (D-019: no tablet runs that need a test card) with one very light and one very dark fixture photo, and keep the screenshots under `docs/screens/`.

## 9. Overlay effects

- [x] 9.1 Write `app/src/main/assets/effects.json` (particle count, speed, size and colours for each effect and intensity) and its loader and validation in `:core`. Verify with unit tests that the shipped file loads and that a malformed file is rejected.
- [x] 9.2 Implement the effect view (Choreographer, a 30 fps cap, pre-rendered sprites, fixed particle arrays, paused when hidden or with the screen off), plus snow and confetti. Verify with an instrumented test that no frame callbacks run when no effect is active or the view is hidden.
- [x] 9.3 Write `scripts/perf/frame-times.sh` as in design D14 (reset, then aggregate percentiles) and run it on the emulator (D-019) with confetti and with snow at `high`. Verify: the 95th percentile is 33 ms or less for both. Otherwise reduce the counts in `effects.json`, and record the final values and results in `docs/perf.md`.

## 10. Kiosk

- [ ] 10.1 Implement the following, using the findings from 2.3:
  - the device-admin receiver;
  - the disabled HOME alias, enabled and made the persistent preferred HOME on provisioning;
  - lock task, the status bar and keyguard disabled, and immersive mode;
  - the self-granted storage permission;
  - the behaviour when the app isn't provisioned.

  Verify:
  - an instrumented test covers the non-provisioned path;
  - `scripts/device/provision.sh` (with the authorisation, account and user checks from D7) runs, followed by `scripts/device/check-kiosk.sh` on the tablet;
  - Home, Back, Recents and the notification shade don't leave the frame;
  - the frame is the first screen after a reboot;
  - it returns within 10 seconds after `am kill`.
- [x] 10.2 Implement the night period using the approach chosen in 2.3: off, on, a period across midnight, starting during the night, and the 5-minute wake from the power button. Verify:
  - unit tests cover the schedule calculation in `:core`;
  - `scripts/device/check-night.sh` runs on the emulator (D-019) with a short test period and reports the screen state from `dumpsys power`.
- [x] 10.3 Implement the maintenance screen (5-second corner gesture, status fields, mode override, reload, return after 2 minutes) and the release with two confirmations, following the D7 order. Verify:
  - instrumented tests cover the gesture threshold and the timeout;
  - on the tablet, release leads to the normal launcher when Home is pressed, `dumpsys device_policy` shows no owner, and the app can be uninstalled from Settings.
- [x] 10.4 Verify the no-network requirement. `scripts/device/check-permissions.sh` fails if `dumpsys package local.photoframe` lists any network permission. `scripts/dev/check.sh` runs the same check on the release APK through `aapt2 dump permissions`.
- [x] 10.5 Verify recovery on the provisioned tablet: install a deliberately crashing release build with the same key, then fix it with `scripts/device/install.sh` (`install -r`). The frame comes back and `dumpsys device_policy` still shows `local.photoframe` as owner.

## 11. Integration and handover

- [x] 11.1 Write `scripts/perf/make-photos` (generates 10,000 photos at 1280×800 with keywords and dates) and `scripts/perf/index-benchmark.sh`, then run them on the emulator (D-019). Verify: a first full index takes under 240 seconds, and an unchanged rescan, which includes loading and parsing the 10,000-entry index, takes under 5 seconds. Record the results in `docs/perf.md`.
- [ ] 11.2 Write the owner documents, `INSTALL.md` and `USER-MANUAL.md` (first written as `docs/setup.md`, split on 2026-12-17). They cover:
  - preparing the photos: JPEG, capture date and person keywords in the metadata;
  - card format and folder layout;
  - editing `frame.json`;
  - keystore backup;
  - provisioning, including when a factory reset is needed and that USB debugging must stay authorised;
  - Wi-Fi for time sync;
  - the hardware notes on battery and power cuts.

  Verify: the owner follows it from a blank card to a running frame on the tablet.
- [ ] 11.3 Run `scripts/perf/soak.sh` for 72 hours on the tablet, with modes and the night period active. Verify:
  - PSS at the end is no more than 10% above the 1-hour value;
  - the log has no `error` entries;
  - the log stays within 5 MB.

  Record the results in `docs/perf.md`.
- [ ] 11.4 Walk through every scenario in the change's specs on the tablet or in the automated tests, and record each scenario with its evidence (test name, script output or screenshot) in `docs/acceptance.md`. Verify: no scenario is left without evidence.

## 12. Settings panel (D15)

- [x] 12.1 Add `FrameConfigWriter` to `:core`. Verify: unit tests write a configuration, read it back with the validator and get the same configuration back, including captions with accents. The example file survives the same round trip.
- [x] 12.2 Store saved settings in the app's storage, writing a temporary file and renaming it. `Library` uses the saved file first, then the card's `frame.json`. The maintenance screen names which source is in use. Verify: instrumented tests show that saved settings win over the card's file and that a temporary file left over from an interrupted write is ignored.
- [x] 12.3 Build the edge swipe and the settings panel: interval, night, and modes with an editor that offers the photos' keywords. Save validates first, applies without a rescan, and logs `settings.saved`. Verify: instrumented tests cover:
  - a swipe from the edge opens the panel;
  - a swipe from the middle does nothing;
  - a valid save is applied and survives a restart;
  - an invalid save lists the problem and changes nothing;
  - the panel closes after the idle timeout.
- [x] 12.4 Write `scripts/device/check-settings.sh` for a provisioned device. Verify, on the emulator in lock task mode:
  - the swipe opens the panel;
  - the on-screen keyboard appears for text fields, and the system bars are hidden again afterwards;
  - a saved interval is applied;
  - screenshots go into `docs/screens/settings/`.
- [x] 12.5 Update `docs/setup.md` (settings on the tablet; `frame.json` on the card becomes optional) and add the new scenarios to `docs/acceptance.md`.
- [ ] 12.6 After the soak, run `scripts/device/check-settings.sh release` on the tablet, and swipe from the left edge by hand once. Verify: the script passes and the panel opens on the glass.
- [x] 12.7 Add "Open Android settings" to the maintenance screen (D-023): Settings opens inside lock task, still device owner, and Back brings the frame back, locked, with no Settings task left. Verify: `scripts/device/check-kiosk.sh` passes its Android settings step on the emulator and on the tablet.
- [x] 12.8 Save every change in the panel at once, with no Save button, and mark the mode in effect (owner report 2026-12-16: deleted modes came back and confetti stayed). Verify: `SettingsPanelTest` on the emulator, and `scripts/device/check-modes.sh` on the emulator through the screen: two modes saved with one marked active, a delete kept after closing by swipe, and no mode active after the last delete.
- [x] 12.9 Add the caption style (owner request 2026-12-16): `captionStyle` with `backgroundOpacity` 0 to 100, `font` and `textSize` 16 to 72, in `:core` and the JSON schema, and a Caption section in the panel with a preview. Verify: `:core` validator and writer tests; `SettingsPanelTest.captionBackgroundAndSizeAreSavedAndApplied`; `scripts/device/check-settings.sh debug` picks Serif, 40 % and size 38 in lock task and finds them saved.

## Workflow follow-up

- Archive the change after the owner has reviewed `docs/acceptance.md`.
- Merge the feature branch according to the branch workflow the owner chooses.
