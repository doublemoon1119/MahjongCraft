# Mahjong History Storage

## Purpose

Game record storage backends. Each backend implements the `HistoryStore` contract of
[mahjong-flow-server](../../mahjong-flow/server/README.md).

## Modules

| Module | Responsibility |
| --- | --- |
| [sqlite](sqlite/README.md) | Stores game records in one SQLite database file. |
