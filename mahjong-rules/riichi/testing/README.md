# Riichi test fixtures

## Purpose

Reusable fixtures for tests that run the built-in Riichi rule: component sets, red fives, tile faces and hand
value contexts.

## Responsibilities

- Build Riichi table components, component registries and their snapshots.
- Provide red five and tile face samples, and fake hand value contexts for yaku tests.
- Build fake tables with Riichi's default table components (`FakeRiichiTableStateFactory`).

## Boundaries

- Only test source sets may depend on this module; production code must not.
- It depends only on the [Riichi rule](../rule/README.md) and the rule-neutral
  [logic fixtures](../../../testing/mahjong-logic/README.md). Like tests, it may use the platform API to assemble
  components (for example to resolve tile components for a snapshot), so it is exempt from the extension-side
  API checks that apply to the rule itself.

## Testing

The fixtures are exercised by the Riichi rule's tests and by the core and Minecraft tests that run with the
built-in Riichi rule.
