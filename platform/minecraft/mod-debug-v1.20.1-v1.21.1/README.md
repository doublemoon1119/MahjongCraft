# Shared Mod Debug Tools for Minecraft 1.20.1 and 1.21.1

## Purpose

This folder holds development-only code that is the same for Minecraft 1.20.1 and 1.21.1 but not for every supported
version. It is not a Gradle project: the [Minecraft 1.20.1](../v1.20.1/mod-debug/README.md) and [Minecraft
1.21.1](../v1.21.1/mod-debug/README.md) debug modules compile it together with their own sources.

## Responsibilities

- Give the automated tests one way to send input, read the main render target, create worlds and run world commands.
- Read the Jade tooltip and create the entities that the debug tools need.

## Boundaries

- Code that compiles for every supported version belongs in the [shared debug tools](../mod-debug/README.md).
- Nothing here is packaged into the mod.
