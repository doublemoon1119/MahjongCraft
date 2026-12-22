# Sichuan Minecraft Presentation

## Purpose

How the built-in Sichuan rule appears in Minecraft on every supported version, packaged as a Minecraft
extension that uses only the [rule](../../../rule/README.md) and the public
[Minecraft API](../../../../../platform/minecraft/api/README.md).

## Responsibilities

- Room settings, round information, the names of the opening choices and settlement templates for the rule.
- Where a player's won tiles appear in the round history, and the void suit marker on each seat.
- The rule's achievements, decided from the fans of each win settlement.
- The Minecraft extension that registers all of the above.
- The rule's version-independent resources: translations, voice files and their sound list. The rule's
  advancements depend on the Minecraft version and live in the version modules.

## Boundaries

- Production code depends only on the rule and the Minecraft API. Apart from its own rule package, it uses only
  their protected API.
  `verifyPublicApiUsage` checks this.
- It does not call Minecraft or a loader. Each loader packages its resources into the mod and merges its
  language files and sound list with those of the other modules; a key defined in two modules fails the build.

## Testing

Tests use the registry implementations in [Minecraft common](../../../../../platform/minecraft/common/README.md)
to check what the extension registers.
