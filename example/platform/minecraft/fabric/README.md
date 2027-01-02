# Shared Fabric Example

These are the Fabric example sources shared by every Minecraft version. Each version's Fabric example, the
[Fabric 1.20.1 example](../v1.20.1/fabric/README.md), the [Fabric 1.21.1 example](../v1.21.1/fabric/README.md) and
the [Fabric 26.1.2 example](../v26.1.2/fabric/README.md), compiles them with its own files and packages the
result. This is not a Gradle project.

The result is the independently packaged example mod, with ID `mahjongcraft_example`.
It depends on MahjongCraft and combines the two example libraries into its own JAR.
It does not bundle MahjongCraft, its dependencies or another copy of Kotlin.

The entrypoints load the platform-independent pairing rule and its shared Minecraft presentation.
What the example registers is listed in the [shared Minecraft example code](../mod/README.md);
these sources only decide how to register it on Fabric.
The main initializer writes the chair, bench, cushion, actor, three Mahjong tables and creative tab
to the registries as soon as it runs, through `FabricExampleRegistrar.kt`:
[one file for 1.20.1 and 1.21.1](../fabric-v1.20.1-v1.21.1/src/main/kotlin/com/doublemoon1119/mahjongcraft/example/fabric/FabricExampleRegistrar.kt)
and [one for 26.1.2](../v26.1.2/fabric/src/main/kotlin/com/doublemoon1119/mahjongcraft/example/fabric/FabricExampleRegistrar.kt).
It also adds the actor attributes, the actor-on-cushion interaction and the public game-event listeners.
The client initializer registers furniture, actor and hand-reveal chip renderers; a separate client
extension registers preview factories. The dedicated server does not load either client entrypoint.
Seat providers are registered through the extension callback without reading native content during
construction. World lookup and seating occur only when the provider is used.

Each version's build script depends on MahjongCraft's projects in this repository and loads
them as a separate mod in the development runs. A separate mod depends on a MahjongCraft release
instead and does not need that setup.

The block chair uses a temporary invisible support. Empty leftover supports do not occupy a seat:
queries leave them alone, and the seating service cleans its own empty supports before creating one.
Supports with passengers are preserved. The cushion is
the seat entity itself and retains its UUID when the world is saved and loaded. Both use the public
seat contracts rather than MahjongCraft's internal stool implementation or dependency container.
See the [example guide](../README.md) for commands and development-world isolation.

## Mahjong tables

The three tables use the [table hooks](../../../../platform/minecraft/mod/README.md#mahjong-tables)
without extending MahjongCraft's built-in table. Each controller block entity implements
`MahjongTableController` and saves its state through MahjongCraft's NBT functions; every block of a
table implements `MahjongTableStructureBlock`. MahjongCraft finds them without a registration step.

- **One-block table:** a single controller block. Its model is drawn 3×3 wide, the largest a JSON
  model allows, while its collision and outline stay inside its own block.
- **Low table:** a 3×3 single layer with the controller in the centre. Placing it fills all nine
  blocks; breaking or replacing any of them removes the whole table, and only the broken block drops
  the item.
- **Round table:** the same structure as the low table with a round top. Its centre pedestal stays
  below the tabletop, so it never enters the play layer.

All three keep the tabletop at the top of their own blocks, so the layer above them is the play
layer. Every block waterlogs like a vanilla block when placed in a water source.

To see the play-space check, create a room at one of these tables and place a block, torch or water
on the tabletop layer: every room member sees a red outline and the host cannot start. A block
placed higher, at the height of the floating displays, does not stop the game from starting.

The loader entry points are [`ExampleMod.kt`](src/main/kotlin/com/doublemoon1119/mahjongcraft/example/fabric/ExampleMod.kt)
and [`ExampleModClient.kt`](src/main/kotlin/com/doublemoon1119/mahjongcraft/example/fabric/ExampleModClient.kt).
Furniture and seating behavior is covered by focused tests such as
[`ExampleCushionPlacementTest.kt`](../mod/src/test/kotlin/com/doublemoon1119/mahjongcraft/example/minecraft/mod/furniture/ExampleCushionPlacementTest.kt),
[`ExampleFurnitureSeatRulesTest.kt`](../common/src/commonTest/kotlin/com/doublemoon1119/mahjongcraft/example/minecraft/ExampleFurnitureSeatRulesTest.kt),
and [`ExampleGameEventChatTest.kt`](../mod/src/test/kotlin/com/doublemoon1119/mahjongcraft/example/minecraft/mod/event/ExampleGameEventChatTest.kt).
These tests exercise decision and geometry seams.

## World actors and seat integration

[`ExampleNativeMahjongExtension.kt`](../mod/src/main/kotlin/com/doublemoon1119/mahjongcraft/example/minecraft/mod/ExampleNativeMahjongExtension.kt)
registers participant eligibility and borrowed/owned factories through the public registrars.
The provider recognizes only `ExampleActorEntity`; `canJoin` checks the placer against the room host.
Acquiring a borrowed handle uses exactly `context.participant`, without spawning or replacing it.
`prepare` captures posture before changing it; `release` restores only its own token and never
removes a borrowed actor. Minecraft saves the original posture while the actor is controlled.
`seatAssigned` saves the public seat request. `ExampleActorReturnToSeat` implements this example's
own return behavior within six blocks through its furniture services. Without a seat, it safely
teleports to the assigned position and stands only when the space is clear and the ground supports it.
It waits when blocked or when an existing seat cannot be used. The framework does not pull borrowed
actors back; other integrations decide how to move their own actors.

[`ExampleNativeMahjongClientExtension.kt`](../mod/src/main/kotlin/com/doublemoon1119/mahjongcraft/example/minecraft/mod/ExampleNativeMahjongClientExtension.kt)
is declared under `mahjongcraft:client_extension`. Its factory creates an independent entity without
adding it to the world. Preview disposal discards only that independent object. The public appearance
descriptor stores capability IDs, not native objects or arbitrary NBT. The same client extension
registers a hand-reveal chip preview with the server kind's definition, so round replays draw the chip
too.

The bench reuses the chair's support and mount service. Cushions use the same mount service from
manual interaction, actor placement and their provider. No example reaches into MahjongCraft's DI,
internal room repository or private seating implementation.

Focused checks include actor authorization, token-scoped cleanup, original-pose NBT, bench connection
geometry, appearance persistence, client entrypoint isolation and actual remapped-JAR resources.
Use the [parent guide](../README.md#example-actors-and-benches) for in-game steps and coverage limits.
