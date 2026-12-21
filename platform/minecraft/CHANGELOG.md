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
- When a third-party extension fails during play, for example while describing table props, round information,
  win settlement details or a rule explanation, the game uses the default instead and writes the error to the
  log once.

### 不相容改動

- 這個版本完全重寫，0.3.x 的世界不會沿用。
- 用戶端與伺服器必須使用相同的 MahjongCraft 版本，版本不同時連線會被拒絕。

### 已棄用

### 新增

- 第三方附加模組的 MahjongCraft 擴充如果無法載入（例如檔案不完整，或與目前的 MahjongCraft 不相容），會被跳過並寫入錯誤記錄，
  遊戲與其他擴充照常執行。
- 第三方擴充在遊戲中出錯時（例如描述桌面擺設、局況資訊、和牌結算明細或規則說明），遊戲改用預設內容，並在記錄中寫一次錯誤。
