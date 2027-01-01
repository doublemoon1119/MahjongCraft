# Changelog

Changes to the MahjongCraft logic library: tiles, hands, scoring and rule-independent game logic. The rules for versions and for this file are in
[Versions and Compatibility](../docs/contributing/versioning.md).

## Unreleased

### Breaking changes

- Removed `StandardMeldSearch.meldShanten`. Use `standardShanten` for the shanten of a hand.

### Deprecated

## 0.4.1 - 2027-01-01

### Breaking changes

### Deprecated

- `StandardMeldSearch.meldShanten`, since 0.4.1. It is only a step of `standardShanten`; use that for the shanten of a
  hand. It will be removed from the public API in 0.5.0 at the earliest.

### Added

- `PlainDiscardPile`, a discard pile that only keeps the discards in order. MahjongCraft saves it, so a rule whose
  discards carry no extra state needs no pile or save format of its own.
- `StandardTiles` lists the 34 suited and honor tiles, also by kind: suited, winds and dragons. `Wind.tile` gives the
  tile of a wind, and `MeldType.isKan` covers the three kinds of kan.
- `FlowerTiles`, the eight flower tiles, for every rule that plays with them. MahjongCraft registers them, with their
  images and names in Minecraft. Seat winds and scoring are left to the rule.
- `TableState.revealTileToArea` and `TableState.drawReplacementTile` set a tile aside in front of a player, such as a
  flower, and put its replacement into the hand.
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
