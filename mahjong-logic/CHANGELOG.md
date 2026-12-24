# Changelog

Changes to the MahjongCraft logic library: tiles, hands, scoring and rule-independent game logic. The rules for versions and for this file are in
[Versions and Compatibility](../docs/contributing/versioning.md).

## Unreleased

### Breaking changes

### Deprecated

### Changed

- `TableState.advanceRound` accepts `RoundTransitionDirective.RepeatDealer` together with `MatchRoundTransition.AdvanceTo`
  when the seat order changes, so the player who dealt the last round can also deal the first round after a seat
  change.

## 0.4.0 - 2026-12-22

### Breaking changes

### Deprecated

### Added

- First published release.
