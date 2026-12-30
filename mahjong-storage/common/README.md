# Mahjong Storage Common

## Purpose

Code that several storage backends share. It knows nothing about what a backend stores.

## Modules

| Module | Responsibility |
| --- | --- |
| [sqlite](sqlite/README.md) | Opens, upgrades and uses one SQLite database file. |
| [testing](testing/README.md) | Test support for the storage modules. |
