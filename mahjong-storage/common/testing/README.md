# Mahjong Storage Testing

## Purpose

`mahjong-storage-common-testing` holds the helpers that the tests of several storage modules share.

Its Gradle project path is `:mahjong-storage:common:mahjong-storage-common-testing`.

## Responsibilities

- Open SQLite files in temporary directories on every platform, and read or change them outside the storage
  module under test.
- Wrap connections so that a test can change statements, make them fail or make them suspend.

## Boundaries

This module is test infrastructure. Only test source sets may depend on it.

## Dependencies

It depends on [the shared SQLite module](../sqlite/README.md).

## Testing

The storage modules that use the helpers exercise them.
