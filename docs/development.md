# Development

- Android photo-frame app for one reference tablet on Android 8.1 (API 27), installed with `adb`, never through a store. No network permission, and no third-party runtime dependencies beyond AndroidX.
- The plan is `openspec/changes/add-photo-frame-v1/` (proposal, specs, design, tasks). Implementation follows `tasks.md`; a task is ticked only when its verify line passes. Decisions taken during implementation go in `docs/decisions.md`.

## Commands

Run from the repository root. Scripts find the SDK, its `adb` and JDK 17 themselves (`scripts/lib/env.sh`, reading `sdk.dir` from `local.properties`), so no shell variables are needed.

| Purpose | Command |
|---|---|
| Full gate: unit tests, Android Lint, ktlint, ASCII check, then device tests if one device or emulator is attached | `scripts/dev/check.sh` (`--no-device` to skip device tests) |
| Gradle gate only | `./gradlew check` |
| `:core` unit tests on the JVM | `./gradlew :core:test` |
| One test class / one test | `./gradlew :core:test --tests 'local.photoframe.core.json.JsonParserTest'` / `--tests '*JsonParserTest.reportsErrorPosition'` |
| `:core` suites and `:app` tests on API 27 | `./gradlew connectedDebugAndroidTest`, then `scripts/dev/test-summary.sh` |
| Fix code style | `./gradlew ktlintFormat` |
| Turn non-ASCII characters in Kotlin files into `\u` escapes | `scripts/dev/ascii-escape.sh <file.kt>...` |
| Start the API 27 emulator (1280x800, simulated removable card) | `scripts/dev/emulator.sh` (`--headless`, `--recreate`) |
| Build an APK | `scripts/dev/build.sh debug` or `scripts/dev/build.sh release` |
| Build and install on the one attached device | `scripts/device/install.sh debug` or `scripts/device/install.sh release` |
| Prove the gates still catch violations | `scripts/dev/probe-gates.sh` |
| Task progress in `tasks.md` | `scripts/dev/progress.sh` |
| Create the release key (once) | `scripts/dev/make-keystore.sh` |
| Make the app device owner (kiosk) | `scripts/device/provision.sh release` (`debug` on the emulator) |
| Recovery from a broken update on a provisioned device (task 10.5) | `scripts/device/check-recovery.sh` |
| Settings panel in lock task: swipe, keyboard, saved interval (task 12.4) | `scripts/device/check-settings.sh [debug]` (`release` on the tablet only opens and closes) |
| Modes in the panel through the screen: saved at once, one marked active, deletes kept (task 12.8) | `scripts/device/check-modes.sh` (debug build, emulator) |
| Undo a provisioned debug build | `scripts/device/release-debug.sh` |
| Device checks on a provisioned device | `scripts/device/check-kiosk.sh [debug] [--reboot]`, `scripts/device/check-night.sh [debug]` |
| Screenshot the caption and effects | `scripts/device/check-caption.sh [snow\|confetti]` |
| Card removal during the slideshow | `scripts/device/check-card-removal.sh` |
| Screen, timing and log evidence for spec scenarios (task 11.4) | `scripts/device/check-acceptance.sh` |
| Frame times with an effect (puts a temporary mode on the card) | `scripts/device/check-effect-perf.sh <snow\|confetti> [minutes]` |
| Frame times over 10 minutes | `scripts/perf/frame-times.sh [minutes] [package]` |

Release builds need the signing setup from design D12: the key at `~/.config/photo-frame/release.jks` and `photoframe.storePassword` and `photoframe.keyPassword` in `~/.gradle/gradle.properties`. Without them a release build stops with a message; `check.sh` passes `-Pphotoframe.allowUnsigned` to inspect an unsigned APK.

With the tablet and the emulator both attached, set `ANDROID_SERIAL` (for example `ANDROID_SERIAL=emulator-5554`). Never use `./gradlew installDebug`, which installs on every attached device. Scripts that create a `PhotoFrame` folder refuse a card that already has one, so they never touch real photos.

## Architecture

Two Gradle modules (design D2):

- **`:core`**: plain Kotlin/JVM. All decision logic lives here: JSON, configuration, photo metadata, modes, selection, playlist, logging. It can't see Android classes and is compiled against JDK 8 APIs (`-Xjdk-release=1.8`), because Android 8.1 lacks newer ones.
- **`:app`**: the Android layer, kept thin: activities, views, storage, device policy, alarms and log sinks. Package `local.photoframe`; debug builds are `local.photoframe.debug`.

Every `:core` test suite also runs on the device: the `androidTest` source set includes `core/src/test` (task 3.4). That's why these rules apply:

- **Test names are camelCase.** DEX before API 30 rejects method names with spaces, so no backtick test names.
- **Tests use only public `:core` API.** The device run compiles them in `:app`, a different module, where `internal` declarations are invisible.
- **Fixtures are classpath resources,** loaded through `core/src/test/kotlin/local/photoframe/core/testing/Fixtures.kt`. Never read them by a repository path.
- **Kotlin sources are printable ASCII.** Write non-ASCII as `\u` escapes; `asciiSourceCheck` enforces it. Some editors and tools silently turn `\uXXXX` escapes into raw characters, so check after writing.

Shared building blocks in `:core`:

- `json/`: the project's own RFC 8259 parser and writer, with value positions for error messages. `JsonStrings` is the one string escaper; use it everywhere JSON is written.
- `photo/PhotoEntry.kt`, `photo/Keywords.kt`: the index entry and keyword normalisation (NFC, trim, case-fold).
- `config/FrameConfig.kt`: the `frame.json` version 1 model, with the file's field names.
- `config/FrameConfigWriter.kt`: writes that model back as `frame.json`. The settings panel (`:app` `settings/`) saves through it to `files/frame.json` in the app's storage, which wins over the card's `frame.json` (design D15).
- `time/FrameClock.kt`: the injected clock. All time decisions go through it.

## Device notes

- Instrumented tests run against the debug package. The test runner won't install over an existing debug build; `scripts/dev/check.sh` uninstalls it first and `test-summary.sh` fails on a run with zero tests.
- The emulator's removable card is Android's simulated disk (`sm set-virtual-disk true`), mounted at `/storage/<UUID>` like a real microSD card.
