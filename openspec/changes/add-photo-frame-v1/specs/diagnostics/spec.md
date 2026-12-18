# Spec Delta

## Purpose

Records what the frame does and what goes wrong in a structured, size-limited log on the tablet, so problems can be investigated over `adb` without any network connection.

## ADDED Requirements

### Requirement: Structured log entries
The system SHALL write each log entry as one line of JSON containing at least a timestamp with time zone offset, a level (`debug`, `info`, `warn` or `error`), an event name, and the event's fields.

#### Scenario: Indexing finished
- **WHEN** indexing of a card finishes
- **THEN** one log line is written with event `library.indexed`, the number of photos, the number of photos read again, and the duration in milliseconds

### Requirement: Logged events
The system SHALL log at least the following events: app start with version, card mounted and removed, indexing finished, configuration loaded or rejected with its problems, settings saved from the panel, active mode changed with its reason, night period started and ended, unreadable photo, kiosk provisioning state, and any unexpected error with its stack trace.

#### Scenario: Configuration rejected
- **GIVEN** a `frame.json` with two problems
- **WHEN** the card is mounted
- **THEN** a `warn` entry with event `config.rejected` lists both problems

### Requirement: Bounded size
The system SHALL keep the log on the tablet's built-in storage, not on the card, within 5 MB in total, discarding the oldest entries first.

#### Scenario: Long-running frame
- **GIVEN** the frame has run long enough to write more than 5 MB of log entries
- **WHEN** the log files are listed
- **THEN** their total size is at most 5 MB and the newest entries are kept

### Requirement: Retrieval without network
The log SHALL be readable from a Mac with `adb pull`, without root access and without the app being a debug build.

#### Scenario: Pull the log
- **GIVEN** a tablet with a release build installed and connected by USB
- **WHEN** the owner runs the repository's log-retrieval script
- **THEN** the log files are copied to the Mac

### Requirement: No photo content in logs
The system SHALL NOT write photo pixels, keywords or captions to the log. It SHALL identify photos only by their path relative to the photo folder.

#### Scenario: Unreadable photo is logged
- **WHEN** a photo cannot be decoded
- **THEN** the log entry contains its relative path and the error, and none of its keywords
