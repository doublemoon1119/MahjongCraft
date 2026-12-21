# Mahjong Extension API

## Purpose

`mahjong-extension-api` is the public registration surface for third-party MahjongCraft extensions.

## Responsibilities

- Expose the `MahjongExtension` entrypoint and its bootstrap.
- Connect rule modules, actions, commands, DTO codecs, AI strategies, AI
  opponent models, and server handlers. Each callback receives a register-only
  Registrar from the module that owns the feature, in that module's
  `api.registration.v0` package; freezing and lookups stay with MahjongCraft.
- Preserve typed boundaries between extension data and authoritative game state.

## Boundaries

The API does not grant arbitrary renderer callbacks or direct mutation of
authoritative state. Platform-specific presentation extensions belong to the
relevant platform API.

Extension registration is separate from game-event subscriptions. Read-only
event types live in [Flow common](../../mahjong-flow/common/README.md), and
platform modules provide their subscription/context APIs. See
[Public API Compatibility](../../docs/contributing/extensions-and-registries.md#public-api-compatibility) for
what the compatibility promise covers and how it is checked.

## Finding the API

Extensions may use public types in the packages below. Anything else, including every `internal` and
`platform` subpackage, is MahjongCraft's own code and may change without notice. Declarations in
`platform` subpackages carry `@MahjongCraftPlatformApi`, so using them is a compile error unless the
module opts in. Package names are relative to `com.doublemoon1119.mahjongcraft`.

- To add a rule, start from `MahjongExtension` in this module. Each callback receives a registrar from
  the owning module's `api.registration.v0` package.
  - Rule modules, tile types and components are registered through `logic.api.registration.v0`. Rules read
    and produce the match data in `logic.base`, `logic.table`, `logic.judgment`, `logic.module`,
    `logic.component`, `logic.config` and `logic.tile`, including their subpackages.
  - Custom actions and commands use `flow.server.api.extension.v0`. A command handler receives an
    `ExtensionGameCommandContext`, which declares and discards, sets a tile aside, or applies an action
    whose effect the extension defines. MahjongCraft records the history, syncs snapshots and notifies
    observers.
  - AI strategies and opponent models use `ai.api.extension.v0`. A strategy factory receives
    `AiStrategyServices`, which give the match's rule module, the opponent models and the commands for
    rule-specific actions. To reuse the built-in expected-value strategy with other settings, use
    `ai.api.expectation.v0`.
  - Network and save formats for extension data use `format.protocol.api.extension.v0` and
    `format.persistence.api.extension.v0`.
  - Round, history and event data that resolvers receive live in `flow.common.game.model`,
    `flow.common.game.history` and `flow.common.game.event`; presentation steps live in
    `flow.api.extension.v0`.
  - Values that these packages use come from `logic.id`, `logic.registry`, `logic.util`, `flow.api`,
    `flow.common.room.model`, `flow.common.game.random`, `flow.common.result`, `flow.common.error`,
    `format.protocol.rule`, `format.protocol.conversion`, `format.protocol.component` and
    `format.persistence.component`.
- To test a rule, use `extension.testing.v0` of [mahjong-extension-testing](../testing/README.md).
- To show a rule in Minecraft, see the [Minecraft platform guide](../../platform/minecraft/README.md). Its
  entrypoints are `MinecraftMahjongExtension` for settings shared by every Minecraft version, such as tile
  appearance and settlement layouts, and `NativeMahjongExtension` for entities, rendering and seats.
- The [examples](../../example/README.md) use only these packages; a build check enforces it.

## Compatibility

The public declarations in [`api/mahjong-extension-api.api`](api/mahjong-extension-api.api) are kept compatible as
described in [Versions and Compatibility](../../docs/contributing/versioning.md). Every other public declaration may change
in any release without notice.

## Dependencies

This facade exposes APIs from [mahjong-logic](../../mahjong-logic/README.md),
[mahjong-ai](../../mahjong-ai/README.md), the protocol and persistence formats in
[mahjong-format](../../mahjong-format/README.md), and the common and server API parts of
[mahjong-flow](../../mahjong-flow/README.md). It uses the flow server only as an implementation
dependency, so extensions see its extension points but not its use cases, coordinators or repositories.

## Testing

Core and platform bootstraps follow the same workflow: built-in callbacks,
per-extension ID validation and addition reports, then freezing after that layer succeeds.
The core bootstrap accepts a caller-supplied built-in extension to avoid depending on
the bundled implementation. Failed initialization is not rolled back or retried.

Tests verify the bootstrap lifecycle and registry freezing.

From the repository root, run
`./gradlew :mahjong-extension:mahjong-extension-api:check "-PmahjongcraftTarget=core"`. This
checks the registration module, not every platform event surface. See
[CONTRIBUTING.md](../../CONTRIBUTING.md) for the full verification workflow.
