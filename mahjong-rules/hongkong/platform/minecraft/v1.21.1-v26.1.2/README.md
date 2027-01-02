# Hong Kong Resources for Minecraft 1.21.1 and 26.1.2

## Purpose

The resources of the built-in Hong Kong rule that only fit Minecraft 1.21.1 and 26.1.2: the rule's advancements in
the format of these versions (the `advancement` folder and `id` plus `components` icons).

## Responsibilities

- Hold the rule's advancement JSON under `src/jvmMain/resources/data/mahjongcraft`.

## Boundaries

- It has no code. The rule's presentation code and its version-independent resources are in
  [the rule's Minecraft common module](../common/README.md).
- Every loader of these Minecraft versions packages these resources into the mod.
