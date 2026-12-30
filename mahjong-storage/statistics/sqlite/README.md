# Mahjong Statistics Storage: SQLite

This module is not published to Maven Central; see
[Published Libraries](../../../docs/contributing/build.md#published-libraries).

## Purpose

`mahjong-storage-statistics-sqlite` stores player statistics in one SQLite database file, on the JVM and on
Kotlin/Wasm. The file is separate from the game records, so deleting or pruning those does not change the
statistics.

## Responsibilities

- Keep the participants and wins of each running match, so that a match can continue after a restart.
- Turn a completed match into one row for each human player. A match that was not completed is not counted.
- Keep how often each player achieved each win pattern in a match, and the tiles of their largest win in it.
- Answer queries by rule, by the number of human players and for the most recent matches only.
- Leave out a saved win that can no longer be read, for example because its extension was removed, and answer the rest.

## Counting

The rows hold counts, never rates. What counts as a win or a deal-in is decided by
`MatchStatisticsProjector` and `CompletedMatchStatistics` in
[mahjong-flow-common](../../../mahjong-flow/common/README.md); this module only stores the result.

Every update carries the decision revision of the match, which is saved with the match. After a server stopped
unexpectedly, the world save can be older than the statistics. `reconcile` compares both when a world opens and
withdraws everything recorded after the saved revision, including a result that was already counted. For this
reason the participants and wins of an ended match stay in the file until the next `reconcile`.

A match whose start was never recorded, for example because the file could not be opened at that time, is not counted
when it ends. The platform can add completed matches from the game records with `importCompleted`; matches that are
already recorded stay as they are.

## Boundaries

The module does not know where the file lives, when matches start or who may read the statistics; the platform
decides that.

## Compatibility

This module is platform API: it is for programs that host MahjongCraft, not for extensions. All of its
declarations may change in any release without notice. The database file is an authoritative format: from its
first release on, a structural change needs a version step, see
[Persistence](../../../docs/contributing/persistence.md).

## Dependencies

It implements the storage contract of [mahjong-flow-server](../../../mahjong-flow/server/README.md), stores the tiles
of wins in the formats of [mahjong-format-persistence](../../../mahjong-format/persistence/README.md) and uses
[the shared SQLite module](../../common/sqlite/README.md), which also lists the supported platforms.

## Testing

The tests use real SQLite files in temporary directories and run on the JVM and on Node.js. `format/` holds the
committed structure of the database.
