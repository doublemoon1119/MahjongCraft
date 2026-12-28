# Changelog

Changes to the MahjongCraft logic library: tiles, hands, scoring and rule-independent game logic. The rules for versions and for this file are in
[Versions and Compatibility](../docs/contributing/versioning.md).

## Unreleased

### Breaking changes

### Deprecated

- `StandardMeldSearch.meldShanten`, since 0.4.1. It is only a step of `standardShanten`; use that for the shanten of a
  hand. It will be removed from the public API in 0.5.0 at the earliest.

### Added

- `TileWall.drawReplacement` draws a replacement from the end of the wall, taking the upper tile of each stack first.
- `EvenTileWallLayout`, a wall with four sides of the same length and no reserved tiles.
- `WallRingLayoutSupport.sideCountedFromDealer` gives the wall side reached by counting the players counter-clockwise from
  the dealer. The sides themselves are numbered clockwise, so a dice total cannot be used as the side directly.
  `WallRingLayoutSupport.FOUR_SIDE_ARRANGEMENT` is where the four sides stand around the table.
- `MahjongRuleModule.onPlayerDeclinedClaim` lets a rule react when a player could call a discarded tile but passed. It
  runs whoever takes the tile in the end, and does nothing by default.

### Changed

- `TableState.advanceRound` accepts `RoundTransitionDirective.RepeatDealer` together with `MatchRoundTransition.AdvanceTo`
  when the seat order changes, so the player who dealt the last round can also deal the first round after a seat
  change.

## 0.4.0 - 2026-12-22

### Breaking changes

### Deprecated

### Added

- First published release.
