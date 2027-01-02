# Shared Minecraft Mod Sources

## Purpose

This folder holds the code, resources and tests that call Minecraft but are the same for every supported
Minecraft version, and use no loader API. It is not a Gradle project: each version's mod module, such as
[Minecraft 1.20.1 mod](../v1.20.1/mod/README.md), compiles it together with its own sources, and the loader
modules of that version compile both. The code uses the `com.doublemoon1119.mahjongcraft.platform.minecraft.mod`
package.

## Responsibilities

- Hold loader-independent Minecraft code, such as entities, blocks, items, screens, renderers and save data.
- Hold resources whose format does not change between Minecraft versions, such as the core shaders.
- Hold tests for that code; they run once in each version's mod module.

## Boundaries

- Where Minecraft versions differ, call an adapter or extend a base class that every version's mod module
  provides with the same name, mostly in the `vanilla` package, instead of calling the differing API directly.
  The naming of those adapters is described in [Minecraft Build](../../../docs/contributing/platform/minecraft/build.md#version-mod-modules).
- Data pack files whose format or folder name changes between Minecraft versions, such as recipes,
  advancements, loot tables and item tags, belong in each version's mod module.
- Logic that does not need Minecraft classes belongs in [minecraft-common](../common/README.md).

## Mahjong tables

A table implements the [table contract](../api/README.md#table-contract) on its
controller block entity and `MahjongTableStructureBlock` on every block of the table, including the
controller, which returns its own position. MahjongCraft uses the structure block to find the table
when any of its blocks is broken; the break policy then applies to the whole table.

The table's own callbacks call `MahjongTables`; no built-in table class needs to be extended. For
example, with the method names of Minecraft 1.20.1:

```kotlin
override fun use(/* ... */): InteractionResult = MahjongTables.interact(world, pos, state, player, hit)

// In the controller block; pos is the controller position.
override fun onRemove(state: BlockState, world: Level, pos: BlockPos, newState: BlockState, moved: Boolean) {
    if (!state.`is`(newState.block)) MahjongTables.onControllerRemoved(world, pos)
    super.onRemove(state, world, pos, newState, moved)
}
```

Two of these methods have other names on newer versions:

- From 1.21.1 the block's `use` method is `useWithoutItem`.
- On 26.1.2 a block learns of its removal only after its block entity is gone. Call `onControllerRemoved`
  from the block entity's `preRemoveSideEffects` instead, which runs only when the block is replaced by a
  different one. Minecraft skips that method for commands such as `/setblock`; MahjongCraft then
  calls it on the controller's block entity. If the block entity is a `Container`, MahjongCraft calls only
  `onControllerRemoved`, so that no items drop.

Call `onControllerRemoved` once per removal, while the controller block entity still exists.
The block entity passes the state to the `readNbt` and `writeNbt` functions from its own load and save
methods; MahjongCraft chooses the NBT keys. `MahjongTables.playSpaceCells` lists the play layer for
checking a model during design. These functions are the same on every loader.

When removing one block also removes the rest of a multi-block table, remove only the blocks whose
own state still points back to the same controller. A copy tool can place another table with the
same ID so that its blocks fill cells this table expects; checking the part stored in each block
leaves that table whole.

A table that keeps working with a block missing keeps its controller; a table that cannot work
without the removed block must remove its controller, which calls `onControllerRemoved`. When a
player breaks a block of a table whose controller is still there, MahjongCraft keeps the table's
room or match.

## Seat providers

Integrations register a fixed-seat provider through `NativeMahjongExtension.registerSeatProviders`
and its `SeatProviderRegistrar`. Register an ID in the integration's namespace during extension
initialization; MahjongCraft freezes the registry once every extension has registered:

```kotlin
registry.register(RegisteredSeatProvider("example:furniture", provider, priority = 0))
```

The provider resolves only the requested table seat. It may recognize a block, an entity, or a
particular slot on a multi-seat object, but it must not scan for a replacement chair or claim a
foreign passenger. The returned `SeatTarget` must expose a stable `SeatIdentity`, finite
geometry, occupancy inspection, and a revalidated `trySit` operation.

Seat providers run on the server thread and own the Minecraft-specific work: checking loaded
chunks and collision space, moving the rider, and creating or removing only resources owned by
the provider. A normal refusal must leave the rider unchanged. If another passenger occupies
the target, return `OCCUPIED`; if space is blocked, return `BLOCKED` or `FAILED` as appropriate.

The registry works the same on every loader. MahjongCraft does not maintain compatibility adapters
for every furniture mod, and registering a provider does not grant permission to remove or control
entities owned by another mod.

Opening a game seats players and AI world characters alike; see
[Seating and lifetime](../../../docs/contributing/platform/minecraft/presentation.md#seating-and-lifetime).
Built-in stools accept riders already in their world. Cross-world players may use the checked
standing fallback, but are not first teleported into a stool to attempt mounting.
Non-player cross-world transfer remains the responsibility of the entity's lifecycle adapter.

Provider exceptions stop automatic seating for that rider because occupancy could not be
confirmed. Other riders are still processed. Recovery is deliberately limited: MahjongCraft
does not forcibly remove an unknown vehicle or search the world for another safe position.

## Testing

The tests run with each version's mod module, for example:

```shell
./gradlew :minecraft_v1.20.1_mod:test "-PmahjongcraftTarget=minecraft-v1.20.1-fabric"
```
