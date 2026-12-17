# Mahjong Flow Testing

## Purpose

`mahjong-flow-testing` provides reusable fakes and builders for application-flow tests.

Its Gradle project path is `:mahjong-flow:mahjong-flow-testing`.

## Responsibilities

- Supply fake event and presentation publishers, repositories, clocks, and state services.
- Construct deterministic flow scenarios for server and platform integration tests.

## Boundaries

This module is test-only and does not define production behavior or authoritative policy.

## Dependencies

It depends on [mahjong-logic](../../mahjong-logic/README.md),
[mahjong-flow-common](../common/README.md),
[mahjong-flow-server](../server/README.md),
[mahjong-ai](../../mahjong-ai/README.md), the protocol and persistence formats in
[mahjong-format](../../mahjong-format/README.md),
[mahjong-extension-api](../../mahjong-extension/api/README.md), coroutines, coroutine test utilities, and Kotlin
Serialization JSON. It does not depend on any rule: registries filled with the built-in rules and other fixtures that
need them are in the [built-in rule test registrations](../../mahjong-rules/testing/README.md).

## Testing

Its fakes are exercised by Flow, AI, and Minecraft adapter test suites.
A focused Flow server test run from the repository root is:

```shell
./gradlew :mahjong-flow:mahjong-flow-server:jvmTest "-PmahjongcraftTarget=core"
```

Run the full core build (`./gradlew build "-PmahjongcraftTarget=core"`) for shared-fixture changes,
and include the Minecraft target when platform consumers are affected.
Fixture-library compilation alone does not verify the behavior of its consumers.
