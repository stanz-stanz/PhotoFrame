# Install

Takes a blank microSD card and a tablet to a running frame. Run the commands on a computer with `adb`, from the repository folder.

## 1. Prepare the photos

- **JPEG**, full size or a long edge of about 2048 px to save space.
- **Capture date** in the EXIF or XMP metadata. Modes can pick photos by the date they were taken.
- **People** as keywords in the XMP metadata (`dc:subject`), one keyword per person, for example `Sam`. Modes pick a person's photos by these keywords. Most photo managers write them when exporting with metadata included.

Keyword matching ignores case, surrounding spaces and accent encoding.

## 2. Prepare the card

1. Format it **FAT32** with an MBR partition table.
2. Create the folders:

   ```
   PhotoFrame/
     photos/        the JPEGs; subfolders allowed
     frame.json     optional, see step 7
   ```

3. Put it in the tablet. When asked, choose **portable storage**, never internal storage.

Names starting with a dot (such as `._` metadata files) are skipped.

## 3. Create the release key (once)

The tablet accepts only updates signed with the same key. Losing it means releasing, uninstalling and provisioning again.

1. Run `scripts/dev/make-keystore.sh`. It asks for a password and creates `~/.config/photo-frame/release.jks`.
2. Add to `~/.gradle/gradle.properties`:

   ```
   photoframe.storePassword=<password>
   photoframe.keyPassword=<same password>
   ```

3. Back up `release.jks` and the password outside the computer.

## 4. Prepare the tablet

1. Set the time zone. Keep Wi-Fi on: Android uses it to keep the clock right, and modes depend on the date. The app itself has no network access.
2. Remove every account (Settings > Accounts) and any screen lock (Settings > Security). Otherwise Android refuses device owner.
3. Turn on Developer options > USB debugging. Connect and accept "Always allow from this computer". Keep it on: it is the way in for updates and fixes.

## 5. Install and provision

```
scripts/device/provision.sh release
```

It does the following:
- checks the tablet;
- installs the app and makes it device owner;
- reboots once and confirms the frame comes up first and locked.

If `dpm` still refuses, the fallback is a factory reset, which erases the tablet. Do it only on purpose.

Check the kiosk: `scripts/device/check-kiosk.sh release` (add `--reboot` to include a reboot).

Then unplug from the computer, connect the charger, and restart. The frame comes up within about a minute.

## 6. Update, logs, recovery

| Task | Command |
|---|---|
| Update | `scripts/device/install.sh release` (same key; stays device owner) |
| Broken update | Install a fixed build the same way |
| Copy logs to the computer | `scripts/device/pull-logs.sh` |

## 7. Optional: frame.json

Initial settings written on the computer. They are used only until the first change made on the tablet. Start from `config/frame.example.json`, copy it to `PhotoFrame/frame.json`. Schema: `config/frame.schema.json`.

| Field | Meaning |
|---|---|
| `intervalSeconds` | 5 to 3600, default 30 |
| `night` | `{ "start": "23:00", "end": "07:00" }`, may pass midnight; omit for always on |
| `captionStyle` | `backgroundOpacity` 0 to 100 (default 60), `font` (`sans`, `light`, `condensed`, `serif`, `mono`, `casual`, `cursive`), `textSize` 16 to 72 (default 34) |
| `modes[]` | `name`, `effect` (`snow`, `confetti`, `none`), and `date` (`MM-DD`) or `range` (`{ "from": "12-01", "to": "12-26" }`) |
| `modes[].intensity` | `low`, `medium` (default), `high` |
| `modes[].caption` | Text shown while the mode is active |
| `modes[].priority` | Higher wins on the same day; default 0 |
| `modes[].filter` | `keywords` and `captureRanges`; a photo matches either. No match: all photos |

The file is read at start, when the card is put back, and on **Reload configuration and photos** (maintenance screen). If it has a mistake, the frame runs on defaults, shows a notice at the top right, and lists the problems on the maintenance screen.

## 8. Remove

1. Maintenance screen: **Release from kiosk mode (for good)**, and confirm twice.
2. Home now opens the normal launcher. Uninstall in Settings > Apps.

Getting the frame back means repeating step 5.
