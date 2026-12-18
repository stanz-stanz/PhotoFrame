# Device facts

Facts about the reference tablet, gathered by `scripts/device/inspect.sh` (task 2.1) and the kiosk spike (task 2.3). The script is read-only: it changes nothing on the tablet.

## Inspection (task 2.1)

- **Android version:** 8.1.0 (API 27), vendor build from 2019
- **Security patch level:** 2019-03-05
- **adb authorisation:** device
- **Time zone and clock:** device and computer clocks agreed within 1 second
- **Accounts:** 0
- **Users:** user 0 (flags 0x13)
- **Device owner:** none
- **Active device admins:** Google Play services' Find My Device admin (`com.google.android.gms/.mdm.receivers.MdmDeviceAdminReceiver`)
- **Volumes (sm):** private mounted null; emulated mounted null
- **Removable card filesystem:** no removable card mounted. The card had been Android adopted storage (encrypted, partitions `android_meta` and `android_expand`); it was erased to MBR with one FAT32 volume.
- **Lock screen:** no secure lock screen
- **Wi-Fi bands:** 2.4 GHz and 5 GHz (BandCapability=0)

## Removal gate (task 2.2)

`scripts/device/removal-gate.sh` was rehearsed on the emulator first, then run on the tablet. It passed with no factory reset:

- **Install:** `adb install -r -t` of the empty, test-only admin `local.photoframe.spike.admin` returned `Success`.
- **Set owner:** `dpm set-device-owner local.photoframe.spike.admin/.SpikeAdminReceiver` returned `Success: Device owner set`, and `dumpsys device_policy` showed it as Device Owner.
- **Remove owner:** `dpm remove-active-admin` on the same component returned `Success: Admin removed`, and `dumpsys device_policy` then showed no Device Owner.
- **Uninstall:** `adb uninstall` returned `Success`.

Checked independently afterwards:
- no "Device Owner" line in `dumpsys device_policy`;
- no spike package installed;
- the only active admin is the original Find My Device admin.

Consequence: a test-only device owner can be removed over adb on this tablet, so the kiosk spike (task 2.3) can start.

## Card inserted

`scripts/device/inspect.sh` was rerun with the card inserted. It found:
- **Volumes (sm):** private mounted null; public:179_65 mounted `<UUID>`; emulated mounted null
- **Removable card filesystem:** `/mnt/media_rw/<UUID>` vfat

The card is portable storage, and its volume UUID also becomes the index key.

## Kiosk spike (task 2.3)

The short form of `scripts/device/kiosk-spike.sh` was rehearsed on the emulator first, then run on the tablet. The spike code and its scripts were deleted afterwards, as the task says.

- **Removable-root detection (D5):** works. `getExternalFilesDirs` plus `isExternalStorageRemovable` gives `/storage/<UUID>`, which is mounted and listable.
- **Self-granted storage permission:** works with no prompt. `setPermissionGrantState` returned true, and the permission was granted.
- **`setKeyguardDisabled`:** accepted (true). `setStatusBarDisabled` was also accepted (true).
- **HOME alias and lock task:** the alias was enabled and made the persistent preferred HOME, and `startLockTask` gave lock task state 1 (locked).
- **Activity recreated on rotation:** with `sensorLandscape`, the activity was created twice at start. The app must keep its state across a configuration change (or declare `configChanges`).
- **Screen timeout:** without a keep-screen-on flag, the normal screen timeout turns the screen off. The app sets `FLAG_KEEP_SCREEN_ON` while showing photos.
- **`lockNow()` inside lock task mode:** turns the screen off (Display Power state OFF 5 s later).
- **Night cycle (D8):** passed. After `lockNow`, an exact alarm with a `FULL_WAKE_LOCK` fired exactly 1800 s later and turned the screen on. The screen was off for the whole 30 minutes. **Decision:** D8's primary approach is used, and the black-screen fallback isn't needed.
- **Reboot:** passed. The app came back by itself as HOME in lock task (state LOCKED) at uptime 47.3 s. The card was already mounted and listable at that moment (5 entries, photos folder present), so there's no race between start and card mount to handle.
- **Release (D7 order):** passed. The preferred HOME was cleared, the alias disabled, lock task stopped, the status bar and keyguard restored, and the device owner cleared (`owner=false`). The spike was uninstalled, and HOME opens the stock launcher. `dumpsys device_policy` shows no device owner.
- **Crash recovery and repeated night cycles:** proven on the emulator rehearsal only (shortened spike).

## What this means for the plan

- **Device owner without a factory reset:** this looks possible. There are no accounts and only one user, which is what `dpm set-device-owner` requires, and no device owner is set yet. Task 2.2 confirms it.
- **Find My Device admin:** it is a device admin, not a device owner, so it doesn't block provisioning.
- **Lock screen:** no PIN, pattern or password is set, so design D7's precondition already holds.
- **Clock:** modes depend on the local date, so the time zone has to be set correctly before provisioning.
- **Adopted storage gone:** with the card erased, the app reads it as portable storage at `/storage/<UUID>`, as design D4 assumes.

## Kiosk on the tablet (task 10.1)

`scripts/device/provision.sh debug` and `scripts/device/check-kiosk.sh debug --reboot` passed on the tablet:

- Home, Back, Recents and the notification shade kept the frame in front and focused.
- After `am crash` and after a plain `kill -9`, the frame was back within 1 to 2 seconds, both before and after a reboot.
- After a reboot the frame was the first app screen and locked, except that with the USB data cable attached the ROM's USB chooser covered it until Home was pressed (D-018).
- **Maintenance screen and release (task 10.3):** the 5-second corner hold opened the maintenance screen (5 photos, no `frame.json`, device owner yes). Release with both confirmations left no device owner and no admin of ours, lock task off, Home on the stock launcher, and the notification shade working again. The debug app was then uninstalled, and the 5 photos on the card were untouched.

## Real photos (task 2.4)

Read-only copies of 5 real photos on the tablet card, dumped with `scripts/fixtures/dump_meta.py`:

- every photo has 2 or 3 person keywords in `dc:subject` and nothing in `lr:hierarchicalSubject`;
- EXIF `DateTimeOriginal` is set, and the XMP has `xmp:CreateDate` and `photoshop:DateCreated` with a time-zone offset;
- there is no EXIF Orientation tag.

## Release build on the tablet (tasks 10.1, 10.5)

The release build is device owner on the tablet, reading a card with real photos (no `frame.json`):

- `scripts/device/provision.sh release` passed; after its reboot the USB chooser covered the frame and Home was pressed (D-018).
- `scripts/device/check-kiosk.sh` passed: Home, Back, Recents and the shade keep the frame, and it was back within 1 s after a crash.
- `scripts/device/check-recovery.sh` passed: a build that crashes at start, installed with `install -r`, kept the app device owner, and `scripts/device/install.sh release` brought the frame back, locked. The first run showed that Android's crash-loop guard can finish the new frame as it starts, so `install.sh` now starts the frame after installing on a provisioned device.
