# Spec Delta

## Purpose

Finds the photos on the tablet's removable microSD card, reads the keywords and capture date embedded in each one, and keeps an index of them so that the slideshow and modes can select photos quickly and correctly.

## ADDED Requirements

### Requirement: Photo location
The system SHALL treat the folder `PhotoFrame/photos` at the root of the removable card, including its subfolders, as the only source of photos.

#### Scenario: Photos in the folder and in subfolders
- **GIVEN** the card holds `PhotoFrame/photos/a.jpg` and `PhotoFrame/photos/2024/b.jpg`
- **WHEN** the library is indexed
- **THEN** both photos are in the index

#### Scenario: Photos outside the folder are ignored
- **GIVEN** the card holds `DCIM/c.jpg`
- **WHEN** the library is indexed
- **THEN** `c.jpg` is not in the index

### Requirement: Accepted files
The system SHALL index only files whose extension is `.jpg` or `.jpeg` in any letter case, and SHALL skip any file or folder whose name starts with a dot.

#### Scenario: Hidden metadata files are skipped
- **GIVEN** the folder holds `IMG_1.jpg` and `._IMG_1.jpg` written by another computer
- **WHEN** the library is indexed
- **THEN** only `IMG_1.jpg` is in the index

#### Scenario: Other formats are skipped
- **GIVEN** the folder holds `a.JPG`, `b.heic` and `c.png`
- **WHEN** the library is indexed
- **THEN** only `a.JPG` is in the index

### Requirement: Keyword extraction
The system SHALL read each photo's keywords from its embedded XMP subject list, including person keywords, and SHALL compare keywords ignoring letter case, surrounding spaces and Unicode normalization differences.

#### Scenario: Person keyword is found
- **GIVEN** an exported photo with the person keyword `Sam`
- **WHEN** the library is indexed
- **THEN** the photo is found by a selection for keyword `sam`

#### Scenario: Accented name in different Unicode forms
- **GIVEN** a photo whose keyword is `José` in decomposed Unicode form
- **WHEN** a selection asks for `José` in composed form
- **THEN** the photo is found

#### Scenario: Photo without keywords
- **GIVEN** a photo with no XMP data
- **WHEN** the library is indexed
- **THEN** the photo is in the index with an empty keyword list

### Requirement: Capture date extraction
The system SHALL read each photo's capture date from the EXIF original date-time, then from the XMP creation date if the EXIF value is missing, and SHALL record the date as unknown if neither is present or valid.

#### Scenario: EXIF date present
- **GIVEN** a photo with EXIF original date-time `2019:12:24 18:30:00`
- **WHEN** the library is indexed
- **THEN** its capture date is 24 December 2019

#### Scenario: No usable date
- **GIVEN** a photo with no EXIF or XMP date
- **WHEN** the library is indexed
- **THEN** its capture date is unknown and the photo remains in the index

### Requirement: Persistent incremental index
The system SHALL keep the index across restarts and, on re-indexing, SHALL re-read only photos that were added or whose size or modification time changed, and SHALL drop photos that no longer exist.

#### Scenario: Restart with an unchanged card
- **GIVEN** a card that was fully indexed before a restart
- **WHEN** the app starts again with the same card
- **THEN** no photo's metadata is read again and the slideshow starts without waiting for indexing

#### Scenario: Photos added and removed
- **GIVEN** an indexed card
- **WHEN** the owner adds one photo and deletes another, then re-inserts the card
- **THEN** only the new photo is read, and the deleted photo is no longer shown

### Requirement: Unreadable photo metadata
The system SHALL index a photo whose metadata cannot be parsed as a photo without keywords and with an unknown date, and SHALL log the file name and the reason.

#### Scenario: Corrupt XMP block
- **GIVEN** a JPEG whose XMP block is malformed
- **WHEN** the library is indexed
- **THEN** the photo is indexed with no keywords and a warning naming the file is logged

### Requirement: Card absent at start
The system SHALL show a full-screen message stating that the card is missing while no removable card is mounted, and SHALL start the slideshow without user action once a card is mounted.

#### Scenario: Card mounts late after boot
- **GIVEN** the app starts before the card is mounted
- **WHEN** the card is mounted
- **THEN** the missing-card message is replaced by the slideshow without user action

### Requirement: Card removed or replaced while running
The system SHALL stop showing photos and show the missing-card message when the card is removed, and SHALL re-index when a card is mounted again.

#### Scenario: Card removed during the slideshow
- **WHEN** the card is removed while a photo is shown
- **THEN** the missing-card message appears within 5 seconds and the app does not crash

#### Scenario: Different card inserted
- **GIVEN** card A was indexed
- **WHEN** card B is inserted
- **THEN** the index reflects only the photos on card B

### Requirement: Empty library
The system SHALL show a full-screen message stating that no photos were found when the photo folder is missing or holds no accepted files.

#### Scenario: Folder without photos
- **GIVEN** a mounted card whose `PhotoFrame/photos` folder is empty
- **WHEN** indexing finishes
- **THEN** a message says that no photos were found and names the expected folder
