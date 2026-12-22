# Changelog

Changes to the MahjongCraft Minecraft mod, in English and Traditional Chinese. The rules for versions and for this
file are in [Versions and Compatibility](../../docs/contributing/versioning.md).

MahjongCraft Minecraft 模組的更新說明，以英文與繁體中文撰寫。

## Unreleased

### Breaking changes

- This version is a full rewrite. Worlds from 0.3.x are not carried over.
- The client and the server must run the same MahjongCraft version; a different version is refused when the
  player connects.

### Deprecated

### Added

- A MahjongCraft extension from a third-party add-on that cannot be loaded, for example because its file is
  incomplete or it is not compatible with the current MahjongCraft, is skipped with an error in the log; the game
  and the other extensions keep running.
- Mods that extend MahjongCraft can compile against published API files: `mahjong-minecraft-api` and one file per
  Minecraft version, such as `mahjong-minecraft-v1.21.1-api`.
- When a third-party extension fails during play, for example while describing table props, round information,
  win settlement details or a rule explanation, the game uses the default instead and writes the error to the
  log once.
- An extension can state which rules an AI strategy is for, and which strategy a rule uses by default. A room lists
  only the strategies for its rule. When the rule changes, an AI whose strategy is not for the new rule switches to
  the default strategy of that rule, and the players in the room are told in chat. When extensions name different
  default strategies for the same rule, that rule uses the built-in default strategy and a warning is written to
  the log once.

### 不相容改動

- 這個版本完全重寫，0.3.x 的世界不會沿用。
- 用戶端與伺服器必須使用相同的 MahjongCraft 版本，版本不同時連線會被拒絕。

### 已棄用

### 新增

- 第三方附加模組的 MahjongCraft 擴充如果無法載入（例如檔案不完整，或與目前的 MahjongCraft 不相容），會被跳過並寫入錯誤記錄，
  遊戲與其他擴充照常執行。
- 擴充 MahjongCraft 的模組可以使用發布的 API 檔案編譯：`mahjong-minecraft-api`，以及每個 Minecraft 版本各一份的檔案，
  例如 `mahjong-minecraft-v1.21.1-api`。
- 第三方擴充在遊戲中出錯時（例如描述桌面擺設、局況資訊、和牌結算明細或規則說明），遊戲改用預設內容，並在記錄中寫一次錯誤。
- 擴充可以標明 AI 策略適用哪些規則，也可以指定規則的預設策略。房間只列出適用目前規則的策略；換規則時，策略不適用新規則的 AI 會改用
  新規則的預設策略，並在聊天欄告訴房間裡的玩家。幾個擴充為同一條規則指定了不同的預設策略時，這條規則改用內建的預設策略，並在記錄中
  寫一次警告。
