# Changelog

Changes to the MahjongCraft built-in rules. The rules for versions and for this file are in
[Versions and Compatibility](../docs/contributing/versioning.md).

## Unreleased

### Breaking changes

- `TaiwanTileTypes` is removed. Taiwan mahjong uses `FlowerTiles` of the logic library, as Guobiao and Hong Kong mahjong
  do. The seat flowers are unchanged: spring and plum for east, summer and orchid for south, autumn and chrysanthemum for
  west, winter and bamboo for north.
- `TaiwanDiscardPile` and `SichuanDiscardPile` are removed. Both rules create a `PlainDiscardPile` of the logic library.
- Saves of Taiwan and Sichuan mahjong hold the shared tile and discard pile ids. Read earlier saves and replays with the
  format library 0.5.0, which replaces the old ids.

### Deprecated

### Changed

- Hong Kong mahjong asks for the opening flower win at `RuleDecisionTiming.BEFORE_DRAW`. Players see no difference.
- Uses the logic library 0.5.0 and the flow library 0.5.0.

## 0.4.1 - 2027-01-01

### Breaking changes

### Deprecated

- `TaiwanDiscardPile` and `SichuanDiscardPile`, since 0.4.1. Use `PlainDiscardPile` of the logic library, which behaves the
  same. The two rules still create their own pile, and saves are unchanged; both classes will be removed in 0.5.0 at the
  earliest.
- `TaiwanTileTypes`, since 0.4.1. Taiwan mahjong will use `FlowerTiles` of the logic library from 0.5.0 at the earliest.
  Keep using `TaiwanTileTypes` with Taiwan mahjong in 0.4.x: its tiles are not the same as those of `FlowerTiles` yet.

### Added

- Guobiao mahjong (Mahjong Competition Rules), with its match flow, save and network formats, available by registering
  `GuobiaoMahjongExtension`.
- Hong Kong mahjong, with its match flow, save and network formats and opponent model, available by registering
  `HongKongMahjongExtension`.
- Riichi: `paoLiability` in the four-player and three-player settings turns the liability for Daisangen and Daisuushii
  off. It is on by default, also for settings saved without it.
- Player statistics items: riichi rate, average win points and busted rate in riichi with four and three players, and
  average tai in Taiwan mahjong. Riichi also counts the wins with a yakuman (`RiichiStatisticsItems.YAKUMAN_WINS`).
- Player statistics count the win patterns of every rule and keep the largest win. Riichi compares wins by points,
  Taiwan mahjong by tai, and Sichuan, Guobiao and Hong Kong mahjong by fan.
- `RiichiHandLimit`: the limit a hand without yakuman reaches with its han and fu, from mangan to counted yakuman.

### Changed

- Sichuan: the golden single wait (`SichuanFanType.GOLDEN_SINGLE_WAIT`) replaces the single wait on the last tile.
  It adds a fan when all four sets are melds and one tile waits for the pair, on any tile of the wall.
- Sichuan: kan transfer moves the payments of every consecutive kan before the discard, not only the last one, and
  none of them is refunded at an exhaustive draw.
- Sichuan: at an exhaustive draw, a flower pig also pays the players who have already won and left the round.
- Sichuan: when the round goes on after a win, the won tile moves in front of the winner. When several players win on
  one tile, it goes to the first of them after the player it was taken from.
- Riichi: `calculateRiichiIttsuu` takes the hand structure instead of the hand and the winning tile.

### Fixed

- Riichi with four and three players, Taiwanese and Sichuan: the dice total is counted counter-clockwise from the dealer to
  find the wall to open, as the rules say. It was counted clockwise, so the walls of the players on the dealer's left and
  right were swapped. Rounds already in progress keep their wall.
- Sichuan: robbing an added kan no longer aborts the match when the round goes on, and a player robbed by two or
  more winners at the first win deals the next round.
- Riichi: chanta needs at least one sequence, so it no longer adds to honroutou, and it counts when only the pair is
  an honor.
- Riichi: ittsuu needs the sequences 123, 456 and 789 instead of only one tile of each number.
- Riichi: four identical sequences count as ryanpeikou.
- Riichi: shousangen is no longer listed beside a yakuman.
- Taiwanese: a flower drawn as the last tile is set aside before the round ends for want of a replacement.

## 0.4.0 - 2026-12-24

### Breaking changes

### Deprecated

### Added

- First release, bundled with the platform distributions. The rules are not published as libraries yet.
