# Mahjong Bundled Extensions

## Purpose

`mahjong-bundled-extensions` lists the extensions that ship with MahjongCraft
and are always enabled: one per [built-in rule](../mahjong-rules/README.md), plus the rule-neutral
built-in integration.

## Responsibilities

- List the extension of each built-in rule, such as four-player and three-player Riichi and
  Taiwanese mahjong. Each rule's extension lives in that rule's own module.
- Register rule-neutral built-ins, such as the built-in AI strategies, through
  `BuiltInMahjongExtension`, which the platform passes to the extension bootstrap as its
  built-in source.

## Boundaries

This module contains no platform code. Platform presentation for the same rules,
such as tile assets and translated names, is registered by the platform's own
extension surface under the same extension IDs.

## Dependencies

It depends on [mahjong-extension-api](../mahjong-extension-api/README.md),
which exposes the logic, AI, and Flow registration contracts it uses, and on the
[built-in rules](../mahjong-rules/README.md) it lists.

## Testing

Tests verify that each bundled extension registers its rule integrations through the extension bootstrap.

From the repository root, run
`./gradlew :mahjong-bundled-extensions:check "-PmahjongcraftTarget=core"`.
See [CONTRIBUTING.md](../CONTRIBUTING.md) for project-wide verification commands.
