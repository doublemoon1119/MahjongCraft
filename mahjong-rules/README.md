# Built-in Rules

## Purpose

`mahjong-rules` holds the rules that ship with MahjongCraft. Each rule is built the same way a
third-party extension is: it uses only the public [extension API](../mahjong-extension-api/README.md).
Built-in rules build their IDs with `MahjongCraftMetadata`, whose namespace belongs to MahjongCraft;
a third-party extension uses its own namespace instead.

## Rules

| Rule | Documentation |
| --- | --- |
| Riichi (four-player and three-player) | [Riichi](riichi/README.md) |
| Taiwan | [Taiwan](taiwan/README.md) |

## Structure

Each rule folder has a `rule` module with the rule itself. Minecraft presentation of these rules
lives in the [Minecraft platform modules](../platform/minecraft/README.md).
