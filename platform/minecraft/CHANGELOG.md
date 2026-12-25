# Changelog

Changes to the MahjongCraft Minecraft mod, in English and Traditional Chinese. The rules for versions and for this
file are in [Versions and Compatibility](../../docs/contributing/versioning.md).

MahjongCraft Minecraft 模組的更新說明，以英文與繁體中文撰寫。

## Unreleased

### Breaking changes

### Deprecated

### Added

- Guobiao mahjong (Mahjong Competition Rules) for four players, with all 82 fans, optional flower tiles that
  can be replaced automatically or by choice, its own handbook pages, voiced calls and achievements.
- Resource packs can replace the buttons and the background of screens, HUD panels and the panels shown at the table.
- Change the theme of the mod from the client settings, with a preview of screens, blocks, items, entities and scenes
  before applying it. The built-in Wooden Theme has wood and green felt screens and wooden tile backs.
- An optional built-in resource pack, Traditional Tile Faces, changes only the faces of the tiles and works with any
  theme.

### Fixed

- Tiles in the getting started guide and in replays now show their corner labels and the text of flower tiles.

### 不相容改動

### 已棄用

### 新增

- 四人國標麻將，包含全部 82 個番種、可選的花牌（可設定為自動補花或由玩家決定），以及專屬的規則手冊、動作語音與成就。
- 資源包可以替換介面的按鈕，以及介面、HUD 與牌桌上各種面板的背景。
- 可以在用戶端設定更換模組的主題，套用前能先預覽介面、方塊、物品、實體和場景。內建「木質主題」，包含木紋與綠絨布介面，
  以及木紋牌背。
- 內建可選用的「傳統牌面」資源包，只更換麻將牌的牌面，可以搭配任何主題使用。

### 修正

- 「如何開始」與回放場景裡的麻將牌，現在會顯示角落標示與花牌文字。

## 0.4.0 - 2026-12-24

### Breaking changes

- This version is a full rewrite. Worlds from 0.3.x are not carried over.
- The client and the server must run the same MahjongCraft version; a different version is refused when the
  player connects.

### Deprecated

### Added

- Rules: riichi mahjong for four or three players, Taiwanese 16-tile mahjong and Sichuan mahjong, each with its own
  settings.
- Minecraft 1.20.1 on Fabric and Forge, and Minecraft 1.21.1 on Fabric and NeoForge.
- Add AI players when there are not enough people, or play alone against them.
- Tiles, walls, discards and calls are laid out on the table, with animations, sounds and voiced calls. Other players
  can watch when the room allows it.
- Match history with step-by-step replays. Choose whose seat to watch from, and which hands, information and sounds
  the replay includes.
- A handbook in the game explains the basics of mahjong and each rule.
- Works with Jade and, on Forge and NeoForge, Touhou Little Maid. Jade shows information about tables, tiles, scoring
  sticks and mahjong bots. Maids find a table that waits for players, sit down and play.
- Other mods can add rules, AI players, tiles, tables and seats. The extension tutorial in the source repository
  starts from an empty project.
- English, Traditional Chinese, Simplified Chinese and Japanese.

### 不相容改動

- 這個版本完全重寫，0.3.x 的世界不會沿用。
- 用戶端與伺服器必須使用相同的 MahjongCraft 版本，版本不同時連線會被拒絕。

### 已棄用

### 新增

- 規則：四人與三人日本麻將、台灣十六張麻將、四川麻將，各有自己的設定。
- 支援 Minecraft 1.20.1 的 Fabric 與 Forge，以及 Minecraft 1.21.1 的 Fabric 與 NeoForge。
- 人數不夠時可以加入 AI 玩家，自己一個人也能玩。
- 牌、牌牆、捨牌與副露都擺在桌上，有動畫、音效與宣告語音。房間允許時，其他玩家可以旁觀。
- 對局歷史與逐步回放。可以選擇從哪個座位觀看，以及回放要顯示哪些手牌與資訊、播放哪些音效。
- 遊戲內的麻將手冊說明麻將基礎與每種規則。
- 可以搭配 Jade，以及 Forge 與 NeoForge 的車萬女僕（Touhou Little Maid）。Jade 會顯示麻將桌、麻將牌、點棒與麻將機器人的資訊；
  女僕會尋找等人的麻將桌，並坐下來打牌。
- 其他模組可以加入規則、AI 玩家、牌、桌子與座位。原始碼中的擴充教學從空專案開始說明。
- 提供英文、繁體中文、簡體中文與日文。
