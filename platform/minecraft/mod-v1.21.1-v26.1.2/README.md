# Shared Mod Sources for Minecraft 1.21.1 and 26.1.2

## Purpose

This folder holds adapter code, tests and data pack files that are the same for Minecraft 1.21.1 and 26.1.2 but not for
every supported version. It is not a Gradle project: [Minecraft 1.21.1 mod](../v1.21.1/mod/README.md) and [Minecraft
26.1.2 mod](../v26.1.2/mod/README.md) compile it together with their own sources.

## Responsibilities

- Register the item data components that store the tile and scoring stick values, and convert items from worlds that
  are older than components.
- Define the advancement triggers and hold the built-in advancements, loot tables and tags in the format of these
  versions.
- Hold the mixins whose targets did not change between these versions. Each version lists them in its own mixin config.

## Boundaries

- Code that compiles for every supported version belongs in the [shared mod sources](../mod/README.md).
- Code that differs between these two versions stays in each version's mod module.
