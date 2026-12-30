# Mahjong Storage

## Purpose

`mahjong-storage` groups the storage backends for data that MahjongCraft keeps outside the running game.
They do not depend on any platform, so every platform that hosts MahjongCraft can use them.

## Modules

| Area | Responsibility |
| --- | --- |
| [common](common/README.md) | Code that several storage backends share. |
| [history](history/README.md) | Game record storage backends. |
| [statistics](statistics/README.md) | Player statistics storage backends. |

## Dependency direction

A storage backend implements a storage contract defined in [mahjong-flow](../mahjong-flow/README.md) and stores
the saved formats defined in [mahjong-format](../mahjong-format/README.md). Platforms choose a backend and
give it platform details such as file locations; the backend does not depend on a platform. Backends may
depend on [common](common/README.md) and do not depend on each other.

## Testing

Source directories such as `history/sqlite` map to prefixed Gradle project names such as
`:mahjong-storage:history:mahjong-storage-history-sqlite`. `:mahjong-storage`, `:mahjong-storage:common`,
`:mahjong-storage:history` and `:mahjong-storage:statistics` are grouping projects: their qualified `check` tasks do not aggregate the child
test suites.

See [CONTRIBUTING.md](../CONTRIBUTING.md) for project-wide commands.
