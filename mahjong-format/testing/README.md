# Mahjong Format Testing

## Purpose

`mahjong-format-testing` compares the stored and network formats with the structure files and golden
samples committed in each module's `format/` folder.

Its Gradle project path is `:mahjong-format:mahjong-format-testing`.

## Responsibilities

- Record the DTOs, components and configuration that a module registers, and describe their serialized
  structure as text.
- Compare that text and the golden samples with the committed files, or rewrite them when the module's
  `updateFormatContracts` task runs.

## Boundaries

This module is test infrastructure. Only test source sets may depend on it.

## Dependencies

It depends on [persistence](../persistence/README.md) and [protocol](../protocol/README.md), whose
registries it records, and on `mahjong-logic` and `mahjong-flow-common`. The `mahjongcraft.format-contracts`
convention passes the folder of the format files to the tests that use it.

## Testing

Modules with format files run these comparisons in their own `FormatSnapshotTest` and `FormatSampleTest`.
[Persistence](../../docs/contributing/persistence.md#format-contracts) describes when to update the files.
