# Minecraft 1.21.1 Mod

[![Maven Central](https://img.shields.io/maven-central/v/com.doublemoon1119.mahjongcraft/mahjong-minecraft-v1.21.1-api)](https://central.sonatype.com/artifact/com.doublemoon1119.mahjongcraft/mahjong-minecraft-v1.21.1-api)

The Minecraft 1.21.1 API is part of this module and is published as `mahjong-minecraft-v1.21.1-api`; see
[Depending on MahjongCraft](../../../../docs/contributing/platform/minecraft/versioning.md).

## Purpose

`minecraft-v1.21.1-mod` compiles the [shared Minecraft mod sources](../../mod/README.md) against Minecraft
1.21.1, together with the 1.21.1 adapters and the files that differ by Minecraft version. Every loader that
targets Minecraft 1.21.1 compiles both.

Its Gradle project path is `:minecraft_v1.21.1_mod`, and its code uses the
`com.doublemoon1119.mahjongcraft.platform.minecraft.mod` package.

## Responsibilities

- Provide the 1.21.1 side of every adapter the shared code calls: the `vanilla` package and the version base
  classes, such as the entity, block, screen, button, saved data and item bases. Adapters named after a 1.21.1
  method only call that method, so that the shared code's imports resolve.
- Register the item data components that store the tile and scoring stick values.
- Hold the files that each Minecraft version keeps its own copy of, such as the entity type factory, the
  achievement trigger and the translucent vertex consumer.
- Store version-specific data formats: recipes, advancements, loot tables and item tags, and the access
  transformer.
- Hold the client mixins every loader applies, in the `mixin.client` package. Each loader lists them in its
  own mixin configuration; this module compiles them against the Mixin and MixinExtras annotations only.
  A point in the frame that no loader exposes, such as the end of world rendering, is published through
  a loader-neutral hook in the `loader` package.

## Boundaries

Loader APIs do not belong here; this module compiles against vanilla Minecraft only, so using one
fails its build. Code that is the same for every Minecraft version belongs in the
[shared sources](../../mod/README.md). Logic that does not need Minecraft classes belongs in
[minecraft-common](../../common/README.md), as do assets that remain compatible across Minecraft
versions.

## Dependencies

The module uses the target-specific Java toolchain and release configured by the Minecraft mod
convention, and ModDevGradle in vanilla mode, through its NeoForm version, for Minecraft itself. Loader modules
compile its sources and package its resources together with their own; its own JAR uses Mojang names
and is never distributed. See [Minecraft Build](../../../../docs/contributing/platform/minecraft/build.md#version-mod-modules).

Its public API for mods that extend MahjongCraft is published as `mahjong-minecraft-v1.21.1-api`,
released together with the mod; see
[Published Minecraft API](../../../../docs/contributing/platform/minecraft/build.md#published-minecraft-api).

## Testing

Run this module's tests against vanilla Minecraft from the repository root:

```shell
./gradlew :minecraft_v1.21.1_mod:test "-PmahjongcraftTarget=minecraft-v1.21.1-fabric"
```

The run also covers the shared tests and this version's data pack files. Checking this module alone
is not a substitute for the [complete target build](../../README.md), which compiles its code into
each loader.
