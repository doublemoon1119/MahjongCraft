# Mahjong AI

[![Maven Central](https://img.shields.io/maven-central/v/com.doublemoon1119.mahjongcraft/mahjong-ai)](https://central.sonatype.com/artifact/com.doublemoon1119.mahjongcraft/mahjong-ai)

Add it as `com.doublemoon1119.mahjongcraft:mahjong-ai:<version>`; see
[Depending on MahjongCraft](../docs/contributing/versioning.md#depending-on-mahjongcraft).

## Purpose

`mahjong-ai` provides reusable, pluggable computer-player strategies.

## Responsibilities

- Define and register `MahjongAiStrategy` implementations.
- Choose gameplay commands from an AI-visible decision context.
- Choose rule decision submissions with deterministic fallbacks.
- Provide the random strategy and an expected-value strategy configured for
  beginner, intermediate, and advanced information levels by the bundled
  extensions. Third-party extensions can register the expected-value strategy
  with their own information level and parameters.
- Pass every strategy factory the same runtime services, built-in or not: the
  match's rule module, the opponent models and the commands for rule-specific
  actions.
- Offer a strategy only for the rules it names, or for every rule when it names
  none.
- Choose the default strategy: the one a rule names, or else the beginner
  strategy, which works with every rule.

## Boundaries

Strategies receive controlled contexts and return commands or submissions. They
do not mutate games directly, access Minecraft APIs, or bypass server-side
validation. The Flow server owns scheduling and execution of AI decisions; this
module only supplies strategy and opponent-model behavior.

## Compatibility

The public declarations in [`api/mahjong-ai.api`](api/mahjong-ai.api) (JVM) and
[`api/mahjong-ai.klib.api`](api/mahjong-ai.klib.api) (Kotlin/Wasm) are kept compatible as described in
[Versions and Compatibility](../docs/contributing/versioning.md). Every other public declaration may change in any
release without notice.

## Dependencies

The module depends on [mahjong-logic](../mahjong-logic/README.md) and
[mahjong-flow-common](../mahjong-flow/common/README.md).

## Testing

Tests cover registry behavior, legal decision selection, opponent-model
behavior, and deterministic rule decision behavior. Shared logic fixtures are
supplied by [mahjong-logic-testing](../mahjong-logic/testing/README.md), and Riichi fixtures by
[the Riichi test fixtures](../mahjong-rules/riichi/testing/README.md).

From the repository root, run
`./gradlew :mahjong-ai:check "-PmahjongcraftTarget=core"`. See
[CONTRIBUTING.md](../CONTRIBUTING.md) for project-wide checks.
