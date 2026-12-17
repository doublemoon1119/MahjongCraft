# Built-in rule test registrations

## Purpose

Test fixtures that need every built-in rule at once: registries filled the same way the running mod fills them,
headless history registries, ranking helpers and the recorded replays used by capacity tests.

## Responsibilities

- Register the built-in rules' modules, network and save formats, win celebration cues and AI into test registries.
- Provide the recorded Riichi replays that capacity tests load.

## Boundaries

- Only test source sets may depend on this module; production code must not.
- Fixtures for a single rule belong in that rule's own testing module, for example
  [Riichi's](../riichi/testing/README.md). Rule-neutral fixtures belong in the [logic](../../mahjong-logic/testing/README.md) and
  [flow](../../mahjong-flow/testing/README.md) fixture modules,
  which does not depend on any rule.

## Testing

The fixtures are exercised by the core, rule and Minecraft tests that run with the built-in rules.
