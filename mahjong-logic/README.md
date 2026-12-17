# Mahjong Logic

## Purpose

`mahjong-logic` groups the platform-independent domain layer and the test fixtures built on it.

## Modules

| Module | Responsibility |
| --- | --- |
| [logic](logic/README.md) | Tiles, hands, walls, table state, rule-module contracts and registries. |
| [testing](testing/README.md) | Test-only domain fixtures shared by the tests of other modules. |

## Dependency direction

`logic` depends on no other MahjongCraft module. `testing` builds on `logic` and may appear only in test
dependencies.

## Testing

Source directories such as `logic` map to prefixed Gradle project names such as
`:mahjong-logic:mahjong-logic`. `:mahjong-logic` is a grouping project: its qualified `check` task does not
aggregate the child test suites.

See [CONTRIBUTING.md](../CONTRIBUTING.md) for project-wide commands.
