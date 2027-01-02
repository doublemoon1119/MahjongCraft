# Minecraft 26.1.2 Fabric

## Purpose

`minecraft-v26.1.2-fabric` is the runnable Fabric adapter and packaging module for Minecraft 26.1.2. It compiles
the [shared Fabric sources](../../fabric/README.md) with its own, and packages common modules and resources into
the distributable mod JAR.

Its Gradle project path is `:minecraft_v26.1.2_fabric`.

## Responsibilities

- Send and receive the mod's packets as Fabric API payload types: each channel is registered in the
  direction it sends, and its payload carries the bytes the shared channel code writes.
- Hold the mod metadata `fabric.mod.json`, the access widener and the mixin configuration.

The adapter code shared by every Minecraft version is described in the [shared Fabric
sources](../../fabric/README.md).

## Dependencies

It composes the Minecraft common layers, all required logic and flow modules, the extension API
and the built-in rules, Fabric Loader/API, Fabric Language Kotlin, Loom, Koin, and KToml.
History storage uses [the SQLite history storage](../../../../mahjong-storage/history/sqlite/README.md);
this backend is not a dependency of the platform-neutral Flow modules.

## Development runs

Run from the repository root, selecting the target explicitly:

```shell
./gradlew :minecraft_v26.1.2_fabric:runClient "-PmahjongcraftTarget=minecraft-v26.1.2-fabric"
./gradlew :minecraft_v26.1.2_fabric:runServer "-PmahjongcraftTarget=minecraft-v26.1.2-fabric"
```

Development runs also load the [debug tools module](../fabric-debug/README.md), which provides the
`/mahjongcraft debug` commands; the packaged mod does not contain it.

Client and dedicated-server runs use separate directories,
`platform/minecraft/v26.1.2/fabric/run/client` and `run/server`.
Server startup requires the usual Minecraft server setup, including EULA acceptance;
these tasks are interactive development launches, not automated tests.

Compatibility checks can load extra mods into development runs with `-PmahjongcraftDevMods`
(see [Minecraft Build](../../../../docs/contributing/platform/minecraft/build.md#development-runtime-mods)). This module and the
example module declare the same groups:

- `shaders`: Sodium and Iris, for checking rendering with and without a shader pack. The group also
  puts the Complementary Reimagined shader pack in `run/client/shaderpacks` and turns it on before the client
  starts, so manual runs and automated tests both run with shaders.
- `modmenu`: ModMenu and the Text Placeholder API it requires, for checking the mod list entry, whose settings button opens the client settings.
- `recipes`: JEI and the MezzConfig library it requires, for checking crafting recipes in game.
- `object-info`: Jade, for checking what it tells about tables, tiles, scoring sticks and bots. The automated client
  test's `object-info` step looks at them, so its pictures show Jade's tooltip.

```shell
./gradlew :minecraft_v26.1.2_fabric:runClient "-PmahjongcraftTarget=minecraft-v26.1.2-fabric" "-PmahjongcraftDevMods=shaders,modmenu"
```

The ModMenu integration itself is part of the mod: it compiles against the ModMenu API without bundling
it, and `fabric.mod.json` lists ModMenu under `suggests`.

## Testing

Tests cover runtime wiring, commands, rendering calculations, persistence, resources, table lifecycle,
and server services. The target build also packages the final mod artifact; this Minecraft version is not obfuscated, so nothing is remapped.

For a focused test run from the repository root:

```shell
./gradlew :minecraft_v26.1.2_fabric:test "-PmahjongcraftTarget=minecraft-v26.1.2-fabric"
```

Use the [complete Minecraft target checks](../../README.md) before committing.
The public API signature check runs in the [Minecraft 26.1.2 mod](../mod/README.md) module, which compiles the
shared `api` packages and the `NativeMahjongExtension` and `NativeMahjongClientExtension` registration
interfaces; it does not guarantee compatibility with a different Minecraft version or loader.
