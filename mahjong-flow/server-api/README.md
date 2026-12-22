# Mahjong Flow Server API

[![Maven Central](https://img.shields.io/maven-central/v/com.doublemoon1119.mahjongcraft/mahjong-flow-server-api)](https://central.sonatype.com/artifact/com.doublemoon1119.mahjongcraft/mahjong-flow-server-api)

Add it as `com.doublemoon1119.mahjongcraft:mahjong-flow-server-api:<version>`; see
[Depending on MahjongCraft](../../docs/contributing/versioning.md#depending-on-mahjongcraft).

## Purpose

`mahjong-flow-server-api` holds the extension points of the authoritative server: the resolvers, handlers and
factories an extension registers, and the registrars it registers them through.

## Responsibilities

- Define the extension points for custom actions and commands, rule decisions, post-action and post-reaction
  outcomes, win settlement details and round continuation, in `flow.server.api.extension.v0`.
- Define the matching registrars in `flow.server.api.registration.v0`.

## Boundaries

The module holds contracts only. The use cases, coordinators, repositories and registries that call these
extension points live in [mahjong-flow-server](../server/README.md), which extensions cannot see through
[mahjong-extension-api](../../mahjong-extension/api/README.md). Its packages are protected public API; see
[Public API Compatibility](../../docs/contributing/extensions-and-registries.md#public-api-compatibility).

## Compatibility

The public declarations in [`api/mahjong-flow-server-api.api`](api/mahjong-flow-server-api.api) (JVM) and
[`api/mahjong-flow-server-api.klib.api`](api/mahjong-flow-server-api.klib.api) (Kotlin/Wasm) are kept
compatible as described in [Versions and Compatibility](../../docs/contributing/versioning.md). Every other
public declaration may change in any release without notice.

## Dependencies

It depends on [mahjong-logic](../../mahjong-logic/README.md) and
[mahjong-flow-common](../common/README.md).

## Testing

The module has no tests of its own; the server tests exercise these contracts through their registries.

From the repository root, run
`./gradlew :mahjong-flow:mahjong-flow-server-api:check "-PmahjongcraftTarget=core"` to check its reference
signatures. See [CONTRIBUTING.md](../../CONTRIBUTING.md) for full verification.
