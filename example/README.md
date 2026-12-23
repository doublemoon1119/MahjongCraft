# MahjongCraft Examples

This directory contains small extensions that show how to use MahjongCraft's
public extension points. Examples are optional: normal builds and the main mod
do not load them.

To start an extension of your own, follow the [extension tutorial](../docs/tutorial/README.md) first. The
examples cover more of the API.

## Reading order

The example is split into layers, from the most general to the most specific. Read them in this
order and stop once you have what you need:

1. [Platform-independent extension](rule/README.md): the rule, AI strategy and settings,
   with no platform code.
2. A platform adapter. Minecraft is currently the only platform; its
   [example guide](platform/minecraft/README.md) describes the layers in more detail:
   1. [Minecraft common](platform/minecraft/common/README.md): presentation shared by every Minecraft
      version and loader.
   2. The [shared Minecraft example](platform/minecraft/mod/README.md): the extension class that
      connects the example to MahjongCraft, and the furniture, tables and actors.
   3. One loader adapter, for example the [shared Fabric](platform/minecraft/fabric/README.md)
      or [Forge 1.20.1](platform/minecraft/v1.20.1/forge/README.md) adapter: how the loader finds the
      extension and how the content is registered.

In Minecraft, connecting a mod to MahjongCraft takes two things:

- An extension class that implements the extension interfaces.
- Its declaration in the loader's mod metadata.

Blocks, items and entities are registered the usual way for that loader. MahjongCraft does not
require a particular registration style. The example passes its registration through its own
`ExampleRegistrar` only so that every loader shares one list of content. A mod for a single loader
does not need it.

The example's build scripts depend on MahjongCraft's projects in this repository, and their
development runs are set up for that. A separate mod depends on MahjongCraft releases instead, so those
parts of the build scripts are not meant to be copied. [Depending on
MahjongCraft](../docs/contributing/versioning.md#depending-on-mahjongcraft) shows how to depend on the libraries.

## What the examples cover

| Capability | Example | Where to look |
| --- | --- | --- |
| Rule, tile wall and tile interpretation | Pairing Mahjong and inverted Character 1 | [pairing tests](rule/src/commonTest/kotlin/com/doublemoon1119/mahjongcraft/example/pairing) |
| Multi-choice room setting | Selected ranks build the actual wall | [submission and save test](platform/minecraft/common/src/commonTest/kotlin/com/doublemoon1119/mahjongcraft/example/minecraft/ExamplePairingMultiChoiceSubmissionTest.kt) |
| Multi-roll opening | Temporary dealer, final dealer and wall opening | [opening tests](rule/src/commonTest/kotlin/com/doublemoon1119/mahjongcraft/example/pairing/ExamplePairingRoundOpeningProcedureTest.kt) |
| Optional rule decision | Two-tile exchange | [rule decision tests](rule/src/commonTest/kotlin/com/doublemoon1119/mahjongcraft/example/decision) |
| Extension action and command | Once-per-round hand reveal | [action tests](rule/src/commonTest/kotlin/com/doublemoon1119/mahjongcraft/example/action) |
| Tile component and style body | Optional public tile faces | [pairing tests](rule/src/commonTest/kotlin/com/doublemoon1119/mahjongcraft/example/pairing/ExamplePairingRuleCoreTest.kt) |
| AI strategy | Tsumogiri strategy and a tuned built-in expected-value strategy | [AI tests](rule/src/commonTest/kotlin/com/doublemoon1119/mahjongcraft/example/ai) |
| Network and persistence registration | Example-owned DTOs and mappings | [round-trip test](rule/src/commonTest/kotlin/com/doublemoon1119/mahjongcraft/example/ExampleFormatRoundTripTest.kt) |
| Minecraft presentation | Names, settings, history text and tile assets | [common adapter](platform/minecraft/common/README.md) |
| Public table props | Saved bonus tiles and custom hand-reveal tokens | [table prop guide](platform/minecraft/README.md#bonus-tiles-and-table-props) |
| Native seating | Block chair and persistent cushion | [shared mod code](platform/minecraft/mod/README.md) |
| Public game events | Administrator chat observer | [shared mod code](platform/minecraft/mod/README.md) |
| Missing-extension recovery | Keep authoritative data and restore it after reinstall | [recovery procedure](platform/minecraft/README.md#safe-recovery-check) |

The table lists only the capabilities this example uses.

The pairing example also demonstrates rule-owned public table props. At the start of each
round it selects one fewer bonus kind than the number of kinds in the configured wall. The
selection is saved in a table component, so the centre display and self-draw
settlement use the same values. Repeated copies of one kind count once; the inverted
Character 1 is treated as the Character 1 kind for this example. Each opponent pays the configured base plus that
number of matching kinds. Players who reveal their hand also add custom gold tokens to the same central layout.

## Compatibility boundaries

The examples use only MahjongCraft's public API, the packages listed in
[Finding the API](../mahjong-extension/api/README.md#finding-the-api). Each example module's `check` runs
`verifyPublicApiUsage`, which fails when example code uses any other MahjongCraft type.

The examples do not claim to implement the following future work:

- third-party table implementations or AI world characters;
- extra claim, flower and other flow capabilities not needed by this example;
- new progress, sound, opponent-model or special-continuation integrations.

These limits describe the example, not a restriction on the public API.

## Build commands

Build from the repository root with the example switch and a platform target. The `core` target has
no example modules, so the platform-independent extension is built together with a platform adapter.
For example, with the Fabric 1.20.1 target:

```shell
./gradlew build "-PmahjongcraftTarget=minecraft-v1.20.1-fabric" "-PmahjongcraftExample=true"
```

The [Minecraft example guide](platform/minecraft/README.md) lists the other targets and contains the
client and server run commands, packaging checks and the safe missing-mod procedure.
