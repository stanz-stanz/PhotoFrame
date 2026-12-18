# Spec Delta

## Purpose

Lets the frame change its appearance and its choice of photos on dates the owner defines, such as a family member's birthday or the Christmas period, with no action needed on the tablet.

## ADDED Requirements

### Requirement: Mode definition
The system SHALL support modes defined in the configuration. Each mode SHALL have a name, a date rule, an effect (`snow`, `confetti` or `none`), a priority, and optionally a caption and a photo filter.

#### Scenario: Birthday mode is loaded
- **GIVEN** a configuration with a mode named `Sam birthday`, date `03-14`, effect `confetti` and caption `Happy birthday, Sam`
- **WHEN** the configuration is loaded
- **THEN** the mode is available and no problem is reported

### Requirement: Single-date rule
The system SHALL activate a mode with a single-date rule (`MM-DD`) from 00:00 to 24:00 local time on that day every year.

#### Scenario: On the day
- **GIVEN** a mode with date `03-14`
- **WHEN** the tablet's clock is 14 March 09:00
- **THEN** the mode is active

#### Scenario: Day after
- **GIVEN** a mode with date `03-14`
- **WHEN** the tablet's clock is 15 March 00:00
- **THEN** the mode is not active

### Requirement: Leap-day dates
The system SHALL activate a mode dated `02-29` on 28 February in years that have no 29 February.

#### Scenario: Leap-day birthday in a common year
- **GIVEN** a mode with date `02-29`
- **WHEN** the tablet's clock is 28 February 2027
- **THEN** the mode is active

### Requirement: Date-range rule
The system SHALL activate a mode with a date-range rule (`from` and `to`, both `MM-DD` and inclusive) on every day of the range each year, including ranges that continue past 31 December.

#### Scenario: Range within a year
- **GIVEN** a mode with range `12-01` to `12-26`
- **WHEN** the tablet's clock is 10 December
- **THEN** the mode is active

#### Scenario: Range across the new year
- **GIVEN** a mode with range `12-20` to `01-06`
- **WHEN** the tablet's clock is 3 January
- **THEN** the mode is active

### Requirement: Priority between modes
The system SHALL have at most one active mode at a time. When several modes apply on the same day, the one with the highest priority SHALL be active, and for equal priority the one listed first in the configuration.

#### Scenario: Birthday during Christmas
- **GIVEN** a Christmas mode with priority 10 for `12-01` to `12-26` and a birthday mode with priority 20 for `12-20`
- **WHEN** the tablet's clock is 20 December
- **THEN** the birthday mode is active

### Requirement: Re-evaluation over time
The system SHALL re-evaluate which mode is active at each local midnight and whenever the clock, date or time zone changes, without a restart.

#### Scenario: Mode starts while running
- **GIVEN** the app has run since 13 March with a mode dated `03-14`
- **WHEN** the clock passes 14 March 00:00
- **THEN** the mode becomes active without a restart

### Requirement: Implausible clock
The system SHALL treat the clock as invalid when the current year is earlier than the year the app was built. While the clock is invalid, it SHALL activate no mode and SHALL show a notice on the maintenance screen.

#### Scenario: Clock reset after the battery ran flat
- **GIVEN** the app was built in 2026
- **WHEN** the tablet's clock reads 1 January 2010
- **THEN** no mode is active and the maintenance screen reports that the clock is invalid

### Requirement: Photo filter
The system SHALL limit an active mode's photos to those that match its filter. A photo SHALL match if it has any of the filter's keywords or its capture date falls within any of the filter's `MM-DD` capture ranges. Photos with an unknown capture date SHALL match only by keyword.

#### Scenario: Person filter
- **GIVEN** an active mode whose filter has keyword `Sam`
- **WHEN** the selection is built
- **THEN** it holds exactly the photos with keyword `Sam`

#### Scenario: Keyword or capture date
- **GIVEN** an active mode whose filter has keyword `Christmas` and capture range `12-01` to `12-31`
- **WHEN** the selection is built
- **THEN** it holds the photos tagged `Christmas` and the photos taken in December of any year

### Requirement: Fallback to all photos
The system SHALL show all photos when no mode is active, when the active mode has no filter, or when no photo matches the active mode's filter. The mode's effect and caption SHALL still be shown.

#### Scenario: Birthday before anyone is tagged
- **GIVEN** an active birthday mode whose filter has keyword `Sam` and no photo has that keyword
- **WHEN** the slideshow runs
- **THEN** all photos are shown with the mode's confetti and caption

### Requirement: Caption
The system SHALL show the active mode's caption, when it has one, as legible text over the photos for as long as the mode is active.

#### Scenario: Caption is shown
- **GIVEN** an active mode with caption `Happy birthday, Sam`
- **WHEN** any photo is shown
- **THEN** the caption is visible and readable against both light and dark photos

### Requirement: Manual override
The system SHALL let the owner choose any configured mode, or no mode, from the maintenance screen. The choice SHALL apply until the next local midnight, after which modes SHALL again follow their date rules.

#### Scenario: Test a mode before the day
- **GIVEN** a birthday mode dated `03-14` and today is 1 March
- **WHEN** the owner selects that mode on the maintenance screen
- **THEN** the mode is active until 2 March 00:00 and then date rules apply again
