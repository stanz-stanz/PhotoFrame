# Spec Delta

## Purpose

Draws animated decorations, such as falling snow or confetti, over the slideshow while a mode is active, and keeps them smooth and light enough for an always-on tablet with a modest processor.

## ADDED Requirements

### Requirement: Snow effect
The system SHALL draw falling snowflakes of varying size that drift sideways while falling from the top edge of the screen to the bottom, continuously for as long as the effect is active.

#### Scenario: Snow during a Christmas mode
- **GIVEN** an active mode with effect `snow`
- **WHEN** photos are shown
- **THEN** snowflakes fall over the photos and new ones keep appearing at the top edge

### Requirement: Confetti effect
The system SHALL draw falling pieces of confetti in several colours that rotate as they fall from the top edge of the screen to the bottom, continuously for as long as the effect is active.

#### Scenario: Confetti during a birthday mode
- **GIVEN** an active mode with effect `confetti`
- **WHEN** photos are shown
- **THEN** rotating, multicoloured confetti falls over the photos

### Requirement: Effect intensity
The system SHALL accept an optional intensity per mode, one of `low`, `medium` or `high`, defaulting to `medium`. Higher intensity SHALL show more particles at once.

#### Scenario: Default intensity
- **GIVEN** an active mode with effect `snow` and no intensity
- **WHEN** the effect runs
- **THEN** it runs at `medium` intensity

### Requirement: Independence from the slideshow
The system SHALL draw effects above the photos and below the caption without changing the slideshow's timing or transitions, and the effect SHALL continue without a restart through photo transitions.

#### Scenario: Transition under the effect
- **GIVEN** snow is falling
- **WHEN** the slideshow crossfades to the next photo
- **THEN** the snowflakes keep falling without a jump or restart

### Requirement: Frame-rate budget
The system SHALL animate effects at no more than 30 frames per second. On the reference tablet at `high` intensity, at least 95% of frames SHALL be drawn within 33 milliseconds, measured over a 10-minute run that includes photo transitions.

#### Scenario: Measured on the tablet
- **GIVEN** an active mode with effect `confetti` at `high` intensity
- **WHEN** frame timings are recorded on the reference tablet for 10 minutes
- **THEN** at least 95% of frames take 33 milliseconds or less

### Requirement: No work when idle
The system SHALL perform no effect animation work while no effect is active or while the screen is off.

#### Scenario: Night schedule
- **GIVEN** an active mode with effect `snow`
- **WHEN** the night schedule turns the screen off
- **THEN** the effect stops animating until the screen turns on again
