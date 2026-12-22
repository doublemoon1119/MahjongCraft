# Mahjong Flow Server

[![Maven Central](https://img.shields.io/maven-central/v/com.doublemoon1119.mahjongcraft/mahjong-flow-server)](https://central.sonatype.com/artifact/com.doublemoon1119.mahjongcraft/mahjong-flow-server)

Add it as `com.doublemoon1119.mahjongcraft:mahjong-flow-server:<version>`; see
[Depending on MahjongCraft](../../docs/contributing/versioning.md#depending-on-mahjongcraft).

## Purpose

`mahjong-flow-server` is the authoritative application layer for rooms and games.

## Responsibilities

- Validate and execute gameplay, reaction, rule decision, and room commands.
- Coordinate timers, AI turns, pending transitions, settlement presentations, and round advancement.
- Manage background strategy execution, stale-decision checks, and single-game
  automated advancement without delegating authoritative writes to strategies.
- Apply visibility policy, publish snapshots to players and observers, and manage server-session lifecycle.
- Track which venue each player belongs to.
- Record history events, answer history queries, and run headless history generation.
- Define the history storage contract (`HistoryStore`) and the storage-neutral services built on it:
  the retention policy and cleanup, the retention policy coordinator and the storage usage query. It also
  holds the storage-neutral values a backend reports and accepts: storage settings, writer stage and status,
  archive status, generation receipts, retry and management results, and the writer observer and probe.
- Host extensible outcome, continuation, and rule decision registries. Their extension points and
  registrars live in [mahjong-flow-server-api](../server-api/README.md).

## Boundaries

The server module is platform-neutral. It does not render Minecraft entities,
parse Minecraft commands, or choose a concrete persistence backend. The SQLite history storage
implements its storage contract in a separate module.

## Compatibility

This library is platform API: it is for programs that host MahjongCraft, such as the Minecraft mod, not for
extensions. All of it may change in any release without notice.

## Dependencies

It depends on [mahjong-logic](../../mahjong-logic/README.md),
[mahjong-ai](../../mahjong-ai/README.md), [mahjong-flow-common](../common/README.md),
[mahjong-flow-server-api](../server-api/README.md), and coroutines.

## Dependency injection

The module does not depend on a DI framework. `ServerSession` builds the services of one world
session from `ServerSessionPorts`, the interfaces and frozen registries the platform provides:

- Each service is created on first use and shared for the rest of the session. Every dependency that
  has a platform implementation is passed explicitly, so no constructor default silently replaces it.
  The AI decision executor's time source and the store's history clock keep their built-in defaults.
- `ServerSessionAuthority` is the only way to load saved state, clear derived state and release
  memberships. It builds its restore and cleanup parts from its own store and memberships. Its
  constructor still takes the decision timers, availability and offline pause separately, so platform
  code takes the authority from `ServerSession.authority` instead of building one.
- The platform's DI hands the session's services to platform code, as
  [Minecraft common](../../platform/minecraft/common/README.md) does.

## Testing

Unit and integration tests cover use cases, orchestration, AI driving, lifecycle
recovery, visibility, settlement handoffs, history, and complete match flows.

From the repository root, run
`./gradlew :mahjong-flow:mahjong-flow-server:check "-PmahjongcraftTarget=core"`.
Platform schedulers and database integration still require their adapter tests.
See [CONTRIBUTING.md](../../CONTRIBUTING.md) for full verification.
