# Spec Delta

## Purpose

Shows the selected photos full screen, one after another, with a configurable interval and a smooth transition, so that the tablet works as a photo frame without stalls or crashes.

## ADDED Requirements

### Requirement: Full-screen display
The system SHALL show each photo full screen, scaled to fit the screen without cropping or distortion, on a black background, with no system bars visible.

#### Scenario: Portrait photo on a landscape screen
- **GIVEN** the screen is 1280×800 and the photo is 800×1280
- **WHEN** the photo is shown
- **THEN** it is shown 500×800, centred, with black bars at the sides

### Requirement: Photo orientation
The system SHALL display each photo the right way up according to its EXIF orientation tag, and SHALL treat a missing or invalid tag as upright.

#### Scenario: Camera photo with an orientation tag
- **GIVEN** a JPEG stored sideways with EXIF orientation 6 (rotate 90° clockwise)
- **WHEN** it is shown
- **THEN** it appears upright

#### Scenario: Exported photo
- **GIVEN** an exported photo with orientation 1
- **WHEN** it is shown
- **THEN** it appears exactly as exported

### Requirement: Display interval
The system SHALL show each photo for the interval set in the configuration, defaulting to 30 seconds, within an allowed range of 5 to 3600 seconds.

#### Scenario: Default interval
- **GIVEN** the configuration sets no interval
- **WHEN** the slideshow runs
- **THEN** each photo stays on screen for 30 seconds

### Requirement: Crossfade transition
The system SHALL change from one photo to the next with a crossfade lasting 1 second, and the next photo SHALL be ready before the transition starts so that no blank or partly drawn frame is shown.

#### Scenario: Next photo is shown
- **WHEN** the interval of the current photo ends
- **THEN** the next photo fades in over 1 second with no blank frame in between

### Requirement: Shuffle without repeats
The system SHALL show the current selection in random order and SHALL NOT show a photo again until every photo in the selection has been shown once, unless the selection changes.

#### Scenario: Full cycle
- **GIVEN** a selection of 50 photos
- **WHEN** 50 photos have been shown
- **THEN** each of the 50 photos was shown exactly once

#### Scenario: No back-to-back repeat between cycles
- **GIVEN** a selection of more than one photo
- **WHEN** a new cycle starts
- **THEN** its first photo is not the last photo of the previous cycle

#### Scenario: Selection of one photo
- **GIVEN** a selection that holds one photo
- **WHEN** the slideshow runs
- **THEN** that photo stays on screen and no error is shown

### Requirement: Selection change
The system SHALL switch to a new selection, for example when a mode starts or ends, at the next transition and SHALL NOT interrupt the photo being shown.

#### Scenario: Mode starts at midnight
- **GIVEN** a photo is being shown at 00:00 when a birthday mode with a person filter starts
- **WHEN** the current photo's interval ends
- **THEN** the next photo comes from the birthday selection

### Requirement: Memory-safe decoding
The system SHALL decode each photo at no more than the resolution needed to fill the screen, so that photos larger than the screen are shown without running out of memory.

#### Scenario: Full-size original on the card
- **GIVEN** a 6000×4000 JPEG in the photo folder
- **WHEN** it is shown
- **THEN** it is displayed correctly and the app does not run out of memory

### Requirement: Unreadable photo
The system SHALL skip a photo that cannot be decoded, log its file name, and show the following photo without a visible stall.

#### Scenario: Truncated JPEG
- **GIVEN** a JPEG file that is cut off part way through
- **WHEN** it is its turn to be shown
- **THEN** the slideshow shows the next photo instead and a warning naming the file is logged
