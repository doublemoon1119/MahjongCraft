# Riichi rule

## Purpose

The built-in four-player and three-player Japanese riichi mahjong rule, packaged as an extension
that uses only the public [extension API](../../../mahjong-extension-api/README.md).

## Responsibilities

- Rule logic: tiles, walls, hand evaluation, scoring and round progression.
- Flow additions: rule-specific outcomes, decisions and commands.
- Network and save formats for the rule's own data.
- AI handlers and opponent models for the rule's own actions.
- The extension that registers all of the above.

## Boundaries

- Production code depends only on `mahjong-extension-api` and uses only its protected API.
  `verifyPublicApiUsage` checks this.
- Minecraft presentation of this rule lives in [its Minecraft modules](../platform/minecraft/common/README.md).
