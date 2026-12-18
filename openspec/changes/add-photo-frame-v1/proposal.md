# Proposal

## Why

An unused tablet (Android 8.1, a low-end quad-core processor, 2 GB RAM, 1280×800) is to become a dedicated family photo frame. Existing photo-frame apps are ad-supported, depend on their vendor, and cannot show date-driven themes such as a birthday or Christmas. A small app of our own, with no network access, removes the dependency and allows those themes.

## What Changes

- New Android app, installed directly over `adb` (no store), with no network permission.
- Plays a full-screen slideshow of JPEGs that the owner copies to the tablet's microSD card.
- Reads each photo's embedded keywords (including person keywords) and capture date, and selects photos from them.
- Reads one configuration file on the card that defines slideshow settings, a night schedule, and **modes**: themes active on given dates (for example a person's birthday or a Christmas period). Each mode has an animated overlay (snow or confetti), an optional caption, a priority, and an optional photo filter, and falls back to the normal photo set when no photos match its filter.
- Runs as a locked kiosk: it is the tablet's home screen, starts at boot, keeps the screen on, cannot be left by accident, and turns the screen off at night. A hidden gesture opens a maintenance screen for status, a manual mode override, and a controlled exit from kiosk mode.
- Writes a bounded diagnostic log that can be pulled over `adb`.

Out of scope for this change: any transfer from the NAS or other network source, face recognition on the tablet, video, editing photos on the tablet, remote control, and any additional mode effects beyond snow and confetti.

## Capabilities

### New Capabilities

- `photo-library`: Discovering photos on the microSD card, reading their keywords and capture dates, keeping a persistent index, and handling a card that is missing, removed or changed.
- `slideshow`: Full-screen display of photos, including order, timing, transitions, and safe handling of oversized or unreadable files.
- `frame-config`: The configuration file on the card: its location, format, validation, reload, and how errors are shown.
- `modes`: Date-driven themes: activation rules, priority, photo selection with fallback, captions, and manual override.
- `overlay-effects`: Animated overlays drawn above the slideshow (snow, confetti) and their performance limits.
- `kiosk`: Dedicated-device behaviour: home screen, boot start, lock task, screen-on and night schedule, maintenance access, and release from device-owner mode.
- `diagnostics`: Structured, bounded, on-device logging that can be retrieved without network access.

### Modified Capabilities

None. This is the first change in the project.

## Impact

- New Android application project in this repository (Kotlin, Gradle wrapper), plus scripts for build, install, provisioning, and performance measurement.
- Tablet: the app becomes the device owner. Provisioning requires that the tablet has no accounts, which may require a factory reset.
- The owner's workflow: photos exported with their metadata, and a configuration file maintained on a computer and copied to the card.
- Requires a release signing key kept outside the repository and backed up. Without that key, the installed device-owner app cannot be updated.
