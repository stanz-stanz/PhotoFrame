# PhotoFrame

Give your Android tablet a second life as a photo frame.

An Android app that turns an old tablet into a locked-down photo frame. It was built for and tested on an Android 8.1 (API 27) tablet with a 1280×800 screen and 2 GB of RAM.

- Shows JPEG photos from the tablet's microSD card.
- No network permission, no ads, no accounts.
- Modes for birthdays and holidays: snow or confetti, a caption, and only the photos of chosen people, found by the keywords in each photo's metadata.
- Screen off at night.
- Kiosk mode: the frame is the home screen. It starts after a reboot and comes back after a crash.
- Settings on the tablet, in a panel swiped in from the left edge.

## Screenshots

Taken on the emulator with plain test images in place of photos.

| | |
|---|---|
| ![Birthday mode: confetti and a caption](docs/screens/caption-light-confetti.png) | ![Christmas mode: snow and a handwritten caption](docs/screens/caption-dark-snow.png) |
| Birthday mode: confetti and a caption | Christmas mode: snow, caption in the handwriting font |
| ![Settings panel with caption style](docs/screens/settings/caption-style.png) | ![Settings panel with two modes](docs/screens/settings/modes.png) |
| Settings panel: slideshow, night and caption style | Settings panel: modes, one active now |

## Documents

| File | For |
|---|---|
| [INSTALL.md](INSTALL.md) | Preparing photos, the card and the tablet; installing, updating, removing |
| [USER-MANUAL.md](USER-MANUAL.md) | Using the frame: settings, modes, maintenance screen, stopping and starting |
| [docs/development.md](docs/development.md) | Development: commands, architecture, device notes |
| [docs/decisions.md](docs/decisions.md) | Decisions taken during implementation |
| [docs/acceptance.md](docs/acceptance.md) | Evidence for each spec scenario |
| [docs/perf.md](docs/perf.md) | Performance results |
| [openspec/changes/add-photo-frame-v1/](openspec/changes/add-photo-frame-v1/) | Plan: proposal, specs, design, tasks |

## Layout

| Path | Contents |
|---|---|
| `core/` | Plain Kotlin/JVM: configuration, photo metadata, modes, selection, logging |
| `app/` | Android layer: activity, views, storage, device policy |
| `config/` | `frame.json` example and JSON schema |
| `scripts/dev/` | Build, test gate, emulator |
| `scripts/device/` | Install, provision and on-device checks |
| `scripts/perf/` | Frame times, indexing benchmark, soak |

## Build and test

Requires the Android SDK (path in `local.properties`) and JDK 17.

```
scripts/dev/check.sh            # unit tests, lint, style, device tests if a device is attached
scripts/dev/build.sh release    # signed APK (key: INSTALL.md)
```

## License

GNU General Public License v3.0. See [LICENSE](LICENSE).
