# Changelog

Changes to the MahjongCraft format library: stored and network formats. The rules for versions and for this file are in
[Versions and Compatibility](../docs/contributing/versioning.md).

## Unreleased

### Breaking changes

- `RuleDecisionTimingPersistenceDto` and `RuleDecisionTimingDto` are removed. The timing fields hold the name of the timing
  as a string. The saved and sent text stays the same, so earlier saves and replays are readable. A save that holds the new
  timing `BEFORE_DRAW` cannot be read by 0.4.x.
- The match save, the history recording in it and the pending history events are now version 2. Version 1 data is upgraded
  while it is read: the flower tiles and the discard piles that Taiwan and Sichuan mahjong used to define become the shared
  ones of the logic library. Version 0.4.x refuses version 2 data.

### Deprecated

### Added

- `withCurrentTileTypeIds` replaces the renamed tile ids in saved JSON that a platform keeps outside the built-in formats.

### Changed

- Uses the logic library 0.5.0 and the flow library 0.5.0.

## 0.4.2 - 2027-01-01

### Breaking changes

### Deprecated

### Added

- Saves `PlainDiscardPile` for every rule that uses it.
- The saved wait for a continuing win keeps the won tile that still has to move in front of the winner (`wonTile`). The
  field is optional: earlier saves stay readable.
- Network format: each discard of a replayed round says whether it was discarded right after being drawn
  (`isDiscardedFromDraw`). It is worked out while reading, so saved replays are unchanged.
- Network format: the view of a match has an optional `spectatorHandAnalysis` with the waits of each player and the tiles
  that would deal in, sent only to spectators who can see every hand.
- The source of a replay's presentation notes can refer to single tiles: `ReplayPresentationNotes.notesFor` has a version
  that also receives the index of each tile in the round.

### Changed

- Reading a replay keeps a tile that is waiting to be robbed, or was robbed, where it was declared instead of putting it
  back into the hand. Saved replays are unchanged.
- Uses the logic library 0.4.1 and the flow library 0.4.2.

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
