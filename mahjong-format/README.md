# Mahjong Format

## Purpose

`mahjong-format` groups the compatibility contracts for data that leaves the
running game: what the client and server exchange, and what is saved.

## Modules

| Module | Responsibility |
| --- | --- |
| [protocol](protocol/README.md) | Serializable messages exchanged between client and server, and their domain mappings. |
| [persistence](persistence/README.md) | Serializable persisted state, codecs, and migrations. |
| [testing](testing/README.md) | Test support that compares the formats with their committed structure files and samples. |

## Dependency direction

Both modules build on `mahjong-logic` and `mahjong-flow-common`. Platform
adapters choose the transport and the storage; these modules only define the
data.

## Testing

Source directories such as `protocol` map to prefixed Gradle project names such
as `:mahjong-format:mahjong-format-protocol`. `:mahjong-format` is a grouping
project: its qualified `check` task does not aggregate the child test suites.

See [CONTRIBUTING.md](../CONTRIBUTING.md) for project-wide commands.
