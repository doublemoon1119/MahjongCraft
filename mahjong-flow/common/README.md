# Mahjong Flow Common

[![Maven Central](https://img.shields.io/maven-central/v/com.doublemoon1119.mahjongcraft/mahjong-flow-common)](https://central.sonatype.com/artifact/com.doublemoon1119.mahjongcraft/mahjong-flow-common)

Add it as `com.doublemoon1119.mahjongcraft:mahjong-flow-common:<version>`; see
[Depending on MahjongCraft](../../docs/contributing/versioning.md#depending-on-mahjongcraft).

## Purpose

`mahjong-flow-common` defines application state and contracts shared by clients and servers.

## Responsibilities

- Model games, rooms, timers, decisions, rule decision, and pending transitions.
- Track per-game seat control, including AI-controlled seats and forced automatic play.
- Define event, snapshot, synchronization, and presentation request contracts.
- Define history facts and observer snapshots shared by recording, replay, and spectating.
- Project committed game facts into read-only events, such as match start, actions
  performed, round settlement, rule results, round completion and match end, and
  group each transaction's events into one batch; platform adapters own listener
  registration and delivery.

## Boundaries

This module does not execute authoritative commands, persist files, send packets, or render platform UI.

## Compatibility

The public declarations in [`api/mahjong-flow-common.api`](api/mahjong-flow-common.api) (JVM) and
[`api/mahjong-flow-common.klib.api`](api/mahjong-flow-common.klib.api) (Kotlin/Wasm) are kept compatible as
described in [Versions and Compatibility](../../docs/contributing/versioning.md). Every other public
declaration may change in any release without notice.

## Dependencies

It depends on [mahjong-logic](../../mahjong-logic/README.md) and coroutines. It does not
depend on a DI framework; platform composition registers its services.

## Testing

Tests cover shared models, timers, snapshots, ranking calculations, rule decision
state, event projection, and win celebration cue resolution. Shared fixtures come from
[mahjong-flow-testing](../testing/README.md).

From the repository root, run
`./gradlew :mahjong-flow:mahjong-flow-common:check "-PmahjongcraftTarget=core"`.
`check` also checks the signatures of its protected packages, listed in
[Finding the API](../../mahjong-extension/api/README.md#finding-the-api); platform
subscription signatures require the corresponding platform target. See
[CONTRIBUTING.md](../../CONTRIBUTING.md) for verification policy.
