# Changelog

Changes to the MahjongCraft flow library: rooms, matches and their services. The rules for versions and for this file are in
[Versions and Compatibility](../docs/contributing/versioning.md).

## Unreleased

### Breaking changes

### Deprecated

### Changed

- Uses the logic library 0.4.1.

## 0.4.1 - 2026-12-24

### Breaking changes

### Deprecated

### Fixed

- Sorting the hands during a rule decision keeps the drawn tile in its slot. After the opening flowers of Taiwanese
  mahjong, automatic tsumogiri now discards the dealer's drawn tile instead of waiting for the player.
- A response to a discard or a robbable kan that changes nothing on the table no longer publishes table steps. When
  everybody passes, the next draw follows without an extra pause that revealed that a call was possible.

## 0.4.0 - 2026-12-22

### Breaking changes

### Deprecated

### Added

- First published release.
