# Minecraft Common

## Purpose

`minecraft-common` contains Minecraft-facing code and resources shared across Minecraft versions
and loaders.

Its Gradle project path is `:minecraft_common`; the source directory remains `platform/minecraft/common`.

## Responsibilities

- Implement the registries behind the [Minecraft API](../api/README.md), freeze them after extensions
  register, and check what extensions register, such as the requirements of a selectable rule.
- Hold the assets, configuration, layout and text keys shared by every Minecraft version.
- Hold shared block, item, entity, and showcase resources that are currently version-compatible.
- Provide platform-facing mappings for game actions, tiles, settlements, and animations.
- Hold shared history presentation, rule catalogues, achievement mappings, and the delivery of game events.

How an extension uses these registries is described in the [Minecraft API](../api/README.md).

## Language files

`src/jvmMain/resources/assets/mahjongcraft/lang` holds the rule-neutral translations for every supported
locale. Each built-in rule's translations live in its own Minecraft module, and the loaders merge them into
one language file per locale. Name new keys as described in
[Translation keys](../../../docs/contributing/platform/minecraft/presentation.md#translation-keys).

## Boundaries

This module avoids loader APIs and version-specific recipe formats.
Concrete entities, renderers, commands, persistence hooks, and runtime registration belong to
loader modules.

## Dependencies

It depends on [mahjong-logic](../../../mahjong-logic/README.md),
[mahjong-ai](../../../mahjong-ai/README.md),
[mahjong-flow-common](../../../mahjong-flow/common/README.md),
[mahjong-flow-client](../../../mahjong-flow/client/README.md),
[mahjong-flow-server](../../../mahjong-flow/server/README.md),
[network DTOs](../../../mahjong-format/protocol/README.md),
[persistence format](../../../mahjong-format/persistence/README.md),
coroutines, Koin, KToml, and Kotlin Serialization.

## Dependency injection

`minecraftCommonModule` registers the class-owned presentation registries and assembles the
bootstrap aggregate from those same instances. Display-name registries are bound directly in this
common module; native text conversion remains in each platform adapter.
`minecraftServerModule` registers server-only state and codecs so that only the server graph
creates them; session cleanup remains the lifecycle services' responsibility.

The Flow modules do not depend on a DI framework, so this module also assembles them:
`flowCommonModule`, `flowClientModule`, `flowServerModule`, `networkDtoModule`, and
`persistenceFormatModule` list each Flow module's services. Use cases remain factories; registries
remain singles shared with extension bootstrap. Framework-neutral Logic/AI types and configured AI
execution/advancement factories are built inside their definitions.

## Testing

Common and JVM tests cover registries, layout, configuration codecs, animation calculations,
language files, and resource consistency.

Run from the repository root with a Minecraft target selected:

```shell
./gradlew :minecraft_common:check "-PmahjongcraftTarget=minecraft-v1.20.1-fabric"
```

The module is currently configured with a JVM target.
Use the [complete Minecraft target build](../README.md) to verify packaging and the loader integration;
this focused check does not replace it.
