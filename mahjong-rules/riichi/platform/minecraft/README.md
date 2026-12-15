# Riichi Minecraft presentation

## Purpose

How the built-in Riichi rule appears in Minecraft, packaged as a Minecraft extension that uses only the
[rule](../../rule/README.md) and the public [Minecraft API](../../../../platform/minecraft/api/README.md).

## Responsibilities

- Room settings, round information, table props and settlement templates for the rule.
- Tile names, catalogue entries, sounds and achievements for the rule.
- The Minecraft extension that registers all of the above.

## Boundaries

- Production code depends only on the rule and the Minecraft API. Apart from its own rule package, it uses only
  their protected API.
  `verifyPublicApiUsage` checks this.
- It does not call Minecraft or a loader. Translations, textures and sound files stay in the Minecraft
  platform modules' resources.

## Testing

Tests use the registry implementations in [Minecraft common](../../../../platform/minecraft/common/README.md)
to check what the extension registers.
