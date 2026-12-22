# Mahjong Logic

[![Maven Central](https://img.shields.io/maven-central/v/com.doublemoon1119.mahjongcraft/mahjong-logic)](https://central.sonatype.com/artifact/com.doublemoon1119.mahjongcraft/mahjong-logic)

Add it as `com.doublemoon1119.mahjongcraft:mahjong-logic:<version>`; see
[Depending on MahjongCraft](../../docs/contributing/versioning.md#depending-on-mahjongcraft).

## Purpose

`mahjong-logic` is the platform-independent domain layer for MahjongCraft.

## Responsibilities

- Model tiles, hands, melds, walls, players, table state, and reactions.
- Define rule-module contracts and registries.
- Provide the hand-value, scoring and round-result contracts that rules implement, and shared helpers
  such as shanten calculation and wall layouts.

The rules themselves live in [`mahjong-rules`](../../mahjong-rules/README.md).

## Round openings

A rule can override `MahjongRuleModule.createRoundOpeningProcedure(playerCount)` to request
several dice rolls, choose the initial dealer, and determine where the wall opens.
Each request names the player and dice count. The initializer generates the
results and passes the completed rolls back to the procedure; the rule does not
roll dice or keep progress in mutable fields.

`TableState.openingDiceRolls` records the current round's results. Selecting the
initial dealer leaves the player list in its fixed seat order. On later rounds,
the opening procedure must retain the dealer chosen by match progression.
Bundled rules use the default single-roll procedure around their existing wall
opening formula, except Riichi played without building a wall, which uses a fixed
opening without dice.

## Boundaries

This module does not depend on Minecraft, networking, persistence storage, UI,
application orchestration, or AI policy. Platform and application concerns
consume its domain types instead. Seat control, such as whether a human or an
AI strategy plays a seat, belongs to the application layer rather than the
player model.

## Compatibility

The public declarations in [`api/mahjong-logic.api`](api/mahjong-logic.api) (JVM) and
[`api/mahjong-logic.klib.api`](api/mahjong-logic.klib.api) (Kotlin/Wasm) are kept compatible as described in
[Versions and Compatibility](../../docs/contributing/versioning.md). Every other public declaration may change
in any release without notice.

## Dependencies

Production code is intentionally self-contained apart from Kotlin libraries and
generated project metadata. Test fixtures come from
[`mahjong-logic-testing`](../testing/README.md) and, for Riichi, from
[the Riichi test fixtures](../../mahjong-rules/riichi/testing/README.md).

## Testing

Tests cover tiles, hands and melds, table state and transitions, wall layouts and round openings,
components, rule configuration, legal actions, hand decomposition and shanten, and settlement results.
Tests of a rule's own scoring live with that rule in [`mahjong-rules`](../../mahjong-rules/README.md).

From the repository root, run
`./gradlew :mahjong-logic:mahjong-logic:check "-PmahjongcraftTarget=core"`. See
[CONTRIBUTING.md](../../CONTRIBUTING.md) for project-wide verification commands.
