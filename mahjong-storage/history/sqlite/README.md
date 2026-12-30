# Mahjong History Storage: SQLite

This module is not published to Maven Central. The last published version is 0.4.1; see
[Published Libraries](../../../docs/contributing/build.md#published-libraries).

## Purpose

`mahjong-storage-history-sqlite` stores game records in one SQLite database file, on the JVM and on
Kotlin/Wasm. All the storage logic is shared; a platform only supplies the connection.

## Responsibilities

- Create, open and upgrade the database.
- Write pending history events, archive finished matches as compact replays, and keep partial records of
  interrupted matches.
- Answer the history list, match summary, rule settings and round queries.
- Apply the retention policy: prune old matches, keep tombstones of pruned ones and recover disk space.
- Run the history writer, which moves pending events from the authoritative state to the database in the
  background and confirms them only after the database commit.

## Layout

- `commonMain`: the schema, the store, the history writer, archiving, queries and retention, written against
  the SQLDelight `SqlDriver`. Every database call suspends.
- `jvmMain` and `wasmJsMain`: gzip compression of the replays.

Connections, transactions, and opening and upgrading the file come from
[the shared SQLite module](../../common/sqlite/README.md), which also lists the supported platforms.

## Boundaries

The module does not depend on a platform. The platform gives it:

- the database connections, which include the file location,
- a `StorageLog` that receives the diagnostics,
- the storage settings, built from the platform's own configuration,
- the venue description and the already encoded character appearance of each archived player,
- an opaque token for the world that owns the session, which the writer compares when it retries.

Commands, network limits, player identities and the translation of results into messages stay on the
platform.

## Compatibility

This module is platform API: it is for programs that host MahjongCraft, such as the Minecraft mod, not for
extensions. All of it may change in any release without notice.

## Dependencies

It implements the storage contract of [mahjong-flow-server](../../../mahjong-flow/server/README.md) and stores
the formats of [mahjong-format-persistence](../../../mahjong-format/persistence/README.md). It uses SQLDelight
and [the shared SQLite module](../../common/sqlite/README.md).

## Testing

The tests use real SQLite files in temporary directories. They cover the schema, archiving, retention,
queries and the writer's lifecycle. Tests of shared behaviour run on the JVM and on Node.js; tests that need
threads or JDBC run on the JVM only.
