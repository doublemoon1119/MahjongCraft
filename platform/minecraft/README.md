<p align="center"><img src="../../docs/assets/branding/banner.jpg" alt="MahjongCraft"></p>

# Minecraft Platform

<p>
<a href="https://www.curseforge.com/minecraft/mc-mods/mahjongcraft"><img src="https://img.shields.io/curseforge/dt/544804?logo=curseforge&label=&suffix=%20&style=flat&color=242629&labelColor=F16436&logoColor=1C1C1C" alt="CurseForge"></a>
<a href="https://modrinth.com/mod/mahjongcraft"><img src="https://img.shields.io/modrinth/dt/mahjongcraft?logo=modrinth&label=&suffix=%20&style=flat&color=242629&labelColor=5CA424&logoColor=1C1C1C" alt="Modrinth"></a>
<a href="https://github.com/doublemoon1119/MahjongCraft/actions/workflows/ci-minecraft.yml?query=branch%3Amain"><img src="https://github.com/doublemoon1119/MahjongCraft/actions/workflows/ci-minecraft.yml/badge.svg?branch=main" alt="CI (Minecraft)"></a>
<a href="https://github.com/doublemoon1119/MahjongCraft/actions/workflows/ci-minecraft-client.yml?query=branch%3Amain"><img src="https://github.com/doublemoon1119/MahjongCraft/actions/workflows/ci-minecraft-client.yml/badge.svg?branch=main" alt="CI (Minecraft client)"></a>
</p>

## Purpose

The Minecraft adapter turns MahjongCraft flow and domain state into a playable mod.

## Requirements

Install the mod on both the server and the clients. Supported Minecraft versions and loaders:

- Minecraft 1.20.1: Fabric and Forge.
- Minecraft 1.21.1: Fabric and NeoForge.

### Fabric

<p>
<a href="https://fabricmc.net/"><img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/fabric_vector.svg" alt="Available for Fabric" height="40"></a>&nbsp;&nbsp;
<a href="https://github.com/FabricMC/fabric-api"><img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/requires/fabric-api_vector.svg" alt="Requires Fabric API" height="40"></a>&nbsp;&nbsp;
<a href="https://github.com/FabricMC/fabric-language-kotlin"><img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/requires/fabric-language-kotlin_vector.svg" alt="Requires Fabric Language Kotlin" height="40"></a>
</p>

Requires [Fabric API](https://github.com/FabricMC/fabric-api) and
[Fabric Language Kotlin](https://github.com/FabricMC/fabric-language-kotlin).

### Forge and NeoForge

<p>
<a href="https://files.minecraftforge.net/"><img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/forge_vector.svg" alt="Available for Forge" height="40"></a>&nbsp;&nbsp;
<a href="https://neoforged.net/"><img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/neoforge_vector.svg" alt="Available for NeoForge" height="40"></a>
</p>

Requires [Kotlin for Forge](https://github.com/thedarkcolour/KotlinForForge).

## Compatible mods

All of these are optional.

- [Jade](https://github.com/Snownee/Jade): shows information about tables, tiles, scoring sticks and mahjong bots.
- [Touhou Little Maid](https://github.com/TartaricAcid/TouhouLittleMaid) (Forge and NeoForge): maids sit down at a table
  and play. The chair from that mod also works as a seat, for players and maids: place it where
  a stool would go, facing the table.
- [Mod Menu](https://github.com/TerraformersMC/ModMenu) (Fabric): opens the MahjongCraft settings from the list of mods.

## Commands

[Commands](commands.md) lists the commands for players and server administrators.

## Data packs

Data packs can add their own mahjong advancements, such as one for 50 wins with a certain yaku.
[Data Packs](data-packs.md) explains the triggers and lists the IDs.

## Resource packs

The mod's textures, models, sounds and voice lines can all be replaced by a resource pack, as in any other mod, so a
new look does not need a fork. They are under `assets/mahjongcraft/`.

模組的材質、模型、音效與宣告語音都可以用資源包替換，例如麻將牌、點棒、牌尺、骰子、牌桌與椅子，換外觀不需要另外修改模組

Two things are not obvious from the files:

- A tile is made of several images in `textures/item/mahjong_tile/`. Replace them together, so that they match:
  - Faces: one image per tile, such as `mahjong_tile_m1.png`.
  - Body and back: `mahjong_tile_cover.png`. Screens and text show the back with `mahjong_tile_back.png`.
  - Transparent tiles: the `mahjong_tile_transparent_` images for the faces, and `mahjong_tile_cover_transparent.png`
    for the body.
- The backgrounds and buttons of the interface have no images in the mod, but a pack can add them. See
  [Replaceable backgrounds](../../docs/contributing/platform/minecraft/presentation.md#replaceable-backgrounds).

## Project page

[mod-page.md](mod-page.md) holds the description shown on the Modrinth and CurseForge project pages. Both
platforms are updated by pasting it by hand, so it links to a mod's source repository and not to either platform.
A change that players would notice, such as a new rule or a
changed requirement, updates the page in the same commit.

## Layers

| Layer | Responsibility |
| --- | --- |
| [Minecraft API](api/README.md) | The public API that extensions use to present a rule in Minecraft, shared across supported versions. |
| [Cross-version common](common/README.md) | Minecraft-facing contracts, assets, configuration, layout, and presentation models shared across supported versions. |
| [Shared Minecraft mod sources](mod/README.md) | Code, resources and tests that are the same for every supported Minecraft version; each version's mod module compiles them. |
| [Shared mod sources for Minecraft 1.20.1 and 1.21.1](mod-v1.20.1-v1.21.1/README.md) | Adapter code that is the same for these two versions but not for every supported one; both mod modules compile it. |
| [Shared mod sources for Minecraft 1.21.1 and 26.1.2](mod-v1.21.1-v26.1.2/README.md) | Adapter code and data pack files that are the same for these two versions but not for every supported one; both mod modules compile it. |
| [Minecraft 1.20.1 mod](v1.20.1/mod/README.md) | Minecraft 1.20.1 adapters and version-specific files, compiled with the shared sources against vanilla Minecraft. |
| [Minecraft 1.21.1 mod](v1.21.1/mod/README.md) | Minecraft 1.21.1 adapters and version-specific files, compiled with the shared sources against vanilla Minecraft. |
| [Minecraft 26.1.2 mod](v26.1.2/mod/README.md) | Minecraft 26.1.2 adapters and version-specific files, compiled with the shared sources against vanilla Minecraft. |
| [Shared Fabric sources](fabric/README.md) | Fabric runtime integration, rendering, commands and persistence that are the same for every supported Minecraft version; each version's Fabric module compiles them. |
| [Shared Fabric sources for Minecraft 1.20.1 and 1.21.1](fabric-v1.20.1-v1.21.1/README.md) | Fabric registration that is the same for these two versions but not for every supported one; both Fabric modules compile it. |
| [Minecraft 1.20.1 Fabric](v1.20.1/fabric/README.md) | Fabric 1.20.1 networking and metadata, compiled with the shared Fabric sources, and final mod packaging. |
| [Minecraft 1.21.1 Fabric](v1.21.1/fabric/README.md) | Fabric 1.21.1 networking and metadata, compiled with the shared Fabric sources, and final mod packaging. |
| [Minecraft 26.1.2 Fabric](v26.1.2/fabric/README.md) | Fabric 26.1.2 registration, networking and metadata, compiled with the shared Fabric sources, and final mod packaging. |
| [Shared Forge and NeoForge sources](forge-neoforge/README.md) | Code that both Forge and NeoForge use and Fabric does not, such as the Touhou Little Maid integration; both loader modules compile it. |
| [Minecraft 1.20.1 Forge](v1.20.1/forge/README.md) | Forge runtime integration, rendering, commands, persistence, and final mod packaging. |
| [Minecraft 1.21.1 NeoForge](v1.21.1/neoforge/README.md) | NeoForge runtime integration, rendering, commands, persistence, and final mod packaging. |
| [Cross-version common debug tools](common-debug/README.md) | Development-only debug code and resources that do not call Minecraft, such as debug rules, scenario data and stress test statistics. |
| [Shared Minecraft mod debug tools](mod-debug/README.md) | Development-only debug commands, scenarios, stress tests and automated tests that are the same for every supported Minecraft version. |
| [Shared mod debug tools for Minecraft 1.20.1 and 1.21.1](mod-debug-v1.20.1-v1.21.1/README.md) | Debug adapter code that is the same for these two versions but not for every supported one. |
| [Shared mod debug tools for Minecraft 1.21.1 and 26.1.2](mod-debug-v1.21.1-v26.1.2/README.md) | Debug code that is the same for these two versions but not for every supported one. |
| [Minecraft 1.20.1 mod debug tools](v1.20.1/mod-debug/README.md) | Minecraft 1.20.1 debug code, such as the automated test's mixins, compiled with the shared debug tools against vanilla Minecraft. |
| [Minecraft 1.21.1 mod debug tools](v1.21.1/mod-debug/README.md) | Minecraft 1.21.1 debug code, compiled with the shared debug tools against vanilla Minecraft. |
| [Minecraft 26.1.2 mod debug tools](v26.1.2/mod-debug/README.md) | Minecraft 26.1.2 debug code, compiled with the shared debug tools against vanilla Minecraft. |
| [Shared Fabric debug sources](fabric-debug/README.md) | Fabric entrypoints for the debug tools that are the same for every supported Minecraft version. |
| [Minecraft 1.20.1 Fabric debug tools](v1.20.1/fabric-debug/README.md) | Fabric 1.20.1 debug tools module, loaded into development runs and never packaged. |
| [Minecraft 1.21.1 Fabric debug tools](v1.21.1/fabric-debug/README.md) | Fabric 1.21.1 debug tools module, loaded into development runs and never packaged. |
| [Minecraft 26.1.2 Fabric debug tools](v26.1.2/fabric-debug/README.md) | Fabric 26.1.2 debug tools module, loaded into development runs and never packaged. |
| [Minecraft 1.20.1 Forge debug tools](v1.20.1/forge-debug/README.md) | Forge entry points for the debug tools, loaded into development runs and never packaged. |
| [Minecraft 1.21.1 NeoForge debug tools](v1.21.1/neoforge-debug/README.md) | NeoForge entry points for the debug tools, loaded into development runs and never packaged. |

## Target

The catalog-backed targets are `minecraft-v1.20.1-fabric`, `minecraft-v1.20.1-forge`,
`minecraft-v1.21.1-fabric`, `minecraft-v1.21.1-neoforge` and `minecraft-v26.1.2-fabric`.
Cross-version code uses the core Java policy; version and loader modules use the Java policy
declared by the selected target.

Run commands from the repository root; quote the target property, including on PowerShell:

```shell
./gradlew build "-PmahjongcraftTarget=minecraft-v1.20.1-fabric"
./gradlew detektAll "-PmahjongcraftTarget=minecraft-v1.20.1-fabric"
```

Each target loads the Minecraft API, the cross-version common layer, its Minecraft version's mod module, one
loader adapter and their debug tools. It does not validate other Minecraft versions or loaders. Several
targets can be selected together, as described in [Build](../../docs/contributing/build.md).

## Boundaries

Version-neutral Minecraft behavior belongs in `common`.
Code that calls a specific Minecraft version belongs in that version's mod module, and loader APIs
belong only in the corresponding loader module. Rules, command validation, and authoritative changes
remain in the core logic and Flow layers.

Minecraft presentation extensions and game-event subscriptions are separate surfaces:
extensions register platform mappings during initialization, while event listeners observe
committed game results. API compatibility is limited to the scope in
[Public API Compatibility](../../docs/contributing/extensions-and-registries.md#public-api-compatibility), not by every public class in the Minecraft modules.

See [Build](../../docs/contributing/build.md) for selecting and building a target, and
[Minecraft Build](../../docs/contributing/platform/minecraft/build.md) for build rules specific to these modules.
