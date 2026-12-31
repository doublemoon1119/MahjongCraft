# Shared Forge and NeoForge Sources

## Purpose

This folder holds code and tests that both Forge and NeoForge use and Fabric does not, such as integrations with mods
that exist only for these two loaders. It is not a Gradle project: [Minecraft 1.20.1
Forge](../v1.20.1/forge/README.md) and [Minecraft 1.21.1 NeoForge](../v1.21.1/neoforge/README.md) compile it
together with their own sources.

## Responsibilities

- Provide the Touhou Little Maid integration: a mahjong work mode, seating at a table, playing as an AI and
  favorability.

## Boundaries

- The code calls Minecraft, MahjongCraft and the other mod, but no Forge or NeoForge API, because those differ between
  the two loaders. Code that needs a loader's API belongs in that loader's module.
- Code that Fabric can use too belongs in the [shared mod sources](../mod/README.md).
- Files whose format or folder differs between Minecraft versions, such as mod metadata and tags, stay in each version's
  module.

Where the code of an integration belongs is described in [Integrations with Other
Mods](../../../docs/contributing/platform/minecraft/build.md#integrations-with-other-mods).
