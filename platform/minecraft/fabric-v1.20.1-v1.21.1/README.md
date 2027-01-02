# Shared Fabric Sources for Minecraft 1.20.1 and 1.21.1

## Purpose

This folder holds Fabric code that is the same for Minecraft 1.20.1 and 1.21.1 but not for every supported version. It
is not a Gradle project: [Minecraft 1.20.1 Fabric](../v1.20.1/fabric/README.md) and [Minecraft 1.21.1
Fabric](../v1.21.1/fabric/README.md) compile it together with their own sources.

## Responsibilities

- Connect the shared client events and registrations to the Fabric API events and registries of these versions.
- Register the built-in resource packs and look up baked models through the Fabric API.
- Name the Fabric API types that later versions renamed.

## Boundaries

- Code that compiles for every supported version belongs in the [shared Fabric sources](../fabric/README.md).
- Code that differs between these two versions stays in each version's Fabric module.
