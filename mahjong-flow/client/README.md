# Mahjong Flow Client

[![Maven Central](https://img.shields.io/maven-central/v/com.doublemoon1119.mahjongcraft/mahjong-flow-client)](https://central.sonatype.com/artifact/com.doublemoon1119.mahjongcraft/mahjong-flow-client)

Add it as `com.doublemoon1119.mahjongcraft:mahjong-flow-client:<version>`; see
[Depending on MahjongCraft](../../docs/contributing/versioning.md#depending-on-mahjongcraft).

## Purpose

`mahjong-flow-client` maintains client-side application state derived from authoritative server updates.

## Responsibilities

- Track decision-timer state derived from authoritative timer updates.
- Provide client-oriented services through shared flow contracts and dependency injection.

## Boundaries

The module does not own authoritative rules, accept commands, implement
transport, or contain Minecraft rendering code.

## Compatibility

This library is platform API: it is for programs that host MahjongCraft, such as the Minecraft mod, not for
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
