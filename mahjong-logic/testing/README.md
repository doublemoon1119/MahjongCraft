# Mahjong Logic Testing

## Purpose

`mahjong-logic-testing` provides shared domain fixtures for tests.

Its Gradle project path is `:mahjong-logic:mahjong-logic-testing`.

## Responsibilities

- Build deterministic tiles, hands, players, tables, and rule contexts.
- Reduce duplication across logic, flow, AI, and platform tests.

## Boundaries

This module is test infrastructure, not a public runtime dependency.
Its helpers must not become an alternate domain API.

## Dependencies

It depends only on [mahjong-logic](../README.md) and on no rule, so a core test that needs a
built-in rule has to declare it. The fake table has no rule-specific defaults; the
[Riichi test fixtures](../../mahjong-rules/riichi/testing/README.md) add Riichi's default table components.
Rule-specific fixtures live with their rule, not here.

## Testing

Consumers exercise these fixtures as part of their own test suites.
A focused domain test run from the repository root is:

```shell
./gradlew :mahjong-logic:mahjong-logic:jvmTest "-PmahjongcraftTarget=core"
```

This does not cover every Flow, AI, or platform consumer.
Verify shared-fixture changes with the full core build (`./gradlew build "-PmahjongcraftTarget=core"`),
and include the targets of the platforms whose tests use the changed fixtures.
