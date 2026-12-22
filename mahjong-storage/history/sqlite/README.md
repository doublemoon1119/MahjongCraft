# Mahjong History Storage: SQLite

[![Maven Central](https://img.shields.io/maven-central/v/com.doublemoon1119.mahjongcraft/mahjong-storage-history-sqlite)](https://central.sonatype.com/artifact/com.doublemoon1119.mahjongcraft/mahjong-storage-history-sqlite)

Add it as `com.doublemoon1119.mahjongcraft:mahjong-storage-history-sqlite:<version>`; see
[Depending on MahjongCraft](../../../docs/contributing/versioning.md#depending-on-mahjongcraft).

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
- `jvmMain`: `JdbcHistoryConnections`, which opens a file with SQLite JDBC, and the SLF4J log.
- `wasmJsMain`: `NodeHistoryConnections`, which opens a file with `node:sqlite`.

## Connections

The store asks `SqliteHistoryConnections` for connections and closes them. It keeps one open between
operations, so the database file stays in use until the store is closed. The store switches to the dispatcher
its connections name before it touches the database, so its suspending functions can be called from any
thread. The interface documents what an implementation must provide.

- **JVM**: `JdbcHistoryConnections`.
- **Node.js**: `NodeHistoryConnections`. It needs Node.js 22.16 or later within version 22, or version 24 or
  later. Opening a database on another version fails with a message that names the supported versions.
- **Browsers**: no connection is included. Implement `SqliteHistoryConnections` with a `SqlDriver` for the
  SQLite build of your choice; a driver whose calls suspend is supported.

## Boundaries

The module does not depend on a platform. The platform gives it:

- the database connections, which include the file location,
- a `HistoryLog` that receives the diagnostics,
- the storage settings, built from the platform's own configuration,
- the venue description and the already encoded character appearance of each archived player,
- an opaque token for the world that owns the session, which the writer compares when it retries.

Commands, network limits, player identities and the translation of results into messages stay on the
platform.

## Compatibility

This library is platform API: it is for programs that host MahjongCraft, such as the Minecraft mod, not for
extensions. All of it may change in any release without notice.

## Dependencies

It implements the storage contract of [mahjong-flow-server](../../../mahjong-flow/server/README.md) and stores
the formats of [mahjong-format-persistence](../../../mahjong-format/persistence/README.md). It uses SQLDelight.
On the JVM it also uses SQLite JDBC. `Slf4jHistoryLog` logs through SLF4J, which this library does not bring
along: a program that uses that object adds SLF4J itself, and other programs do not need it.

## Testing

The tests use real SQLite files in temporary directories. They cover the schema, archiving, retention,
queries and the writer's lifecycle. Tests of shared behaviour run on the JVM and on Node.js; tests that need
threads or JDBC run on the JVM only.
