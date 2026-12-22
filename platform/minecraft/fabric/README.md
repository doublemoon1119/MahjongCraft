# Shared Fabric Sources

## Purpose

This folder holds the Fabric adapter code and tests that are the same for every supported Minecraft version.
It is not a Gradle project: each version's Fabric module, such as [Minecraft 1.20.1
Fabric](../v1.20.1/fabric/README.md) and [Minecraft 1.21.1 Fabric](../v1.21.1/fabric/README.md), compiles it
together with its own sources. The code uses the `com.doublemoon1119.mahjongcraft.platform.fabric` package.

## Responsibilities

- Register Fabric blocks, items, entities, commands, networking, and lifecycle hooks.
- Render tables, tiles, animations, settlements, and showcases.
- Connect authoritative flow services to Minecraft persistence and player interaction.
- Provide history storage and queries, player-facing screens, administrator tools,
  and Fabric context access for game-event listeners.
- Provide the ModMenu integration and the Iris shadow pass check.

## Boundaries

- Fabric-specific APIs remain in the Fabric modules. Reusable rules and flow behavior belong in core modules;
  code that calls Minecraft without a loader belongs in the [shared mod sources](../mod/README.md), and
  cross-loader Minecraft contracts and assets in [minecraft-common](../common/README.md).
- Where the Fabric API differs between Minecraft versions, such as networking, each version's Fabric module
  provides the part with the same name; mod metadata, the access widener, the mixin configuration and data
  pack files also stay in each version's module.

## Version check

During login the server asks the client for its MahjongCraft version through a Fabric API login query and
refuses the login when the versions differ, ignoring the build metadata after `+`. The disconnect screen says
which version the server needs and which the client has. A client without the mod does not understand the
query and logs in as before. The login waits until the server has decided for that connection; a client that
never answers is handled by the vanilla login timeout. A refused login stays held until the connection closes,
so the server never places that player. The check needs it on both sides: builds without it neither send nor
answer the query.

## Dependency injection

The common module holds runtime metadata and the services both graphs share; server and client
adapters live in separate modules. The Koin compiler plugin checks each application entry point's
complete graph at build time. Formal graph tests reject duplicate bindings and verify registry
identity and factory lifetimes.

## Unreadable saved data

The world always loads, even when saved mahjong data cannot be read.

- Rooms, games and unsaved history (`data/mahjongcraft_authoritative_state.dat`): mahjong is
  disabled for the session. Every authoritative write is refused, tables cannot be broken by
  players, managed tiles keep their entities, and the file is left untouched.
- Table locations (`data/mahjongcraft_table_locations.dat`): the index is rebuilt as tables load
  and replaces the unreadable file on the next save; mahjong stays available.
- History database (`mahjongcraft/history.sqlite`): recording and browsing history pause; games
  continue.

Players who try to use mahjong see a short message on the action bar. Administrators and the
single-player host receive the file, the likely cause and recovery steps in chat when they join.
When an extension that provided saved types is missing, reinstall it and restart. Moving the file
away is a last resort that discards every room, game in progress and unsaved history; back it up
first.

## Extension bootstrap

Discovery materializes the extension entrypoints once and composes Core, Minecraft common,
and Fabric registration in that order. Each bootstrap runs built-in callbacks first, records
each extension's additions, and freezes its registry aggregate only after that layer succeeds.
Extension IDs must be namespaced and unique within the layer.

Fabric's aggregate holds the same registry instances used by gameplay services.
Built-in registrations belong to `BuiltInNativeMahjongExtension`; the bootstrap does not
construct replacement registries or provide a reduced initialization path for tests.
Failure aborts startup without rolling back completed layers or retrying partial registration.

## Extensions

Other mods declare extensions as entrypoints in their `fabric.mod.json`. One class may implement the extension
interfaces of every layer and needs only one declaration:

- `mahjongcraft:extension`: classes that implement `MahjongExtension`, and optionally
  `MinecraftMahjongExtension` and `NativeMahjongExtension`.
- `mahjongcraft:client_extension`: classes that implement `NativeMahjongClientExtension`. A dedicated server
  does not load them.

```json
"entrypoints": {
  "mahjongcraft:extension": ["com.example.ExampleExtension"],
  "mahjongcraft:client_extension": ["com.example.ExampleClientExtension"]
}
```

An extension whose class is missing, does not implement the interface or fails while it is created is skipped
and logged, so the other extensions still load. Failures that cannot be isolated, such as running out of
memory, still stop the game.

## Mahjong tables and seats

Table hooks and seat providers work the same on every loader. See
[Mahjong tables](../mod/README.md#mahjong-tables) and [Seat providers](../mod/README.md#seat-providers)
in the shared Minecraft mod sources.
