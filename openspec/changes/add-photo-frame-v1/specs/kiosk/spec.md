# Spec Delta

## Purpose

Makes the tablet behave as a dedicated photo frame: it starts into the slideshow, cannot be left by accident, sleeps at night, and still gives the owner a controlled way in for maintenance and a way to return the tablet to normal use.

## ADDED Requirements

### Requirement: Starts into the frame
The system SHALL show the frame, with no other screen in between, after the tablet boots once the app has been provisioned as device owner.

#### Scenario: Power cycle
- **GIVEN** a provisioned tablet
- **WHEN** it is switched off and on again
- **THEN** the frame is the first screen shown after boot, without user action

### Requirement: Recovery after a crash
The system SHALL return to the frame within 10 seconds when the app process stops unexpectedly on a provisioned tablet.

#### Scenario: Process is killed
- **GIVEN** the frame is running on a provisioned tablet
- **WHEN** the app process is killed
- **THEN** the frame is shown again within 10 seconds

### Requirement: Cannot be left by accident
The system SHALL, on a provisioned tablet, keep the frame in front. The Home, Back and Recents buttons, the notification shade and the status bar SHALL NOT lead out of the frame.

#### Scenario: Buttons pressed
- **GIVEN** the frame is running on a provisioned tablet
- **WHEN** someone presses Home, Back or Recents, or swipes down from the top edge
- **THEN** the frame stays on screen

### Requirement: Screen stays on by day
The system SHALL keep the screen on outside the night period while the frame is shown.

#### Scenario: Long daytime run
- **GIVEN** a night period from 23:00 to 07:00
- **WHEN** the frame runs from 07:00 to 23:00 without any touch
- **THEN** the screen stays on for the whole period

### Requirement: Night period
The system SHALL turn the screen off at the start of the night period set in the configuration and SHALL turn it on again at its end, including a period that continues past midnight. Without a night period, the screen SHALL stay on.

#### Scenario: Night across midnight
- **GIVEN** a night period from 23:00 to 07:00
- **WHEN** the clock reaches 23:00 and later 07:00
- **THEN** the screen turns off at 23:00 and on again at 07:00 with the slideshow running

#### Scenario: Started during the night
- **GIVEN** a night period from 23:00 to 07:00
- **WHEN** the tablet boots at 02:00
- **THEN** the screen turns off and turns on at 07:00

### Requirement: Waking the frame at night
The system SHALL keep the screen on for 5 minutes when the power button is pressed during the night period, and then turn it off again.

#### Scenario: Someone wakes the frame at night
- **GIVEN** the screen is off during the night period
- **WHEN** the power button is pressed
- **THEN** the slideshow is shown for 5 minutes and the screen then turns off again

### Requirement: Maintenance access
The system SHALL open a maintenance screen only after a continuous 5-second press in the top-left corner of the screen. Apart from this press and the swipe that opens the settings panel, no touch SHALL have any effect on the frame.

#### Scenario: Hidden gesture
- **WHEN** the owner presses and holds the top-left corner for 5 seconds
- **THEN** the maintenance screen opens

#### Scenario: Ordinary touches are ignored
- **WHEN** someone taps the photos, or swipes on them without starting at the left edge
- **THEN** nothing changes on the frame

### Requirement: Settings panel
The system SHALL open a settings panel on the left side of the screen when a swipe starts within 40 dp of the left edge and moves at least 120 dp to the right. The panel SHALL edit the interval, the night period and the modes, SHALL save each change as soon as it is made (a mode when its page is left), SHALL mark the mode in effect, and SHALL close when swiped back to the left, when the frame beside it is tapped, with its Close button, or after 2 minutes without a touch.

#### Scenario: Edge swipe opens the panel
- **WHEN** the owner swipes from the left edge to the right
- **THEN** the settings panel slides in, showing the settings in use

#### Scenario: Swipe in the middle does nothing
- **WHEN** someone swipes to the right starting in the middle of the screen
- **THEN** nothing changes on the frame

#### Scenario: Deleted mode stays deleted
- **GIVEN** two saved modes for today, of which the panel marks exactly one as in effect
- **WHEN** the owner deletes one, then the other, and closes the panel
- **THEN** no mode is saved and none is in effect, so no effect is shown

#### Scenario: Forgotten panel
- **GIVEN** the settings panel is open
- **WHEN** nobody touches it for 2 minutes
- **THEN** the panel closes, and every change made in it stays saved

### Requirement: Maintenance screen content
The maintenance screen SHALL show the app version, the number of indexed photos, the configuration status with any problems, the active mode and its source (date rule or override), whether the clock is valid, and whether the app is device owner. It SHALL offer the mode override, a configuration reload, opening Android's Settings without leaving kiosk mode for good, the release from kiosk mode, and a return to the frame. It SHALL return to the frame after 2 minutes without a touch.

#### Scenario: Changing an Android setting
- **GIVEN** a provisioned tablet showing the maintenance screen
- **WHEN** the owner chooses to open Android settings, changes a setting, and presses Back
- **THEN** the frame is shown again, pinned, and the app is still device owner, without a computer or a restart

#### Scenario: Forgotten maintenance screen
- **GIVEN** the maintenance screen is open
- **WHEN** nobody touches it for 2 minutes
- **THEN** the frame is shown again

### Requirement: Release from kiosk mode
The system SHALL, after the owner confirms twice on the maintenance screen, give up device-owner status and lock mode and stop acting as the home screen. The app SHALL remain installed, and the tablet SHALL then behave as an ordinary Android tablet.

#### Scenario: Owner wants the tablet back
- **GIVEN** a provisioned tablet
- **WHEN** the owner chooses release on the maintenance screen and confirms twice
- **THEN** pressing Home shows a normal launcher and the app can be uninstalled from Android settings

### Requirement: Running without provisioning
The system SHALL show the slideshow when the app is not device owner, and the maintenance screen SHALL state that kiosk features are unavailable.

#### Scenario: Installed but not provisioned
- **GIVEN** the app is installed and not device owner
- **WHEN** the owner opens the app
- **THEN** the slideshow runs and the maintenance screen reports that kiosk features are unavailable

### Requirement: Access to photos without prompts
The system SHALL obtain read access to the card without any prompt on a provisioned tablet. Without provisioning, it SHALL ask for that access once and explain on screen why it is needed if it is refused.

#### Scenario: Provisioned tablet
- **GIVEN** a provisioned tablet
- **WHEN** the app first reads the card
- **THEN** no permission prompt is shown

### Requirement: No network access
The app SHALL NOT request or use any network permission.

#### Scenario: Installed permissions
- **WHEN** the installed app's permissions are listed over `adb`
- **THEN** no network permission is listed
