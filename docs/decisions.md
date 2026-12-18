# Decisions log

Decisions taken during implementation of `add-photo-frame-v1`. Technical decisions were delegated to the developer on 2026-12-16. Decisions that need the owner (device-owner provisioning, any factory reset, the release keystore, and anything that changes a spec scenario) are not delegated.

## D-001 — One adb: the SDK's

- **Date:** 2026-12-16. **Decided by:** the developer.
- **Context:** a system-wide `adb` 37.0.1 was already installed. The first Gradle build made AGP install the SDK's `platform-tools`, with `adb` 37.0.3. Two versions on one machine fight over the adb server.
- **Decision:** project scripts use the SDK's `adb` through `scripts/lib/env.sh`, which reads `sdk.dir` from `local.properties`. The system-wide copy stays installed. The shell profile is not changed.

## D-002 — Install the emulator now

- **Date:** 2026-12-16. **Decided by:** the developer.
- **Decision:** install the emulator and `system-images;android-27;default;arm64-v8a`, so instrumented tests run before the tablet is connected. The tablet is still needed for device-specific checks.
- **Outcome:** the image boots Android 8.1 (API 27) on an arm64 computer. The AVD's own `sdcard.img` can't be formatted as portable storage, so `scripts/dev/emulator.sh` uses Android's simulated removable disk (`sm set-virtual-disk true`, then `sm partition <disk> public`), which mounts at `/storage/<UUID>` like a real card.

## D-003 — Build `:core` before the device facts are known

- **Date:** 2026-12-16. **Decided by:** the developer.
- **Decision:** implement the `:core` work of groups 4–9 now and verify it with JVM tests and the API 27 emulator. Task 6.1 (photo metadata) proceeds with generated fixtures. Compatibility with real exports stays unverified, and 6.1 stays open, until real exported photos (task 2.4) pass.

## D-004 — ktlint 1.8.0

- **Date:** 2026-12-16. **Decided by:** the developer.
- **Decision:** keep ktlint 1.8.0 (`com.pinterest.ktlint:ktlint-cli`). Move to 2.0.0 only if 1.8.0 can't parse the project's Kotlin.
- **Outcome:** 1.8.0 is built with Kotlin 2.2.21 and parses the project. It runs from its shadowed jar, because the plain variant lacks its CLI library at runtime.

## D-005 — Build tools pinned to 36.1.0

- **Date:** 2026-12-16. **Decided by:** the developer (implementation detail).
- **Context:** AGP 9.5.3 defaults to build tools 36.0.0 and installed it automatically.
- **Decision:** set `buildToolsVersion = "36.1.0"`, the version installed on purpose. Build tools 36.0.0 remains installed and unused.

## D-006 — Test method names are camelCase

- **Date:** 2026-12-16. **Decided by:** the developer (technical constraint).
- **Context:** `:core` tests also run on API 27. The DEX format before API 30 rejects method names that contain spaces, so Kotlin's backtick test names would fail to build for the device.
- **Decision:** test names are camelCase everywhere.

## D-007 — Kotlin sources are plain ASCII

- **Date:** 2026-12-16. **Decided by:** the developer (technical constraint).
- **Context:** while writing the JSON code, some `\u` escapes in source files were silently turned into the characters themselves. A byte order mark disappeared entirely, and line separators became invisible raw characters. A test can then compare a string with itself without anyone noticing.
- **Decision:** Kotlin sources and build scripts contain only printable ASCII and tabs. Non-ASCII text is written as `\u` escapes. `./gradlew check` enforces this with `asciiSourceCheck`.

## D-008 — Playlist behaviour and decoding ahead

- **Date:** 2026-12-16. **Decided by:** the developer.
- **Confirmed:**
  - Re-sending the same set of photos keeps the current cycle but uses the new entries, so updated metadata shows.
  - Duplicate paths: the first entry wins.
  - The playlist is used from one thread only.
- **Decided for task 8.2:**
  - When the selection changes, the photo already decoded for the next transition is discarded and a new one is chosen, even if it is still in the new selection. Otherwise the new cycle can show it twice.
  - The playlist must count a photo as shown only when it is actually displayed, not when it is prefetched. `ShufflePlaylist` therefore gets a way to undo or confirm a prefetched item as part of 8.2.
- **Resolved by D-015:** a review recommended changing the slideshow spec so that, after a selection change, the transition may wait while the replacement photo is decoded. The "Mode starts at midnight" scenario currently says the next photo appears when the interval ends. Changing a spec scenario is the owner's decision.

## D-009 — Photo dates from XMP

- **Date:** 2026-12-16. **Decided by:** the developer.
- **Date only:** an XMP date with no time (`2019-12-24`) counts as midnight on that day. A year (`1985`) or year and month alone stays unknown, because it can't match a month-and-day range.
- **Time zone:** the XMP time zone offset is ignored and the clock time is kept as written, like the EXIF local time.
- **Read errors:** an I/O error from the file stream (for example, the card is removed mid-read) is passed on to the caller, so the index doesn't record the photo as having no keywords. A file that simply ends early gives a warning.

## D-010 — Mode rule edge cases

- **Date:** 2026-12-16. **Decided by:** the developer. No spec scenario changes.
- **Invalid clock beats an override:** while the clock is invalid, no mode is active, even with a manual override set.
- **Override for a removed mode:** an override naming a mode that is no longer in the configuration falls through to the date rules.
- **Leap day everywhere:** `02-29` counts as `02-28` in common years for single dates, range endpoints and photo capture ranges. For capture ranges, the photo's capture year decides.
- **Override timing:** an override applies from the moment it was set until the next midnight, calculated in the time zone where it was set. A later clock or time-zone change doesn't move its expiry.

## D-011 — Logger format and misuse

- **Date:** 2026-12-16. **Decided by:** the developer. No spec scenario changes.
- **Line format:** the keys are `ts`, `level`, `event` and `fields`, with the fields nested in their own object so their names can't collide with the first three. `ts` has milliseconds and a zone offset, and UTC is written as `Z`.
- **Misuse:** this covers an unknown event, an invalid, forbidden or reserved field name, a repeated field, and a photo path that isn't relative. While `LogPolicy.strict` is set, which is the default and is used by tests and debug builds, misuse throws `IllegalArgumentException`. Release builds turn it off (task 4.2 does this at startup). The entry is then replaced by a fixed `error`-level `error.unexpected` entry, whose only field, `logMisuse`, names the category. That keeps one wrong log call from crashing the frame, keeps the crash handler from looping, and keeps the rejected value out of the log.
- **Field names:** a name must match `[a-z][A-Za-z0-9_]*`. Any name containing `keyword` or `caption`, in any case, is refused, including names like `keywordCount`.
- **Non-finite numbers:** NaN and Infinity are written as `null`.

## D-012 — Blank mode names, DST night boundaries, missing photos folder

- **Date:** 2026-12-16. **Decided by:** the developer. Each point adds a spec scenario; none changes an existing one. The code follows these decisions; D-015 settles that no spec scenarios are added.
- **Blank mode name:** an empty or whitespace-only mode `name` is rejected, the same way as a blank caption.
- **Night period and DST:** each night is one `[start, end)` interval of instants, so the screen turns off once and never flips back. A boundary that falls in the spring-forward gap moves to the end of the gap (02:30 becomes 03:00). A boundary that falls in the autumn overlap uses the earlier occurrence.
- **Missing photos folder:** the scan returns an empty library, reports that the folder was missing, and does not write the index, so the previous index is kept. A folder that exists but can't be listed aborts the scan with an I/O error. A saved index is used only as the base for the next scan's comparison, never as the live library, until a scan succeeds.

## D-013 — frame.json details the spec leaves open

- **Date:** 2026-12-16. **Decided by:** the developer. No spec scenario changes.
- **Integers:** any number with a whole value counts as an integer, however it is written, as in JSON Schema: `30`, `30.0` and `3e1` all mean 30. A fraction such as `20.5` is rejected. An exponent too large to represent is reported as out of range.
- **Required and default fields:** each mode needs an `effect`. `intensity` defaults to medium and `priority` to 0.
- **`null`:** counts as a wrong type. It is not the same as leaving the field out.
- **Empty filter:** `{}` is allowed and means no filter.
- **Mode names:** duplicates are compared case-sensitively.
- **Filter keywords:** stored normalised. If a later display needs the original text, it is kept separately.
- **Reporting:** a file with the wrong `schemaVersion` still has its other fields checked and reported. A missing field is reported at the position of the object that should contain it. A mode with both `date` and `range` gets one problem, and both values are still checked.
- **Empty file:** a file containing nothing is Rejected. A file that doesn't exist is Missing, which means the defaults are used and no error notice is shown.

## D-014 — Photo index edge cases

- **Date:** 2026-12-16. **Decided by:** the developer. No spec scenario changes.
- **Symlinks:** symlinked files are skipped as well as symlinked folders, so a broken link can't stop every scan. A FAT or exFAT card has no symlinks anyway.
- **Card check:** each index file records its card in a `volume` field. A file whose `volume` doesn't match the requested card counts as no previous index.
- **Card without an identifier:** a card with no UUID is indexed in full on every scan, and no index is stored for it.
- **Long card keys:** a card key whose escaped file name would be longer than 128 characters is stored under its SHA-256 hash.
- **Failed save:** if the index can't be saved (for example, internal storage is full), the scan still returns its entries, with a save warning, so the slideshow runs. Only a card error during the scan aborts it.
- **File sinks:** the rotating log file sink belongs in `:app`, as task 4.2 says. It keeps to the plan.

## D-015 — Simplest option; no extra spec scenarios

- **Date:** 2026-12-16. **Decided by:** the owner, who asked for the simplest option: this is not a production-grade app, so not every possible scenario needs handling.
- **Selection change (closes D-008's open point):** when the selection changes, for example when a mode starts at midnight, the prepared photo is discarded and a replacement is decoded. The crossfade then starts as soon as the replacement is ready, a fraction of a second after the interval ends. This meets the spec as written ("the next photo SHALL be ready before the transition starts"), so no spec scenario changes.
- **D-012:** its decisions stay in the code, but no spec scenarios are added for them. Nothing is pending the owner.
- **No bitmap reuse (task 8.2):** photos are decoded subsampled to about screen size (at most two of about 1500x1000 in memory, roughly 12 MB), so reusing bitmaps with `inBitmap` adds complexity without retiring a real risk. Left out.
- **Night (D8):** the primary approach (`lockNow`, then an exact alarm with a `FULL_WAKE_LOCK`) passed the 30-minute test on the tablet, so the fallback isn't built.
- **From now on:** where the spec is silent, the simplest behaviour that works is chosen without asking, and rare edge cases aren't given spec scenarios.

## D-016 — The mode is checked at every photo change

- **Date:** 2026-12-16. **Decided by:** the developer, under D-015.
- **Decision:** instead of design D10's midnight alarm and receivers for time, time-zone and date changes, the frame resolves the mode each time a photo's interval ends. A mode therefore starts with the first photo after midnight, which is what the slideshow spec's "Mode starts at midnight" scenario describes, and clock or time-zone changes take effect at the next photo. There's no alarm and there are no receivers to maintain.
- **Cost:** with a long interval (up to 3600 s), a mode can start up to one interval after midnight. With the default of 30 s this doesn't matter.
- **Kept from D10:** the injected clock, the debug-only clock-shift receiver (protected by the shell's `DUMP` permission, absent from release builds, checked by `scripts/dev/check.sh`), and the build-year clock check.

## D-017 — Kiosk crash recovery and the night check

- **Date:** 2026-12-16. **Decided by:** the developer, under D-015.
- **Crash handler (changes design D11 "passes the crash on"):** on Android 8.1, passing a crash on to Android shows a "has stopped" dialog that keeps the process alive and blocks the frame until someone taps it. The handler now logs and flushes as before, then ends the process itself. On the emulator, Android then removed the locked task without resuming HOME, so a device-owner frame also sets a 1-second alarm that starts it again. `scripts/device/check-kiosk.sh` measured the frame back within 5 seconds of `am crash`.
- **Night start:** checked at every photo change, like the mode (D-016), so the screen goes off up to one interval after the night starts. The night end uses one exact alarm, set from the injected clock's distance to the end. When the frame comes on at night (power button, or a start during the night after the first check), the screen goes off 5 minutes later, using `NightSchedule.wakeScreenOffAt`. A start during the night before the configuration is loaded turns the screen off at the first photo change.
- **Debug-only release:** debug builds accept `am start --ez release true`, which runs the D7 release order, so a provisioned emulator can always be undone (`scripts/device/release-debug.sh`). The app isn't `testOnly`, so `dpm remove-active-admin` can't do it. Release builds ignore the extra.
- **Reboot at provisioning:** right after provisioning, the stock launcher's task is still in the task history, and when the app process dies Android resumes that task instead of the frame (seen on the emulator after a plain `kill -9`). After a reboot the stock launcher never runs, and a killed frame was back as HOME within 2 seconds. So `provision.sh` reboots once and then checks that the frame is the first screen and locked. `check-kiosk.sh` tests a crash, and for a debug build also a plain kill (`run-as ... kill -9`), which only a debuggable app allows without root.
- **Lock-screen check:** `provision.sh` uses `locksettings verify` (it succeeds only with no PIN, pattern or password). The emulator's `dumpsys window policy` reported `secure=true` from a stale keyguard cache with no credential set.

## D-018 — The USB chooser at boot

- **Date:** 2026-12-16. **Decided by:** the developer, under D-015.
- **Finding:** with a USB data cable to a computer, the tablet's ROM opens its USB chooser (`com.android.settings/.UsbSettings`) at boot, and Android then didn't start HOME: in one run the frame came after about 60 s, in another not within 120 s. Pressing Home showed the frame at once, locked.
- **Tried and dropped:** a `BOOT_COMPLETED` receiver that starts the frame. The ROM's auto-start manager let the broadcast through to the app's package check but the receiver never started the frame, so it was removed.
- **Decision:** nothing in the app. In daily use the tablet is on a charger, not a computer, so the chooser shouldn't appear; this is still to be confirmed with a reboot on the charger. `scripts/lib/boot.sh` presses Home when the chooser covers the frame after a scripted reboot and reports it. `USER-MANUAL.md` tells the owner to press Home if the chooser ever shows.

## D-019 — No tablet runs that need a test card

- **Date:** 2026-12-16. **Decided by:** the owner.
- **Context:** the tablet checks for the caption (8.3), frame times (9.3), card removal (6.3), the night period (10.2), indexing (11.1) and the soak (11.3) need a `frame.json` or generated photos on a card. The owner's card holds their photos, and the scripts refuse to touch it. The owner has no spare card.
- **Decision:** those tablet runs are dropped. The emulator runs stand as their evidence. The kiosk, the maintenance screen and the release were verified on the tablet (10.1, 10.3), with the owner's card untouched.
- **Consequence:** the frame-time and indexing targets in `docs/perf.md` are not measured on the tablet's own processor.

## D-020 — Fixtures in the layout of real exports, not real photos

- **Date:** 2026-12-16. **Decided by:** the developer, under D-015.
- **Finding:** `scripts/fixtures/dump_meta.py` on 5 real exported photos shows the person keywords in `dc:subject` (an `rdf:Bag`), the date in EXIF `DateTimeOriginal` and in `xmp:CreateDate` and `photoshop:DateCreated` attributes, and no Orientation tag, which the reader treats as normal. Design D4 holds. The XMP also carries camera and lens serial numbers, the creator's name, and the edit history.
- **Decision:** real photos are not committed. `scripts/fixtures/make_export_fixtures.py` writes six 16x16 fixtures with the same layout for the fields the frame reads, with invented names: one person, two people, accented names, a hierarchical keyword, no keywords, and no date. The exports had no hierarchical keyword, untagged photo or undated photo, so those three cases follow the documented XMP layout instead of an observed one. `ExportFixturesTest` reads them.

## D-021 — "Starts without waiting for indexing" after a restart

- **Date:** 2026-12-16. **Decided by:** the developer, under D-015.
- **Context:** the photo-library scenario "Restart with an unchanged card" says the slideshow starts without waiting for indexing. Under D-012 the saved index is never shown as the live library until a scan succeeds, so the slideshow waits for the rescan.
- **Decision:** keep D-012. An unchanged rescan reads no metadata (it compares names, sizes and times with the saved index), and took 0.5 s for 10,000 photos on the emulator (`docs/perf.md`). That counts as not waiting for indexing. Showing the saved index first would add a second path for a half-second gain.

## D-022 — Full-screen theme for the on-screen keyboard

- **Date:** 2026-12-16. **Decided by:** the developer.
- **Context:** the settings panel (design D15) has text fields. On the emulator in lock task, the on-screen keyboard brought back the status bar and the default theme's title bar ("Photo Frame") over the panel, and a later Save tap missed.
- **Decision:** the application uses `Theme.DeviceDefault.NoActionBar.Fullscreen`, so neither bar can come back while the keyboard is up. The immersive flags stay as before. `scripts/device/check-settings.sh` checks the keyboard, the lock task and the bars afterwards.
- **Consequence:** none for the frame itself: it already hid both bars.

## D-023 — Android settings without leaving kiosk mode for good

- **Date:** 2026-12-16. **Decided by:** the owner, who did not want to reinstall the frame after every visit to Android settings.
- **Context:** to turn off Wi-Fi and Bluetooth the owner used "Release from kiosk mode", the only way out. Release clears device owner on purpose (D7), so getting the frame back needed a computer, a reinstall and a restart.
- **Decision:** the maintenance screen also offers "Open Android settings (press Back to come back)". The app stays device owner. Settings may run in lock task only while it is open: the button adds it to the lock task packages, and the frame's `onResume` takes it off again. Back out of Settings ends its task and shows the frame, still pinned. Release is renamed "Release from kiosk mode (for good)".
- **Tried and dropped:** leaving lock task and opening Settings in its own task: its task stayed behind and came to the front after the frame's process died. Starting Settings in the frame's task: Settings always starts its own task, which lock task then blocks. Hiding Settings for a moment to close its task: it didn't close it.
- **Consequence:** Home in Settings also shows the frame, but leaves the Settings task behind until the next restart; if the frame's process then died, Settings could show. So the button says Back. `scripts/device/check-kiosk.sh` checks the Back path, then crash and kill recovery (1 s each on the emulator).

## D-024 — App icon for version 1

- **Date:** 2026-12-17. **Decided by:** the owner, as good enough for the first version.
- **Decision:** keep the vector icon `app/src/main/res/drawable/ic_frame.xml`: a brown picture frame around a light-blue sky, with a green mountain and a yellow sun. No adaptive or bitmap icons.
- **Consequence:** in kiosk mode the icon is hardly ever seen: the frame is the home screen, so there is no app drawer. It shows in Settings > Apps, and in the launcher after a release from kiosk mode.
