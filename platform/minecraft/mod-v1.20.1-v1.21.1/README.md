# Shared Mod Sources for Minecraft 1.20.1 and 1.21.1

## Purpose

This folder holds adapter code that is the same for Minecraft 1.20.1 and 1.21.1 but not for every supported version. It
is not a Gradle project: [Minecraft 1.20.1 mod](../v1.20.1/mod/README.md) and [Minecraft 1.21.1
mod](../v1.21.1/mod/README.md) compile it together with their own sources.

## Responsibilities

- Turn the mouse and keyboard methods of these versions into the ones the shared screens override.
- Draw screens, widgets and HUDs through `GuiCanvas`, the drawing surface the shared code uses.
- Draw entities, panels and other content in the world through `WorldCanvas`, and define the custom render types it uses.
- Turn the save methods of entities into the ones the shared entities override, and read saved fields.
- Name the types that other versions call differently, such as `Identifier`.

## Boundaries

- Code that compiles for every supported version belongs in the [shared mod sources](../mod/README.md).
- Code that differs between these two versions stays in each version's mod module.
