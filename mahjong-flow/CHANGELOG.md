# Changelog

Changes to the MahjongCraft flow library: rooms, matches and their services. The rules for versions and for this file are in
[Versions and Compatibility](../docs/contributing/versioning.md).

## Unreleased

### Breaking changes

- `RuleDecisionTiming` is a class with one instance per timing instead of an enum, so that later versions can add timings.
  The names stay the same. A `when` over it needs an `else`. Use `RuleDecisionTiming.find` instead of `valueOf`.
- New timing `RuleDecisionTiming.BEFORE_DRAW`: a rule is asked at it before the current player draws, and no longer at
  `DRAW_FOLLOW_UP`. Move decisions opened while the table awaits a draw to `BEFORE_DRAW`. A window that was already open in
  a save of 0.4.x keeps `DRAW_FOLLOW_UP`, so keep resolving its steps there when your extension supports those saves.

### Deprecated

### Changed

- Uses the logic library 0.5.0.

## 0.4.2 - 2027-01-01

### Breaking changes

### Deprecated

### Added

- `ContinuingWinTileAreaProvider`: a `WinRoundContinuationResolver` that also implements it names the tile area for won
  tiles. When its win lets the round go on, the won tile moves to that area in front of the winner after the win
  presentation, and play continues after that. Without it the tile stays where it was won.
- `TileReplacementFlow`: the parts of replacing set-aside tiles, such as flowers, that rules share in a rule decision
  resolver. It orders the players from the dealer, moves the opening replacement of everyone but the dealer from the
  drawn slot into the standing tiles, and turns `TileReplacementRounds` steps into table steps and history rounds.
- `PaymentReasonOutcomeDetail`: an `ExtensionRoundOutcomeDetail` that also implements it names why players pay for a
  special win, such as a liability payment. The settlement and the match record list those payments under that reason.
- `HistoryReplayDiscard.isDiscardedFromDraw`: whether a discard of a replayed round was made right after drawing the tile.
- Spectators of a match that shows hands to them receive what each player waits for and which tiles in hand would deal
  in (`SpectatorHandAnalysis`). People in the match, including those who already won, never receive it.
- `PlayerStatisticsItem`: numbers a rule adds to the match statistics of a player, such as a riichi rate. Items are a
  share of rounds, an average over wins, a number of wins or a share of matches.
- `StatisticsWinPatterns` and `PlayerStatisticsItemsDefinition.winSize`: which entries of a win settlement are counted
  as patterns, and how two wins of a rule are compared to find the largest one.
- `PlayerStatisticsTotals` and `PlayerStatisticsUpdatedEvent`: the cumulative match data of a player in a rule, and the
  notification that completed matches were added to it. The platform delivers them.

### Changed

- `mahjong-flow-client` is no longer published. Its last published version is 0.4.1, which stays on Maven Central.
- Uses the logic library 0.4.1.
- A rule can open a decision at `RuleDecisionTiming.DRAW_FOLLOW_UP` before the next player draws. The draw is rejected
  until the decision is made.
- After a robbed kan or set-aside tile is won, the presented table keeps the tile where it was declared, and the replay
  records the same. The committed table still treats the declaration as not made.
- A win that lets the round go on without revealing the winner's hand no longer carries celebration cues, because the
  name of the hand would give away tiles that are still in play.

### Fixed

- When a win on a declared tile, such as robbing a kan, does not end the round, that tile now moves from the
  declarer's hand to their discards. The match used to be aborted at the declarer's next decision.
- A cancellation thrown by a `WinCelebrationCueResolver` is reported as a failure of that resolver, and that winner has no
  celebration cues. It used to interrupt the presentation of a win that was already committed.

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
