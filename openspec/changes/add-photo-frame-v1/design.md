# Design

## Context

The project is new: it has no code. See `proposal.md` for motivation and the specs for the required behaviour.

Constraints that shape the approach:

- **Target device.** A single reference tablet on Android 8.1 (API 27) with a low-end quad-core processor, 2 GB of RAM and a 1280×800 screen. It is no longer patched. The app is installed by `adb`, never through a store.
- **Build host.** An arm64 computer with JDK 17 and the Android SDK: `platforms;android-36`, `build-tools;36.1.0` (36.0.0 was also installed by AGP and is unused), `platform-tools` with `adb` 37.0.3, the emulator, and `system-images;android-27;default;arm64-v8a`. Project scripts use the SDK's `adb` (docs/decisions.md, D-001).
- **Unverified device facts.** The tablet has not been connected yet. The following are still assumptions:
  - the patch level;
  - the card's mount path and filesystem, and how long after boot it is mounted;
  - whether accounts are present;
  - whether `dpm set-device-owner` succeeds without a factory reset;
  - whether a test-only device admin can be removed over `adb`;
  - whether the screen can be turned on again from the app.

  Task group 2 checks them before the code depends on them.
- **Owner rules.** The runtime has no network access and no third-party dependencies beyond AndroidX. Static tables are kept as data. The plan covers tests, performance and structured logging, and the linter version is pinned.

## Goals / Non-Goals

**Goals:**
- Keep all decision logic (configuration validation, mode rules, photo selection, playlist, schedules and metadata parsing) in a plain JVM module that has fast tests on the development computer and also runs unchanged on the device.
- Keep the Android layer thin: storage, rendering, device policy, alarms and logging output.
- Make every claim about the device measurable with a script in the repository.
- Never leave the tablet in a state that only a factory reset can undo.

**Non-Goals:**
- Supporting any device other than the reference tablet. Other devices may work, but they are not tested.
- Phone layouts, portrait orientation of the tablet, accessibility services and localisation of the user interface. The maintenance screen is in English.
- Over-the-air updates. Updates are always installed over `adb`.

## Decisions

### D1. Toolchain versions are pinned
- AGP **9.5.3** with Kotlin built into AGP for `:app`. Its default and minimum Kotlin Gradle plugin is 2.2.10.
- Kotlin JVM plugin **2.2.10** for `:core`. AGP's built-in Kotlin covers Android modules only, so `:core` needs the JVM plugin, pinned to the same Kotlin version that AGP uses so that the two modules don't use different compilers.
- Gradle wrapper **9.9.4**.
- JDK 17, `compileSdk 36`, `minSdk 27`, `targetSdk 27`.

Sources: the AGP 9.5 release notes require Gradle 9.6.0 or newer and JDK 17, support API 37 at most, and need build tools 36.0.0 or newer. Gradle 9.9.4 is the current stable release.

- **targetSdk 27** matches the only device, so the behaviour we test is the behaviour that runs. Lint's "expired target SDK" check exists for Play Store policy, so it is suppressed with that reason. Rejected alternative: target 36. On API 27 that brings no behaviour change, and it implies a level of testing we won't do.
- **Bootstrapping the wrapper.** No system Gradle is installed. Download `gradle-9.9.4-bin.zip` into a scratch folder, verify it against the published SHA-256, run `gradle wrapper` once, and commit the wrapper with `distributionSha256Sum` set.
- **Fallbacks.**
  - If AGP 9.5.3 fails on Gradle 9.9.4, pin Gradle 9.6.0, the documented minimum, and record why.
  - If ktlint 1.8.0 can't parse Kotlin 2.2 sources, move to ktlint 2.0.0 and record why (D13).

### D2. Two Gradle modules: `:core` (JVM) and `:app` (Android)
- `:core` holds all logic and can't see Android classes, which the compiler enforces.
- **Restricting `:core` to APIs that exist on Android 8.1.** `:core` is compiled with Kotlin `-Xjdk-release=1.8` and Java `release 8`, so it can only call JDK 8 APIs. Android 8.1 provides almost all of Java 8, including `java.time`, but not every part of it. So in addition, every `:core` test suite also runs on the device: the `:app` instrumented tests include the `:core` test sources and resources (task 3.4). For that to work, `:core` tests load fixtures, `config/frame.example.json` and `effects.json` only as classpath resources, never by a path in the repository, which would work on the Mac and fail on the tablet. Task 1.1 confirms that the compiler flag rejects a JDK 9+ call.
- `:app` holds activities, views, device policy and adapters for storage and the clock.
- Rejected alternative: one module with packages for separation. That relies on discipline and makes every test pay Android's test start-up cost.

### D3. Parsing in `:core` uses no library that differs between JVM and Android
- **JSON: a small parser in `:core`.** It follows RFC 8259, about 300 lines, and produces a tree that the configuration validator walks with JSON paths for its error messages. It reads three kinds of file: `frame.json`, `effects.json` and the photo index (D6), which is by far the largest. JSON is written (the index and the log lines) by a small writer in `:core` with one shared string escaper.
  - Rejected: Android's `org.json`. The Maven version that would be used in tests has methods Android's fork lacks. Code that compiles and passes on the Mac could then fail on the tablet, and the validator needs exact error locations, which `org.json` doesn't give.
  - Rejected: kotlinx.serialization. It is a runtime dependency outside AndroidX, which would need the owner's approval.
  - Rejected: Robolectric. A heavy test runtime for what is only parsing.
- **XMP XML: SAX from `javax.xml.parsers`, with namespaces on.** It is part of both the JDK and Android, so `:core` uses one API on both. The on-device run of the `:core` suites (D2) covers any difference in behaviour.
- The shipped app therefore has no third-party library.

### D4. Reading photo metadata
- `:core` walks the JPEG segments and pulls out the XMP packet and the EXIF block as bytes.
- **Keywords.** XMP keywords are read from `dc:subject`. Photo managers put person keywords there when the export includes metadata. Every keyword and every filter term is normalised with NFC, trimmed and case-folded before comparison.
- **EXIF.** A small TIFF IFD reader in `:core` reads two tags: `DateTimeOriginal` and `Orientation`.
  - The date falls back to XMP `xmp:CreateDate` or `photoshop:DateCreated`.
  - Orientation is stored in the index and applied when the photo is displayed. Exported photos usually have their rotation applied and orientation 1, so this mostly matters for other photos that end up on the card.
- Rejected alternative: AndroidX ExifInterface. It is adequate, but it would move two tags' worth of parsing out of the JVM-tested module.
- **Fixtures.** The fixtures follow the layout of real exports (task 2.4) as well as generated edge cases.

### D5. Reading the card: direct file access, no folder picker
- The card's root is found from `Context.getExternalFilesDirs(null)`. The removable entry is identified with `Environment.isExternalStorageRemovable(File)`, and the `Android/data/<package>/files` suffix is stripped from its path.
- Files are read with `READ_EXTERNAL_STORAGE`, which Android 8.1 allows on removable volumes for reading.
- **The permission prompt.**
  - As device owner, the app grants the permission to itself with `setPermissionGrantState`, so no prompt is shown.
  - If the app isn't device owner, it asks for the permission once.
- **Rejected alternative: the Storage Access Framework folder picker.** The picker is a separate system app, so it is blocked while the screen is locked to the app (lock task mode), and it would add a manual provisioning step.
- **Card events.** Mounting and removal are received through `ACTION_MEDIA_MOUNTED`, `ACTION_MEDIA_UNMOUNTED`, `ACTION_MEDIA_EJECT` and `ACTION_MEDIA_REMOVED`, registered at runtime with a `file` data scheme. A card that is mounted after the app starts is handled by the same event (spec: card absent at start).
- **Re-indexing.** The index is keyed by the volume's UUID. A different card leads to a separate index, and the oldest index is dropped when more than 3 are kept.
- The spike in task 2.3 verifies root detection, the self-granted permission, and when the card is mounted relative to the app starting at boot.

### D6. The index file
- Stored in the app's internal storage as one JSON file per card. Each entry holds: relative path, size, modification time, keywords, capture date and orientation. The file has a format version.
- Written atomically: write to a temporary file, then rename it over the old one.
- Loaded into memory at start. 10,000 photos at about 200 bytes each is about 2 MB, which is small for this device.
- Rejected alternative: SQLite. Its querying isn't needed, because selection happens in memory over at most tens of thousands of entries.

### D7. Kiosk through device owner, a HOME alias and lock task
- The app has a `DeviceAdminReceiver`.
- **The HOME alias.** The HOME intent filter sits on an `activity-alias` that is disabled in the manifest.
  - On provisioning, the app enables the alias with `setComponentEnabledSetting` and makes it the persistent preferred HOME (`addPersistentPreferredActivity`).
  - The tablet therefore only treats the app as a launcher while it is provisioned.
- **Lock task.** When device owner, the app allows itself in lock task mode (`setLockTaskPackages`) and calls `startLockTask()`. It also disables the status bar (`setStatusBarDisabled`) and the keyguard (`setKeyguardDisabled`), and keeps the system bars hidden with immersive sticky mode. Android refuses `setKeyguardDisabled` while a secure lock screen (PIN, pattern or password) is set, I believe, and the night screen-on path (D8) depends on the keyguard being off. So the tablet must have no secure lock screen, and task 2.3 confirms the call is accepted.
- **Start at boot and after crashes.** Being HOME means Android starts the frame after boot and relaunches it after a crash, so no `BOOT_COMPLETED` receiver is needed. Rejected alternative: a `BOOT_COMPLETED` receiver alone. It can lose a race with the launcher and does nothing after a crash.
- **Release.** After two confirmations, the maintenance screen does the following, in order:
  1. `clearPersistentPreferredActivities`;
  2. disables the HOME alias;
  3. `stopLockTask`;
  4. re-enables the status bar and keyguard;
  5. `clearDeviceOwnerApp`.

  Disabling the alias is what lets the normal launcher take over. Clearing the preferred activity alone would leave the app as a HOME candidate.
- **Provisioning.** The script `scripts/device/provision.sh` does the following, stopping at the first failure:
  1. checks that `adb` sees the tablet as authorised (`device`, not `unauthorized`);
  2. checks that there are no accounts (`dumpsys account`), only one user, and no secure lock screen;
  3. installs the release build;
  4. runs `dpm set-device-owner`;
  5. verifies the result with `dumpsys device_policy`.

  If `dpm` refuses even with no accounts left, the documented fallback is a factory reset, which needs the owner's explicit go-ahead each time.
- **Recovery without a factory reset.** USB debugging stays enabled and authorised on the provisioned tablet. If the release app ever fails at start, a fixed APK signed with the same key is installed with `adb install -r`, which replaces the app without losing device-owner status.
- **Spikes are test-only.** The spike APKs in tasks 2.2 and 2.3 set `android:testOnly="true"`. On Android 8.1 that should let `adb shell dpm remove-active-admin` remove them without a reset. Task 2.2 checks this before anything else is provisioned, and task 2.3 also proves the `install -r` recovery on a test-only owner, where removal is still possible as a way out.
- **Maintenance gesture.** A 5-second press in the top-left corner, tracked as touch-down to touch-up in a 96 dp corner area. There is no PIN in v1, because household risk is low and the release still needs two confirmations.

### D8. Night period: verify first, fallback named
- **Primary approach.**
  - Screen off: `DevicePolicyManager.lockNow()`, which must work while the app is in lock task mode.
  - Screen on: an exact alarm (`setExactAndAllowWhileIdle`) fires a receiver. The receiver takes a `FULL_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP` wake lock briefly, and the activity uses `setTurnScreenOn(true)` and `setShowWhenLocked(true)` (both API 27). With the keyguard disabled, there is no lock screen in the way.
- **Night wake.** The power button turns the screen on. The frame notices that the screen is on while it is night, and schedules `lockNow()` 5 minutes later.
- **Fallback, if task 2.3 shows the screen can't be turned off and on reliably within lock task mode:** the screen stays on, a black full-screen layer covers it, window brightness is set to its minimum, and decoding and effects stop.
  - The kiosk spec's night requirement then changes from "off" to "black at minimum brightness". That spec change would be made in this change before group 10.
  - The backlight stays at its minimum all night, which is an accepted cost.

### D9. Rendering
- **Photos.**
  - Two stacked `ImageView`s crossfade with a 1-second `ViewPropertyAnimator` animation.
  - The next photo is decoded ahead of time on a single background thread. It is decoded with `inJustDecodeBounds` followed by a power-of-two `inSampleSize` so that it is no smaller than the screen, and then rotated according to its indexed orientation. The two bitmaps are reused through `inBitmap` when no rotation is needed.
- **Effects.**
  - Drawn on a separate transparent custom `View` above the photos and below the caption.
  - Driven by `Choreographer`, skipping frames to stay at 30 fps or below.
  - Sprites are drawn in advance into bitmaps, and particles are kept in fixed-size arrays, so there is no memory allocation per frame.
  - The effect is suspended when the view isn't visible or the screen is off.
- **Effect settings.** Particle counts, speeds, sizes and colours for each effect and intensity are stored in `app/src/main/assets/effects.json`, following the owner's rule that static tables are data. They are loaded and validated by `:core`.
- **Caption.** A `TextView` with a shadow and a translucent backing so it stays readable on any photo.

### D10. Time and modes
- Mode rules use `java.time`, available from API 26, in the device's time zone. Leap-day dates map to 28 February in non-leap years.
- **Injected clock.** All time decisions go through a clock interface in `:core`.
  - The debug build adds a receiver for a debug-only broadcast that shifts the app's clock. The scripts can therefore jump to 23:59:50 or across midnight with `adb shell am broadcast`, without root and without changing the tablet's real time.
  - The release build doesn't contain that receiver.
- **Re-evaluation.** An exact alarm at the next local midnight, plus runtime receivers for `ACTION_TIME_CHANGED`, `ACTION_TIMEZONE_CHANGED` and `ACTION_DATE_CHANGED`.
- **Clock check.** The clock counts as valid when its year is at least the build year, which is injected into `BuildConfig` at build time.
- **Keeping time.** The app has no network access, but if the tablet stays connected to Wi-Fi, Android's own time sync keeps the clock right. That is recommended in the setup document.

### D11. Logging
- A small logger in `:core` writes structured events to sinks.
- **Sinks in `:app`.**
  - Logcat.
  - A file sink that writes JSON lines to `getExternalFilesDir("logs")`, rotating across 5 files of 1 MB each. That folder is on the tablet's built-in storage and can be read with `adb pull` without root.
- **Process.** Writes go through a single background thread with a bounded queue. If the queue is full, `debug` entries are dropped first.
- **Crashes.** An uncaught-exception handler logs the crash at `error` level, flushes the log, and then passes the crash on.

### D12. Signing and build variants
- **Release keystore.** Kept outside the repository, at `~/.config/photo-frame/release.jks`.
  - Its passwords are kept in `~/.gradle/gradle.properties` under the properties `photoframe.storePassword` and `photoframe.keyPassword`.
  - The build fails with a clear message if they are missing.
- **Backup.** The owner backs up the keystore. A device-owner app can only be updated by an APK signed with the same key.
- **Package names.** Release is `local.photoframe`. Debug is `local.photoframe.debug`, set with `applicationIdSuffix`, so a debug build installs next to a provisioned release build instead of clashing with it.
- **Running tests on the tablet.**
  - Instrumented tests run against the debug package. They run on the tablet before provisioning or after a release.
  - While the release build is provisioned and in lock task mode, the tablet is tested only with the `scripts/device/` checks against the release build.

### D13. Tests and quality gates
- **`:core` unit tests (JUnit 4).** These cover:
  - the JSON parser;
  - configuration validation;
  - mode rules, including year wrap, leap day, priority and the midnight boundary;
  - photo selection and fallback;
  - the shuffle playlist;
  - the night-period calculation;
  - JPEG, XMP and EXIF parsing against the fixtures;
  - logger format and log rotation.
- **The same suites on the device.** All `:core` suites also run as `:app` instrumented tests on API 27 (D2).
- **`:app` instrumented tests.** These cover indexing a generated card folder, decoding a 6000×4000 JPEG, applying orientation, the slideshow state machine, and the non-provisioned path.
- **Device checks.** Scripts in `scripts/device/` cover provisioning, kiosk behaviour, the night cycle, crash recovery, card removal and permissions. Each one prints PASS or FAIL against its spec scenario.
- **Lint.** Android Lint, which comes with AGP, treats warnings as errors and keeps no baseline. ktlint is pinned to **1.8.0** through a detached Gradle configuration. Rejected alternative: ktlint 2.0.0, released 2026-12-07; we can move to it after it has had some time to settle, or sooner under the D1 fallback.
- **One gate.** `./gradlew check` runs the unit tests and both linters. `scripts/dev/check.sh` adds the instrumented tests when a device or emulator is attached.

### D14. Performance measurement
- **Frame times.** `scripts/perf/frame-times.sh` runs `dumpsys gfxinfo local.photoframe reset`, waits 10 minutes, then reads the aggregate frame statistics and percentiles that `dumpsys gfxinfo local.photoframe` reports since the reset. It passes if the 95th percentile is 33 ms or less.
  - `framestats` is not used, because it keeps only the last 120 or so frames.
- **Indexing.** `scripts/perf/index-benchmark.sh` generates 10,000 JPEGs at 1280×800 with metadata (tool in `scripts/perf/`), pushes them, and reports the indexing time from the `library.indexed` log event. The target for a first full index is under 240 seconds. When nothing has changed, the target is under 5 seconds, including loading and parsing the 10,000-entry index.
- **Soak test.** `scripts/perf/soak.sh` samples `dumpsys meminfo` every 10 minutes for 72 hours. It passes if the app's memory use (PSS) at the end is no more than 10% above its value after the first hour.

### D15. Settings panel on the frame (added 2026-12-16, owner request)
- **Why.** The owner won't take the card out to change a setting. The app can't write `PhotoFrame/frame.json` on a removable card on Android 8.1, so the panel keeps its own copy.
- **Opening.** A swipe from the left edge to the right opens a dark panel that slides in over the left side of the frame. The swipe has to start within 40 dp of the left edge and travel at least 120 dp. The top-left maintenance hold stays as it is. Swiping the panel back, tapping the frame beside it, or 2 minutes without a touch closes it.
- **Saving.** There is no Save button: each change is saved as soon as it is made, and a mode when its page is left (Back, Done, Close or the timeout). An earlier draft-and-Save panel lost the owner's deletes when they closed it without Save (2026-12-16).
- **Storage.** A save writes a version 1 `frame.json` into the app's own storage (`files/frame.json`). It writes a temporary file and renames it, because the frame sees power cuts. A `:core` serializer writes the file and the existing validator checks it before the rename. If the validator rejects it, the panel lists the problems, keeps the mode page open, and nothing is saved.
- **Precedence.** The saved file is used if it exists, otherwise the card's `frame.json`, otherwise the defaults. The panel opens filled in with the settings in use, so the first save takes over the card's file. Without a saved file the frame behaves as before.
- **Applying.** A save applies straight away, without rescanning the card, so the slideshow doesn't restart.
- **Content.**
  - Seconds per photo.
  - Night on or off, with start and end times.
  - Caption style (added at the owner's request, 2026-12-16): background opacity in steps of 10 %, text size in steps of 4 sp, and a font, with a small preview. One style for all modes, stored as `captionStyle` in `frame.json`.
  - The list of modes, with add, edit and delete. The mode in effect now is marked "Active now", and with two or more modes a note says only one is in effect at a time (priority, then list order). Each mode has: name, date or date range, effect, intensity, caption and priority. For people, it offers checkboxes for the keywords found in the photos, and it has an optional range of capture dates.
- **Views.** Plain framework views: no new dependency, and the panel doesn't follow the finger.

## Risks / Trade-offs

- **The night screen off and on may not work in lock task mode on this ROM** → spike in task 2.3, with the D8 fallback ready.
- **`dpm set-device-owner` may need a factory reset**, which erases the tablet → task 2.1 checks for accounts and users first. A reset happens only with the owner's explicit go-ahead.
- **A test-only admin may not be removable with `dpm remove-active-admin` on 8.1** → task 2.2 checks this first, with a spike that does nothing else, before any other provisioning.
- **A broken release build on a provisioned tablet** → USB debugging stays authorised and a fixed APK with the same key is installed over it (D7).
- **Losing the release key** means the device-owner app can't be updated → back up the keystore (D12). Recovery is release from kiosk mode, uninstall, and provision again.
- **The API 27 arm64 emulator image may not boot on an arm64 computer, or may not present a removable card** → the named fallback is running the instrumented tests on the tablet before provisioning (task 2.5).
- **AGP 9.5.3 and Gradle 9.9.4 haven't been tried together, nor ktlint 1.8.0 on Kotlin 2.2** → tasks 1.1 and 3.1 prove them, with the D1 fallbacks.
- **The hand-written JSON parser has bugs** → it is small, its tests include the RFC 8259 conformance cases, and it parses only files the project controls: two small configuration files and the index, whose parsing time is measured on the tablet in task 11.1.
- **Exported metadata may differ from what is assumed here** → real exports become fixtures in task 2.4 before the parsers are written.
- **The low-end processor may miss the frame-time target at `high` intensity** → reduce the particle counts in `effects.json` (data, not code) until the D14 script passes.
- **Hardware limits the software can't fix:** a battery that swells from being charged all the time, and a tablet that doesn't switch itself back on after a power cut. Both are described in the setup document. Neither is a software requirement.
- **Trade-off: no PIN on the maintenance screen.** A curious person who finds the gesture can change the mode until midnight. Releasing kiosk mode still needs two confirmations.
- **Trade-off: the settings panel opens with a plain edge swipe (D15).** Anyone who swipes from the left edge can change the settings. The owner chose this over a hidden hold.

## Migration Plan

- **First installation:** follow the setup document from task 11.2.
- **Updates:** `scripts/device/install.sh` installs a release build with the same key over `adb` (`install -r`), and the app keeps its index and log.
- **Rollback:** install the previous release APK. Its index format is checked by version, and an index it doesn't recognise is rebuilt.
- **Returning the tablet to normal use:** release from the maintenance screen (D7), then uninstall.

## Open Questions

- None.
