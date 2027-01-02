# Shared Mod Debug Tools for Minecraft 1.21.1 and 26.1.2

## Purpose

This folder holds development-only code that is the same for Minecraft 1.21.1 and 26.1.2 but not for every supported
version. It is not a Gradle project: the [Minecraft 1.21.1](../v1.21.1/mod-debug/README.md) and [Minecraft
26.1.2](../v26.1.2/mod-debug/README.md) debug modules compile it together with their own sources.

## Responsibilities

- Control the tick rate of the integrated server in the automated tests.
- Connect test bots, and run commands and read entities for the debug tools.
- Hold the debug mixins whose targets did not change between these versions. Each version lists them in its own mixin
  config.

## Boundaries

- Code that compiles for every supported version belongs in the [shared debug tools](../mod-debug/README.md).
- Nothing here is packaged into the mod.
