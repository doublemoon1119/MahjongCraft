# Mahjong Storage Common: SQLite

This module is not published to Maven Central; see
[Published Libraries](../../../docs/contributing/build.md#published-libraries).

## Purpose

`mahjong-storage-common-sqlite` is what the SQLite storage modules have in common, on the JVM and on
Kotlin/Wasm: connections, transactions, opening and upgrading a database file, and diagnostics.

## Responsibilities

- Create a database, or open an existing one after checking its integrity, version and structure.
- Upgrade an older database in one transaction, and leave the file unchanged when it is damaged or written by
  a newer version.
- Run transactions, keep one connection open between operations, and close the database once every operation
  has ended.
- Report SQLite failures the same way on every platform.

## Layout

- `commonMain`: `SqliteDatabase`, which owns the connections and transactions of one file, and `SqliteSchema`,
  which describes the tables and versions of one kind of database.
- `jvmMain`: `JdbcSqliteConnections`, which opens a file with SQLite JDBC, and the SLF4J log.
- `wasmJsMain`: `NodeSqliteConnections`, which opens a file with `node:sqlite`, and the console log.

## Connections

`SqliteDatabase` asks `SqliteConnections` for connections and closes them. It keeps one open between
operations, so the database file stays in use until the database is closed. It switches to the dispatcher its
connections name before it touches the database, so its suspending functions can be called from any thread.
The interface documents what an implementation must provide.

- **JVM**: `JdbcSqliteConnections`.
- **Node.js**: `NodeSqliteConnections`. It needs Node.js 22.16 or later within version 22, or version 24 or
  later. Opening a database on another version fails with a message that names the supported versions.
- **Browsers**: no connection is included. Implement `SqliteConnections` with a `SqlDriver` for the SQLite
  build of your choice; a driver whose calls suspend is supported.

## Boundaries

The module contains no table, query or name of a particular kind of data. A storage module describes its
database with a `SqliteSchema` and keeps its own tables and queries; storage modules depend on this module and
not on each other.

## Compatibility

This module is platform API: it is for the storage modules and for programs that host MahjongCraft, not for
extensions. All of it may change in any release without notice.

## Dependencies

It uses SQLDelight's driver interface and the version steps of
[mahjong-format-persistence](../../../mahjong-format/persistence/README.md). On the JVM it also uses SQLite
JDBC. `Slf4jStorageLog` logs through SLF4J, which this module does not bring along: a program that uses that
object adds SLF4J itself, and other programs do not need it.

## Testing

The tests use real SQLite files in temporary directories and run on the JVM and on Node.js. The
[history storage](../../history/sqlite/README.md) tests cover upgrades, failures and concurrent use in more
detail with a complete database.
