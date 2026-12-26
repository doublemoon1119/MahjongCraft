# Built-in Rules

## Purpose

`mahjong-rules` holds the rules that ship with MahjongCraft. Each rule is built the same way a
third-party extension is: it uses only the public [extension API](../mahjong-extension/api/README.md).
Built-in rules build their IDs with `MahjongCraftMetadata`, whose namespace belongs to MahjongCraft;
a third-party extension uses its own namespace instead.

## Rules

| Rule | Documentation |
| --- | --- |
| Riichi (four-player and three-player) | [Riichi](riichi/README.md) |
| Taiwan | [Taiwan](taiwan/README.md) |
| Sichuan | [Sichuan](sichuan/README.md) |
| Guobiao (Mahjong Competition Rules) | [Guobiao](guobiao/README.md) |
| Hong Kong | [Hong Kong](hongkong/README.md) |

## Structure

Each rule folder has a `rule` module with the rule itself and, under `platform/minecraft`, a `common` module
with its Minecraft presentation and one module per Minecraft version with the rule's advancements in that
version's format. The presentation module uses only the rule and the public
[Minecraft API](../platform/minecraft/api/README.md), the same way a third-party Minecraft extension does.
A rule whose fixtures are shared by other modules' tests also has a `testing` module, for example
[Riichi's](riichi/testing/README.md); fixtures used only by the rule's own tests stay in its test sources.
Fixtures that need every built-in rule at once are in [`testing`](testing/README.md).
