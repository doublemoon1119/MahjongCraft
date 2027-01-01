# Changelog

Changes to the MahjongCraft storage modules. The rules for versions and for this file are in
[Versions and Compatibility](../docs/contributing/versioning.md).

## Unreleased

### Breaking changes

- Uses the logic library 0.5.0 and the flow library 0.5.0, which have breaking changes.
- Pending history events are stored as version 2 of the format library 0.5.0. Events that 0.4.x stored stay as they are and
  are upgraded while they are read. Version 0.4.x cannot read the new events and keeps them.

### Deprecated

## 0.4.2 - 2027-01-01

### Breaking changes

### Deprecated

### Changed

- `mahjong-storage-history-sqlite` is no longer published. Its last published version is 0.4.1, which stays on Maven
  Central. The platform distributions still bundle it.
- Uses the logic library 0.4.1 and the flow library 0.4.2.

### Fixed

- The history status no longer briefly shows an error that is still being checked while the background work compares the
  database with the save.

## 0.4.1 - 2026-12-24

### Breaking changes

### Deprecated

### Changed

- Uses the flow library 0.4.1.

## 0.4.0 - 2026-12-22

### Breaking changes

### Deprecated

### Added

- First published release.
