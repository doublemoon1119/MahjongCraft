# Changelog

Changes to the MahjongCraft built-in rules. The rules for versions and for this file are in
[Versions and Compatibility](../docs/contributing/versioning.md).

## Unreleased

### Breaking changes

### Deprecated

### Added

- Guobiao mahjong (Chinese Official rules), with its match flow, save and network formats. The Minecraft mod does not
  bundle it yet; it is available by registering `GuobiaoMahjongExtension`.

### Changed

- Riichi: `calculateRiichiIttsuu` takes the hand structure instead of the hand and the winning tile.

### Fixed

- Riichi: chanta needs at least one sequence, so it no longer adds to honroutou, and it counts when only the pair is
  an honor.
- Riichi: ittsuu needs the sequences 123, 456 and 789 instead of only one tile of each number.
- Riichi: four identical sequences count as ryanpeikou.
- Riichi: shousangen is no longer listed beside a yakuman.

## 0.4.0 - 2026-12-24

### Breaking changes

### Deprecated

### Added

- First release, bundled with the platform distributions. The rules are not published as libraries yet.
