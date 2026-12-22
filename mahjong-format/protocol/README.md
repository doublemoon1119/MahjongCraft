# Mahjong Format Protocol

[![Maven Central](https://img.shields.io/maven-central/v/com.doublemoon1119.mahjongcraft/mahjong-format-protocol)](https://central.sonatype.com/artifact/com.doublemoon1119.mahjongcraft/mahjong-format-protocol)

Add it as `com.doublemoon1119.mahjongcraft:mahjong-format-protocol:<version>`; see
[Depending on MahjongCraft](../../docs/contributing/versioning.md#depending-on-mahjongcraft).

## Purpose

`mahjong-format-protocol` defines the serializable messages exchanged between MahjongCraft clients and servers.

## Responsibilities

- Encode transport-safe messages and payloads, including game and room snapshot
  synchronization, history queries, and replays.
- Map controlled domain and application values to DTOs and back.
- Support registered polymorphic extension payloads.

## Boundaries

DTOs carry data only. This module does not choose a network protocol, open
connections, authorize commands, or mutate game state.

## Compatibility

The public declarations in [`api/mahjong-format-protocol.api`](api/mahjong-format-protocol.api) (JVM) and
[`api/mahjong-format-protocol.klib.api`](api/mahjong-format-protocol.klib.api) (Kotlin/Wasm) are kept
compatible as described in [Versions and Compatibility](../../docs/contributing/versioning.md). Every other
public declaration may change in any release without notice.

## Dependencies

It depends on [mahjong-logic](../../mahjong-logic/README.md),
[mahjong-flow-common](../../mahjong-flow/common/README.md), and Kotlin Serialization.

## Dependency injection

The module does not depend on a DI framework. Platform composition registers the runtime
registry implementation and `NetworkJson`, the network format with its extension-aware serializers, as
[Minecraft common](../../platform/minecraft/common/README.md) does. DTO models remain plain serializable data;
bootstrap and codecs share the same registry instance.

## Testing

Tests verify DTO round trips, timer payloads, enum wire names, and extension-aware serialization behavior.

From the repository root, run
`./gradlew :mahjong-format:mahjong-format-protocol:check "-PmahjongcraftTarget=core"`.
Actual packet transport and server admission checks are verified by their
owning adapters and services. See [CONTRIBUTING.md](../../CONTRIBUTING.md) for
full verification.
