# Mahjong History Storage: SQLite

## Purpose

`mahjong-storage-history-sqlite` stores game records in one SQLite database file. It is used on the JVM.

## Responsibilities

- Create and open the database, and keep one connection lease per file so a file is not opened twice.
- Write pending history events, archive finished matches as compact replays, and keep partial records of
  interrupted matches.
- Answer the history list, match summary, rule settings and round queries.
- Apply the retention policy: prune old matches, keep tombstones of pruned ones and recover disk space.
- Run the history writer, which moves pending events from the authoritative state to the database in the
  background and confirms them only after the database commit.

## Layout

- The top-level package holds the schema, the store, the stored records, the replay payload codec, the SQL
  logger and logging.
- `writer`: the history writer, its queries and the pending events it moves.
- `archive`: compact replay archiving and archive status evidence.
- `query`: the list, summary, round and replay queries.
- `maintenance`: retention, disk maintenance and the disk limit tracker.

## Boundaries

The module does not depend on a platform. The platform gives it:

- the database file location,
- the storage settings, built from the platform's own configuration,
- the venue description and the already encoded character appearance of each archived player,
- an opaque token for the world that owns the session, which the writer compares when it retries.

Commands, network limits, player identities and the translation of results into messages stay on the
platform.

## Dependencies

It implements the storage contract of [mahjong-flow-server](../../../mahjong-flow/server/README.md) and stores
the formats of [mahjong-format-persistence](../../../mahjong-format/persistence/README.md). It uses SQLDelight
and SQLite JDBC, and logs through SLF4J, which the platform provides at run time.

## Testing

The tests use real SQLite files in temporary directories. They cover the schema, archiving, retention,
queries and the writer's lifecycle.
