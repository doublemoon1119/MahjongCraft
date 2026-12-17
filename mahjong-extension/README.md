# Mahjong Extension

## Purpose

`mahjong-extension` groups the public surface that third-party MahjongCraft extensions build on.

## Modules

| Module | Responsibility |
| --- | --- |
| [api](api/README.md) | Public registration surface for third-party extensions. |
| [testing](testing/README.md) | Test table and minimal rule for testing an extension against the real flow. |

## Dependency direction

Extensions depend on these modules only. The modules expose selected public APIs of the core modules and
keep the flow implementation out of an extension's compile classpath.

## Testing

Source directories such as `api` map to prefixed Gradle project names such as
`:mahjong-extension:mahjong-extension-api`. `:mahjong-extension` is a grouping project: its qualified
`check` task does not aggregate the child test suites.

See [CONTRIBUTING.md](../CONTRIBUTING.md) for project-wide commands.
