# Minecraft API

## Purpose

`minecraft-api` is the public API that extensions use to present a rule in Minecraft. Its Gradle
project path is `:minecraft_api`; the source directory is `platform/minecraft/api`. It is published as
`mahjong-minecraft-api`; see
[Published Minecraft API](../../../docs/contributing/minecraft-build.md#published-minecraft-api).

## Responsibilities

- Define `MinecraftMahjongExtension` and the registrars its callbacks receive.
- Define the presentation definitions that extensions register, such as room settings, settlement
  templates, tile appearances, table props, sounds and catalogues.
- Define the Minecraft game events that other mods can subscribe to.
- Provide the IDs and helpers an extension needs for this, such as the built-in action IDs and the
  tile asset paths.

## Boundaries

- The public declarations are in `com.doublemoon1119.mahjongcraft.platform.minecraft.api`; their
  reference signatures are in `api/minecraft_api.api`. Declarations marked `@MahjongCraftPlatformApi`
  are for MahjongCraft's own modules only, are left out of the reference signatures and are not part of
  the extension API.
- It does not call Minecraft, a loader or dependency injection, and holds no registry
  implementations. Those stay in [Minecraft common](../common/README.md), which depends on this
  module.

## Dependencies

It depends on [mahjong-logic](../../../mahjong-logic/README.md) and
[mahjong-flow-common](../../../mahjong-flow/common/README.md).

## Testing

```bash
./gradlew :minecraft_api:jvmTest "-PmahjongcraftTarget=minecraft-v1.21.1-fabric"
```
