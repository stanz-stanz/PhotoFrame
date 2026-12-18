# Acceptance: add-photo-frame-v1

This file records every scenario in `openspec/changes/add-photo-frame-v1/specs/` with the evidence for it (task 11.4). A row counts as evidence only when the cited test, script run or screenshot observes the scenario's whole THEN clause; where only part of it is observed, for example the `:core` logic but not what the screen shows, the row says `NO EVIDENCE` and the Where column names the partial test and what is missing.

**Result: 82 of 83 scenarios have evidence; 1 has `NO EVIDENCE`.**

How to read the Where column:

- **JVM + device:** a `:core` unit test. It runs on the JVM (`./gradlew :core:test`) and on API 27 in the instrumented run (task 3.4).
- **Emulator:** an `:app` instrumented test or a script run on the API 27 emulator. `CardTest` and `LibraryTest` are skipped when no removable card is present, so they count as emulator evidence only.
- **Tablet:** a run on the reference tablet.
- **Developer, 2026-12-16:** a result the developer reported on 2026-12-16 that isn't yet in the other docs.

The owner dropped tablet runs that need a test card (D-019), so emulator runs stand in for them.

## diagnostics

| Scenario | Evidence | Where |
|---|---|---|
| Indexing finished | `LibraryTest.cardFolderIsIndexedAndLogged`: exactly one `library.indexed` line, with `photos` = 2 and the fields `photos`, `reread`, `removed` and `durationMs`. | Emulator |
| Configuration rejected | `LibraryTest.configRejectedListsEveryProblem`: a frame.json with two problems gives one `warn` `config.rejected` entry whose `problems` lists both. `scripts/device/check-acceptance.sh`: the logged entry lists `$.intervalSeconds` and `$.night.start` with their positions. | Emulator; Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Long-running frame | `LogSinksTest.moreThanFiveMegabytesStaysWithinFiveAndKeepsTheNewest`: after 6 MB is written, the total is at most 5 MB, the last line written is the last line in `frame.log`, and the first line is gone. | Emulator |
| Pull the log | `scripts/device/pull-logs.sh debug` copied `frame.log` (15572 bytes) from the app's storage to the Mac. The release build was pulled the same way for task 4.3. | Emulator, 2026-12-16 |
| Unreadable photo is logged | `SlideshowTest.truncatedJpegIsSkippedAndLogged`: the `photo.unreadable` entry names `bad.jpg` and its `reason` is the decoder's error. `scripts/device/check-acceptance.sh`: `garbage.jpg` is logged with `"reason":"not a JPEG: no start-of-image marker"` and no entry has keywords. `LoggerTest.rejectsKeywordAndCaptionFieldNamesInAnyForm`. | Emulator; Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |

## frame-config

| Scenario | Evidence | Where |
|---|---|---|
| Valid file is applied | `scripts/device/check-acceptance.sh`: with `intervalSeconds` 20, the photo changed after 19 and 20 s (timed from screenshots). `FrameConfigValidatorTest.validFileSetsInterval`. | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Card without a configuration file | `scripts/device/check-acceptance.sh`: with no frame.json, photos changed every 30 s, and with one photo no text was on screen for 70 s (`docs/screens/acceptance/one-photo.png`). `FrameConfigLoaderTest.missingFileRunsWithDefaultsAndNoNotice`. | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Misspelt field name | `FrameConfigValidatorTest.misspeltFieldIsReportedByNameAtItsKey`: one problem at path `$.intervall`, line 3, column 3, with the message `unknown field "intervall"`. | JVM + device |
| Several problems | `FrameConfigValidatorTest.severalProblemsAreAllReportedInFileOrder`: the date `02-30` and an interval of 2 give two problems, each with its path, line and column. `FrameConfigLoaderTest.rejectedFileListsEveryProblem` confirms this through the loader. | JVM + device |
| Invalid file does not stop the frame | `scripts/device/check-acceptance.sh`: with an invalid frame.json, a photo was on screen with "frame.json has errors: using defaults. See the maintenance screen." (`docs/screens/acceptance/config-invalid-notice.png`). | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Problems are readable on the tablet | `scripts/device/check-acceptance.sh`: the maintenance screen listed both problems with path, line and column (`docs/screens/acceptance/maintenance-problems.png`). | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Corrected file | `scripts/device/check-acceptance.sh`: after the corrected frame.json and a remount, the notice was gone and photos were shown (`docs/screens/acceptance/config-corrected.png`). `FrameConfigLoaderTest.correctedFileClearsTheNotice`. | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Example stays valid | `FrameConfigValidatorTest.exampleFileValidatesToTheExpectedConfig`: `config/frame.example.json` validates with no problems to the expected configuration. `core/build.gradle.kts` puts it on the test classpath. `FrameConfigLoaderTest.exampleFileLoads` also covers it. | JVM + device |
| Interval changed on the tablet | `SettingsPanelTest.changeIsSavedAtOnceWithoutRescanAndSurvivesRestart`: tapping + (30 to 45 s), with no Save button, gives a Ready state with interval 45 from the tablet, with the same photo list (no rescan), and 45 again after the activity is recreated. `scripts/device/check-settings.sh debug`: `settings.saved` with `intervalSeconds` 45, then the photo changed after 45 s (timed from screenshots). | Emulator, in lock task, 2026-12-16 |
| Invalid settings are not saved | `SettingsPanelTest.invalidModeListsTheProblemAndSavesNothing`: leaving a mode with a blank name keeps its page open with "Must not be blank" listed, and nothing is saved. `LibraryTest.invalidSettingsAreNotSaved`. The scenario's wording uses a cleared name: the panel picks dates with pickers, so a date like `13-45` can't be entered. | Emulator |
| Saved settings win over the card | `LibraryTest.savedSettingsWinOverTheCardFile`: with a card `frame.json` of 45 s and saved settings of 20 s, the library applies 20 from the tablet; after the saved settings are cleared, 45 from the card. `LibraryTest.leftoverTempFileIsIgnored` covers a write cut off by a power loss. | Emulator |

## kiosk

| Scenario | Evidence | Where |
|---|---|---|
| Power cycle | `scripts/device/check-kiosk.sh debug --reboot` passed: after a reboot the frame was the first app screen, in lock task. | Tablet: `docs/device-facts.md` (task 10.1), confirmed by the developer 2026-12-16. Caveat (D-018): with a USB data cable to a computer, the ROM's USB chooser covered the frame until Home was pressed. A reboot on the charger is still to be confirmed. |
| Process is killed | `scripts/device/check-kiosk.sh debug --reboot`: after `am crash` and after a plain `kill -9`, the frame was back within 1 to 2 seconds, before and after a reboot. | Tablet: `docs/device-facts.md` (task 10.1), D-017, confirmed by the developer 2026-12-16 |
| Buttons pressed | `scripts/device/check-kiosk.sh debug --reboot`: after Home, Back, Recents and the notification shade, the frame was still resumed and focused. | Tablet: `docs/device-facts.md` (task 10.1), confirmed by the developer 2026-12-16 |
| Long daytime run | NO EVIDENCE | Waits for the soak on the owner's installed frame (task 11.3): `scripts/perf/soak.sh` records the screen state every 10 minutes. |
| Night across midnight | `NightScheduleTest.exactlyStartIsNight`, `NightScheduleTest.exactlyEndIsDay` and `NightScheduleTest.secondBeforeStartIsDay`: for 23:00 to 07:00, the night starts at 23:00 and ends at 07:00 the next day. `scripts/device/check-night.sh debug` passed: screen OFF during the night and ON after it. | JVM + device; Emulator: task 10.2, confirmed by the developer 2026-12-16. Caveat: the device run used a 2-minute night that doesn't cross midnight. |
| Started during the night | The frame was started inside a night (14:57-15:06): the screen was OFF 20 s later, and ON again after the night ended (`night.ended` at 15:06:00). `NightScheduleTest.bootAtTwoInsideNightAcrossMidnight`. | Emulator: `scripts/device/check-night.sh debug`, part 2, 2026-12-16. Caveat: started with `am start`, not a boot. |
| Someone wakes the frame at night | After the power button the screen was ON and animating; still ON at 4 min 40 s; OFF at 5 min 20 s. `NightScheduleTest.wakeAtTwoTurnsOffFiveMinutesLater`. | Emulator: `scripts/device/check-night.sh debug`, part 2, 2026-12-16 |
| Hidden gesture | `MaintenanceTest.holdingTheCornerFiveSecondsOpensTheScreen`: not open at 4.5 s, open at 5.5 s. `MaintenanceTest.liftingBeforeFiveSecondsDoesNothing`. On the tablet, a 5-second corner hold opened the maintenance screen. | Emulator; Tablet: `docs/device-facts.md` (task 10.3) |
| Ordinary touches are ignored | `scripts/device/check-acceptance.sh`: after a tap and two swipes on the photo (neither from the left edge), the frame was still focused, nothing opened, and the photo stayed for the next 70 s. `MaintenanceTest.holdingElsewhereDoesNothing`. | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Forgotten maintenance screen | `MaintenanceTest.screenClosesItselfWithoutATouch`: `MaintenanceView.TIMEOUT_MS` is 120000, and with a shortened timeout the screen closes by itself. | Emulator |
| Edge swipe opens the panel | `SettingsPanelTest.swipeFromTheLeftEdgeOpensThePanel`. `scripts/device/check-settings.sh debug`: `input swipe` from x = 3 opened the panel in lock task (`docs/screens/settings/panel.png`); the on-screen keyboard came up for the mode name with no status or title bar (`docs/screens/settings/keyboard.png`), the Caption field was panned above it (`docs/screens/settings/caption-keyboard.png`), the day and time pickers opened and closed with the frame still pinned (`picker-day.png`, `picker-time.png`), and after Close the bars were hidden and the frame was locked. | Emulator, in lock task, 2026-12-16. The on-glass swipe on the tablet is task 12.6, after the soak. |
| Deleted mode stays deleted | `scripts/device/check-modes.sh` through the screen: two modes added for today were saved and exactly one row read "Active now" (`docs/screens/settings/modes.png`); deleting one and closing the panel with a swipe left one saved mode; deleting the other left none, and the log showed `mode.changed` to none. | Emulator, 2026-12-16 |
| Lighter caption band | `SettingsPanelTest.captionBackgroundAndSizeAreSavedAndApplied`: two taps on Less Background saved 40 % and the frame's caption band became alpha 102 of 255; one tap on More Text size saved 38 and the caption's text grew by 38/34. `scripts/device/check-settings.sh debug`: in lock task, 40 %, size 38 and Serif from the font list (`docs/screens/settings/font-picker.png`) were saved as `captionStyle`, with the preview in `docs/screens/settings/caption-style.png`. | Emulator, in lock task, 2026-12-16 |
| Unknown font | `FrameConfigValidatorTest.captionStyleOutOfRangeAndUnknownFontAreRejected`: `"comic"` is reported at `$.captionStyle.font` with the allowed fonts, 101 % at `$.captionStyle.backgroundOpacity`, and size 73 at `$.captionStyle.textSize`. | JVM + device |
| Swipe in the middle does nothing | `SettingsPanelTest.swipeFromTheMiddleDoesNothing`: a swipe from 400 dp to 700 dp opens neither the panel nor the maintenance screen. | Emulator |
| Forgotten panel | `SettingsPanelTest.panelClosesItselfWithoutATouch`: `SettingsPanel.TIMEOUT_MS` is 120000; with a shortened timeout, an unsaved change, then no touch, the panel closes and nothing is saved. | Emulator |
| Owner wants the tablet back | Release with both confirmations left no device owner, lock task off and Home on the stock launcher. The app was then uninstalled. | Tablet: `docs/device-facts.md` (task 10.3), confirmed by the developer 2026-12-16. Caveat: the doc doesn't say the uninstall was done from Android settings. |
| Installed but not provisioned | `scripts/device/check-acceptance.sh` (not provisioned): photos were shown, and the maintenance screen said "Device owner: no - kiosk features are unavailable" (`docs/screens/acceptance/maintenance-problems.png`). `MaintenanceViewTest.notProvisionedIsReported`; `KioskTest.unprovisionedFrameIsNotPinnedAndNotHome`. | Emulator |
| Provisioned tablet | Kiosk spike: the self-granted storage permission worked with no prompt. The provisioned app then read the owner's card (5 photos), and `check-kiosk.sh` found the frame focused, with no dialog over it. | Tablet: `docs/device-facts.md` (tasks 2.3, 10.1 and 10.3) |
| Installed permissions | `scripts/dev/check.sh` runs `scripts/device/check-permissions.sh --apk` on the release APK (`aapt2 dump permissions`), and `scripts/device/check-permissions.sh` on the installed signed release (`dumpsys package`): no network permission in either. | Computer, release APK; Emulator, installed release signed with the release key, 2026-12-16 |

## modes

| Scenario | Evidence | Where |
|---|---|---|
| Birthday mode is loaded | `FrameConfigValidatorTest.birthdayModeIsLoaded`: the mode `Sam birthday` (`03-14`, `confetti`, caption `Happy birthday, Sam`) validates with no problems to the expected definition. | JVM + device |
| On the day | `ModeResolverTest.singleDateIsActiveOnTheDay` (14 March 09:00), with `ModeResolverTest.singleDateCoversWholeDayBoundaries` (00:00:00 and 23:59:59). | JVM + device |
| Day after | `ModeResolverTest.singleDateIsInactiveTheDayAfter`: no mode at 15 March 00:00. | JVM + device |
| Leap-day birthday in a common year | `ModeResolverTest.leapDayModeIsActiveOnTwentyEighthInCommonYears` (28 February 2027 12:00); `DateRulesTest.leapDayMatchesTwentyEighthInCommonYears`. | JVM + device |
| Range within a year | `ModeResolverTest.rangeWithinYearIsActive` (10 December); `DateRulesTest.rangeWithinYearIsInclusive`. | JVM + device |
| Range across the new year | `ModeResolverTest.rangeAcrossNewYearIsActive` (3 January 2027); `DateRulesTest.rangeAcrossNewYearMatchesBothSides`. | JVM + device |
| Birthday during Christmas | `ModeResolverTest.birthdayDuringChristmasWinsByPriority`: on 20 December, priority 20 beats priority 10. | JVM + device |
| Mode starts while running | `ModeResolverTest.modeStartsWhileRunning`: the same resolver gives no mode at 13 March 23:59:59 and the birthday at its reported next evaluation, 14 March 00:00. | JVM + device. Caveat: `scripts/device/check-midnight.sh` exists and task 7.3 is ticked, but no run output is recorded. Since D-016 the app resolves the mode at each photo change. |
| Clock reset after the battery ran flat | `ModeResolverTest.clockBeforeBuildYearIsInvalid`: no mode and an invalid clock for 1 January 2010 with build year 2026. `MaintenanceViewTest.invalidClockIsReported`: the screen then says "Clock: NOT valid" and "Mode: none". | JVM + device; Emulator. Caveat: the device clock itself was not set back. |
| Person filter | `PhotoSelectorTest.personFilterSelectsExactlyTaggedPhotos`: the filter `Sam` selects exactly the two photos tagged `sam`. | JVM + device |
| Keyword or capture date | `PhotoSelectorTest.keywordOrCaptureDateSelectsBoth`: the photos tagged `christmas` and the photos taken in December of any year. `PhotoSelectorTest.undatedPhotosMatchOnlyByKeyword`. | JVM + device |
| Birthday before anyone is tagged | `PhotoSelectorTest.birthdayBeforeAnyoneIsTaggedShowsAllWithCaptionAndEffect`: all photos are selected (reason `NO_MATCH`), and the active mode keeps the caption `Happy birthday, Sam` and the effect `CONFETTI`. | JVM + device |
| Caption is shown | Screenshots `docs/screens/caption-light.png` and `docs/screens/caption-dark.png`: `Happy birthday, Sam` is readable on a white photo and on a black photo. | Emulator: task 8.3, `scripts/device/check-caption.sh` |
| Test a mode before the day | `ModeResolverTest.overrideTestsModeBeforeTheDayUntilMidnight`: an override set on 1 March gives the birthday (source `OVERRIDE`) until 23:59:59, and the date rules apply again from 2 March 00:00. | JVM + device. Caveat: choosing the mode on the maintenance screen is not tested. |

## overlay-effects

| Scenario | Evidence | Where |
|---|---|---|
| Snow during a Christmas mode | `scripts/device/check-acceptance.sh`: 3936 pixels changed between two shots, and flakes were in the top third after several seconds (`docs/screens/acceptance/snow-moving.png`). `EffectViewTest.activeEffectGetsFrames`. | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Confetti during a birthday mode | `scripts/device/check-acceptance.sh`: 9396 pixels changed between shots 0.5 s apart (`docs/screens/acceptance/confetti-moving.png`); `docs/screens/caption-light-confetti.png` shows several colours. `EffectsLoaderTest.shippedFileLoadsWithAllPairs`. | Emulator: `docs/screens/acceptance/run-2026-12-16.txt`. Caveat: rotation is not measured separately. |
| Default intensity | `FrameConfigValidatorTest.effectAndIntensityAreParsed`: a mode with no `intensity` gets `MEDIUM`. | JVM + device |
| Transition under the effect | `scripts/device/check-acceptance.sh`: over 12 shots across two crossfades the snow's near-white pixel count stayed between 504 and 820, never dropping to a restart. | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Measured on the tablet | Dropped by the owner (D-019): no tablet run needs a test card. `scripts/device/check-effect-perf.sh` for 10 minutes each at high: snow 95th percentile 12 ms, confetti 13 ms (`docs/perf.md`). | Emulator, in place of the tablet (D-019) |
| Night schedule | With snow active, 0 frames were rendered in 20 s with the screen off at night, and 179 frames in 5 s after waking. `EffectViewTest.noCallbacksWhenHiddenOrStopped`. | Emulator: `scripts/device/check-night.sh debug`, part 2, 2026-12-16 |

## photo-library

| Scenario | Evidence | Where |
|---|---|---|
| Photos in the folder and in subfolders | `LibraryTest.cardFolderIsIndexedAndLogged`: `sam.jpg` and `2024/alex.JPG` on the card are both in the index. `PhotoScannerTest.photosInNestedFoldersUseSlashPaths`. | Emulator; JVM + device |
| Photos outside the folder are ignored | `LibraryTest.cardFolderIsIndexedAndLogged`: `outside.jpg`, in a folder beside `PhotoFrame`, is not in the index, which holds exactly the two photos inside it. | Emulator |
| Hidden metadata files are skipped | `PhotoScannerTest.dotFilesAndDotFoldersAreSkipped`: of `IMG_1.jpg`, `._IMG_1.jpg` and the dot folders, only `IMG_1.jpg` remains. | JVM + device |
| Other formats are skipped | `PhotoScannerTest.extensionsMatchInAnyCaseAndOtherFormatsAreIgnored`: `a.JPG` is kept, and `e.heic` and `f.png` are not. `LibraryTest.cardFolderIsIndexedAndLogged` also leaves out `notes.txt` on the card. | JVM + device; Emulator |
| Person keyword is found | `ExportFixturesTest` reads fixtures in the layout of real exported photos (D-020); `scripts/fixtures/dump_meta.py` showed 5 real exports carry person keywords in `dc:subject` (`docs/device-facts.md`). `PhotoSelectorTest.personFilterSelectsExactlyTaggedPhotos`. | JVM + device; real exports read on a computer |
| Accented name in different Unicode forms | `PhotoMetadataReaderTest.decomposedAccentMatchesComposedFilter`: the decomposed form (`Jose` + U+0301) is read as the composed form. `PhotoSelectorTest.keywordsCompareNormalisedOnBothSides`: a composed filter finds the decomposed keyword. `KeywordsTest.decomposedAndComposedAccentsCompareEqual`. | JVM + device |
| Photo without keywords | `PhotoMetadataReaderTest.noXmpGivesNoKeywordsAndNoWarning`: no XMP gives an empty keyword set. `PhotoIndexerTest.firstScanReadsEveryPhotoAndSavesTheIndex`: every scanned photo is in the index. | JVM + device |
| EXIF date present | `PhotoMetadataReaderTest.exifDateIsReadInBothByteOrders`: `2019:12:24 18:30:00` is read as 24 December 2019, 18:30. | JVM + device |
| No usable date | `PhotoMetadataReaderTest.noDateAnywhereMeansUnknown`: the capture date is null. `PhotoIndexerTest.unreadableMetadataIsIndexedWithWarningNamingTheFile`: a photo with a null date stays in the index. | JVM + device |
| Restart with an unchanged card | `PhotoIndexerTest.unchangedRescanReadsNoMetadata`: no metadata is read again; the unchanged rescan of 10,000 photos took 0.5 s (`docs/perf.md`). D-021: that rescan counts as not waiting for indexing. | JVM + device; Emulator |
| Photos added and removed | `PhotoIndexerTest.addedPhotoIsReadAndDeletedPhotoIsDropped`: only `c.jpg` is read, and the deleted `b.jpg` is no longer in the entries that the slideshow receives. | JVM + device |
| Corrupt XMP block | `scripts/device/check-acceptance.sh`: `bad-xmp.jpg` was logged as `photo.unreadable` with "malformed XMP" and was still indexed. `PhotoIndexerTest.unreadableMetadataIsIndexedWithWarningNamingTheFile`. | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Card mounts late after boot | `scripts/device/check-card-removal.sh` passed: when the card was mounted again, the slideshow replaced the missing-card message with no user action. `CardTest.cardIsFoundLostAndFoundAgainWithEvents`: the watcher reports the mount. | Emulator: lead, 2026-12-16. Caveat: the app was started with the card in, not before the card was mounted. |
| Card removed during the slideshow | `scripts/device/check-card-removal.sh` passed: "Insert the photo card." was on screen within 1 s of the unmount, in the same process. `CardTest.cardIsFoundLostAndFoundAgainWithEvents`: the card is gone and the removal event arrives within 5 s. | Emulator: lead, 2026-12-16 |
| Different card inserted | `PhotoIndexStoreTest.indexForAnotherVolumeIsNotUsed`: card B never gets card A's index. `PhotoIndexerTest.storedIndexIsOnlyABaselineUntilAScanConfirmsIt`: the library is only what the scan of the mounted card finds. | JVM + device. Caveat: no run with two physical cards. |
| Folder without photos | `scripts/device/check-acceptance.sh`: "No photos found. Put JPEG photos in the PhotoFrame/photos folder on the card." (`docs/screens/acceptance/no-photos.png`). | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |

## slideshow

| Scenario | Evidence | Where |
|---|---|---|
| Portrait photo on a landscape screen | `SlideshowTest.portraitPhotoIsCentredWithoutCropping`: in a 1280x800 view the photo is drawn from x 390 to 890 and y 0 to 800, which is 500x800 and centred. | Emulator. Caveat: the source photo is 500x800, not 800x1280, and the black bars are not checked pixel by pixel. |
| Camera photo with an orientation tag | `SlideshowTest.orientationSixIsShownUpright`: a 400x200 photo stored sideways with orientation 6 decodes as 200x400 with the red half at the top. | Emulator |
| Exported photo | `SlideshowTest.portraitPhotoIsCentredWithoutCropping` and `SlideshowTest.fullSizeOriginalIsDecodedNearScreenSize` decode with orientation 1 and keep the original's proportions. Real exports have no Orientation tag (`docs/device-facts.md`), which `PhotoMetadataReaderTest.missingOrInvalidOrientationIsNormal` and `ExportFixturesTest` read as normal. | Emulator; JVM + device |
| Default interval | `scripts/device/check-acceptance.sh`: with no frame.json, the photo changed after 30 and 30 s. | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Next photo is shown | `scripts/device/check-acceptance.sh`: blended frames were seen between the red and blue photos, and none of 534 samples was black. | Emulator: `docs/screens/acceptance/run-2026-12-16.txt`. Caveat: sampled about 5 times a second, not every frame. |
| Full cycle | `ShufflePlaylistTest.fullCycleShowsEachOfFiftyPhotosOnce`; `ShufflePlaylistTest.everyCycleIsPermutationWithoutBoundaryRepeatOverManySeeds` (500 seeds). | JVM + device |
| No back-to-back repeat between cycles | `ShufflePlaylistTest.newCycleDoesNotStartWithLastPhotoOfPreviousCycle` (200 seeds); `ShufflePlaylistTest.everyCycleIsPermutationWithoutBoundaryRepeatOverManySeeds`; `ShufflePlaylistTest.tenThousandItemCycleIsPermutation`. | JVM + device |
| Selection of one photo | `scripts/device/check-acceptance.sh`: one photo stayed for 70 s and no text was on screen (`docs/screens/acceptance/one-photo.png`). `ShufflePlaylistTest.selectionOfOnePhotoKeepsReturningIt`. | Emulator: `docs/screens/acceptance/run-2026-12-16.txt` |
| Mode starts at midnight | `ShufflePlaylistTest.selectionChangeTakesEffectAtNextItem`: the photo already taken comes from the old selection, and the next photos come from the new one. | JVM + device. Under D-015 and D-016 the app resolves the mode when the interval ends and switches at that transition. |
| Full-size original on the card | `SlideshowTest.fullSizeOriginalIsDecodedNearScreenSize`: a 6000x4000 JPEG decodes at 1500x1000, enough to fill 1280x800, with no out-of-memory error. | Emulator |
| Truncated JPEG | `SlideshowTest.truncatedJpegIsSkippedAndLogged`: the truncated `bad.jpg` decodes as null, the good photo is shown instead, and a `photo.unreadable` warning names `bad.jpg`. | Emulator |
