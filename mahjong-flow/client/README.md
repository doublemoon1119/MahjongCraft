# Mahjong Flow Client

This module is not published to Maven Central. The last published version is 0.4.1; see
[Published Libraries](../../docs/contributing/build.md#published-libraries).

## Purpose

`mahjong-flow-client` maintains client-side application state derived from authoritative server updates.

## Responsibilities

- Track decision-timer state derived from authoritative timer updates.
- Provide client-oriented services through shared flow contracts and dependency injection.

## Boundaries

The module does not own authoritative rules, accept commands, implement
transport, or contain Minecraft rendering code.

## Compatibility

This module is platform API: it is for programs that host MahjongCraft, such as the Minecraft mod, not for
extensions. All of it may change in any release without notice.

## Dependencies

It depends on [mahjong-logic](../../mahjong-logic/README.md),
[mahjong-flow-common](../common/README.md), and coroutines.

## Testing

Tests cover the decision-timer state store and its timing updates. Shared
fixtures are provided by the testing modules.

From the repository root, run
`./gradlew :mahjong-flow:mahjong-flow-client:check "-PmahjongcraftTarget=core"`.
Platform screens and input adapters are tested in their own platform modules,
not here. See [CONTRIBUTING.md](../../CONTRIBUTING.md) for full verification.
