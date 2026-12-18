# Spec Delta

## Purpose

Defines the single configuration file that the owner edits on the Mac and copies to the card, so that slideshow settings, the night schedule and modes can change without rebuilding the app.

## ADDED Requirements

### Requirement: Configuration location and format
The system SHALL read its configuration from the UTF-8 JSON file `PhotoFrame/frame.json` at the root of the removable card. The file SHALL contain a `schemaVersion` field, and this change defines version 1.

#### Scenario: Valid file is applied
- **GIVEN** a valid version 1 `frame.json` that sets the interval to 20 seconds
- **WHEN** the card is mounted
- **THEN** the slideshow shows each photo for 20 seconds

### Requirement: Settings saved on the tablet
The system SHALL save the settings edited in the settings panel as a version 1 configuration in the app's own storage, only after they pass the same validation as `frame.json`. A saved configuration SHALL take precedence over `frame.json` on the card. Saving SHALL apply the settings without rescanning the card, and SHALL survive a power cut during the write.

#### Scenario: Interval changed on the tablet
- **GIVEN** the slideshow shows each photo for 30 seconds
- **WHEN** the owner sets 20 seconds in the settings panel
- **THEN** the slideshow shows each photo for 20 seconds, and still does so after the app restarts

#### Scenario: Invalid settings are not saved
- **WHEN** the owner clears a mode's name and leaves the mode's page
- **THEN** the panel stays on the mode, lists the problem, and the settings in use do not change

#### Scenario: Saved settings win over the card
- **GIVEN** saved settings and a card with a different `frame.json`
- **WHEN** the card is mounted
- **THEN** the saved settings apply

### Requirement: Caption style
The system SHALL read an optional `captionStyle` object with `backgroundOpacity`, an integer percentage from 0 to 100 for the dark band behind the caption (default 60), `font`, one of `sans`, `light`, `condensed`, `serif`, `mono`, `casual` or `cursive` (default `sans`), and `textSize`, an integer from 16 to 72 sp (default 34). The style SHALL apply to every mode's caption, and the settings panel SHALL edit it with a preview.

#### Scenario: Lighter caption band
- **GIVEN** a mode with a caption is active
- **WHEN** the owner sets the caption background to 40 %, the text size to 38 and the font to serif in the settings panel
- **THEN** the caption is shown at 38 sp in a serif font on a band of 40 % black, and the settings are saved

#### Scenario: Unknown font
- **WHEN** `captionStyle.font` is `"comic"`
- **THEN** the configuration is rejected with a problem at `$.captionStyle.font` that lists the allowed fonts

### Requirement: Missing configuration
The system SHALL run with default settings and no modes when `frame.json` does not exist, and SHALL NOT show an error for it.

#### Scenario: Card without a configuration file
- **GIVEN** a card with photos and no `frame.json`
- **WHEN** the card is mounted
- **THEN** the slideshow runs with a 30-second interval, no night schedule and no modes, and no error is shown

### Requirement: Validation
The system SHALL reject a configuration that is not valid JSON, has an unsupported `schemaVersion`, contains an unknown field, or has a value of the wrong type or out of range. It SHALL report every problem found, each with its location in the file.

#### Scenario: Misspelt field name
- **GIVEN** a `frame.json` that contains the field `intervall`
- **WHEN** the card is mounted
- **THEN** the configuration is rejected and the reported problem names the unknown field `intervall`

#### Scenario: Several problems
- **GIVEN** a `frame.json` with an invalid date in one mode and an interval of 2 seconds
- **WHEN** the card is mounted
- **THEN** both problems are reported, each naming its location in the file

### Requirement: Behaviour with a rejected configuration
The system SHALL keep showing photos with default settings and no modes when the configuration is rejected, and SHALL show a small on-screen notice that the configuration has errors until a valid configuration is loaded.

#### Scenario: Invalid file does not stop the frame
- **GIVEN** a `frame.json` that is not valid JSON
- **WHEN** the card is mounted
- **THEN** photos are shown with default settings and a notice says that the configuration has errors

#### Scenario: Problems are readable on the tablet
- **GIVEN** a rejected configuration
- **WHEN** the owner opens the maintenance screen
- **THEN** the full list of problems is shown

### Requirement: Reload
The system SHALL read the configuration again each time a card is mounted and when the owner asks for a reload from the maintenance screen.

#### Scenario: Corrected file
- **GIVEN** a rejected configuration
- **WHEN** the owner corrects `frame.json` on the Mac and re-inserts the card
- **THEN** the corrected configuration is applied and the error notice disappears

### Requirement: Documented format
The repository SHALL contain a machine-readable schema for `frame.json` and an annotated example file, and the example SHALL pass the app's own validation.

#### Scenario: Example stays valid
- **WHEN** the automated tests run
- **THEN** the example configuration in the repository is validated by the app's validation code without errors
