# Changelog

Changes to the MahjongCraft Minecraft mod, in English and Traditional Chinese. The rules for versions and for this
file are in [Versions and Compatibility](../../docs/contributing/versioning.md).

MahjongCraft Minecraft 模組的更新說明，以英文與繁體中文撰寫。

## Unreleased

### Breaking changes

- Back up your worlds before updating. Matches, rooms and replays of 0.4 keep working, but once 0.5.0 has saved a world,
  0.4 can no longer use mahjong in it. To go back, restore the backup.
- Extension API `TableTileLayoutProfile`: discards never lie in the block at the centre of the table anymore. A profile
  with scattered discards whose tilted or inset wall leaves no room elsewhere is rejected at registration. When a rule has
  no wall layout and only its room options leave too little room, the match does not start. Lower `wallYaw` or
  `wallInset`.
- Extension API: removed the settings without an effect, `MatchSettlementPresentationTemplate.scoreRgb`,
  `PresentationContainerStyle.dividerArgb` and `dividerWidth`, and `GameConfigEditorSpec.IntegerInput.unitTranslationKey`.
  Stop setting them.
- Extension API: removed `RuleCatalogueProvider.defaultRuleConfig()`. Delete the implementation. The rule catalogue now
  uses `GameConfigPresentationDefinition.defaultRuleConfig`, and a rule that registers a catalogue without that definition
  fails at startup.

### Deprecated

### Changed

- Room settings: switching to another rule and back keeps what you changed before applying.
- Room settings: when the changes cannot be applied, leaving the settings shows the reason on the screen.
- Replays: the free view and the players' views have separate settings for round info and player info. Resetting in one of
  them no longer resets these settings of the other.

### Fixed

- Room settings: after switching to another rule, the list of pending changes also shows the settings changed for the new
  rule and those that return to their defaults.
- Room settings: turning spectating off and on again keeps whether spectators see the hands.

### 不相容改動

- 更新前請先備份世界。0.4 的對局、房間與牌譜都能繼續使用，但世界由 0.5.0 保存過之後，就不能再用 0.4 遊玩其中的麻將。
  要換回 0.4 時，請還原備份。
- 擴充 API `TableTileLayoutProfile`：捨牌不再放進桌子中央的方塊。散放的牌河因為牌牆斜擺或內縮，在其他地方放不下牌的配置，
  登記時會被拒絕。沒有牌牆布局的規則因房間選項而放不下時，不能開局。請調低 `wallYaw` 或 `wallInset`。
- 擴充 API：移除沒有作用的設定：`MatchSettlementPresentationTemplate.scoreRgb`、`PresentationContainerStyle.dividerArgb` 與
  `dividerWidth`，以及 `GameConfigEditorSpec.IntegerInput.unitTranslationKey`。不再填寫即可。
- 擴充 API：移除 `RuleCatalogueProvider.defaultRuleConfig()`，請刪掉實作。規則說明改用
  `GameConfigPresentationDefinition.defaultRuleConfig`，登記了說明目錄卻沒有登記這個定義的規則會使啟動失敗。

### 已棄用

### 變更

- 房間設定：還沒套用前換成其他規則再換回來，會保留先前的修改。
- 房間設定：修改不能套用時離開設定，畫面會直接顯示原因。
- 牌譜回放：自由視角與玩家視角的本局資訊、玩家資訊各有一份顯示設定，在其中一種視角重設時，不再一併重設另一種。

### 修正

- 房間設定：換成其他規則後，尚未套用的變更也會列出新規則改過的設定，以及會恢復預設值的設定。
- 房間設定：關閉旁觀再開啟，會保留旁觀者能否看到手牌的設定。

## 0.4.1 - 2027-01-01

### Breaking changes

### Deprecated

- Extension API `TableTileLayoutProfile`: profiles with scattered discards whose tilted or inset wall leaves room only
  at the centre of the table, since 0.4.1. They still work and log a warning. Registration will reject them in 0.5.0 at
  the earliest. Lower `wallYaw` or `wallInset`.
- Extension API settings that never had any effect, since 0.4.1: `MatchSettlementPresentationTemplate.scoreRgb`,
  `PresentationContainerStyle.dividerArgb` and `dividerWidth`, and `GameConfigEditorSpec.IntegerInput.unitTranslationKey`.
  There is no replacement: stop setting them. They will be removed in 0.5.0 at the earliest.
- Extension API `RuleCatalogueProvider.defaultRuleConfig()`, since 0.4.1. Keep implementing it in 0.4.x with the same
  settings as `GameConfigPresentationDefinition.defaultRuleConfig`, which will replace it. Delete the implementation once
  it is removed, in 0.5.0 at the earliest. Kotlin warns about the implementation until then; suppress
  `OVERRIDE_DEPRECATION` there.

### Added

- Guobiao mahjong (Mahjong Competition Rules) for four players, with all 82 fans, optional flower tiles that
  can be replaced automatically or by choice, its own handbook pages, voiced calls and achievements.
- Hong Kong mahjong for four players, with 31 fans, a minimum of 3 fan to win and a limit of 10. Flower tiles, the
  minimum fan, who pays for a discard, how fast points grow with the fan, several winners on one tile, liability and
  dealer repeats can be changed in the room settings. It has its own handbook pages, voiced calls and achievements.
- A panel in the middle of the table shows every player's wind and score, the dealer, whose turn it is and the current
  round. Right-click it to switch between this text and the tiles or items lying there. Replays show it too, and it can
  be turned off in the client settings.
- Extension API `WinDetailAchievementResolver`: awards achievements for a completed match and for the entries of a win.
- Extension API `SingleQuantityDetailTextFormatter`: the text of a win detail with a single quantity, such as the total
  fan. Other content uses the fallback formatter.
- Extension API `RoundInfoLineProvider.buildTableLines`: shorter text for that panel. By default it shows the same lines
  as the round info.
- Extension API `MinecraftMatchAbortReasonIds.ABORTED_BY_ADMINISTRATOR`: the reason of a match that a server administrator
  aborted by command.
- Extension API `MahjongTables.interact` with the hit position, so that a custom table of the same height
  supports clicking the panel.
- Resource packs can replace the buttons and the background of screens, HUD panels and the panels shown at the table.
- Change the theme of the mod from the client settings, with a preview of screens, blocks, items, entities and scenes
  before applying it. The built-in Wooden Theme has wood and green felt screens and wooden tile backs.
- Mouse Mode: press `'` during a match to look down at the table and play with the cursor. Click a tile to discard it,
  drag tiles to arrange your hand, and use the buttons above the hand for calls and wins. The Settings button in the
  top right corner changes the camera and what is shown, and lets you move the information on the screen.
- Mouse Mode also lets you watch nearby matches from any angle. If the room shows hands to spectators, you can lay every
  hand flat, see what each player waits for, and see which tiles would deal in, marked in red. Players in the match never
  receive this information.
- A sound plays when you have a choice to make, such as a call or a win. It can be turned off in the client
  settings and replaced by a resource pack.
- Resource packs can replace the sounds of the settlement panels and the win showcases without changing the same sounds
  in the rest of the game.
- An optional built-in resource pack, Traditional Tile Faces, changes only the faces of the tiles and works with any
  theme.
- `/mahjongcraft game decide` answers the choices a rule asks for, such as the void suit, the tiles to exchange or a win
  with flower tiles. `/mahjongcraft game hand` lists the current choice.
- `/mahjongcraft room allow` lets the host allow removed players to rejoin the room.
- Room invitations: the host can click any vacant seat of the room screen to invite one of the online players. The
  invited player gets a chat message with a button to join, valid for 2 minutes.
  `/mahjongcraft room invite` does the same. Inviting a removed player also lets them rejoin. Players can stop receiving
  invitations in the client settings.
- Server setting `teleport-to-table`: accepting an invitation from far away moves the player beside the table. It is off
  by default, so players walk to the table and join there.
- `/mahjongcraft room config` can now change the rule, the variant and every setting of the room, and reset them, without
  opening the settings screen.
- `/mahjongcraft table list` and `/mahjongcraft table abort` let server administrators list the running matches and
  abort one, also from the console and for tables that are not loaded.
- Change the server settings in the game: the handbook has a Server Settings entry for players with permission level 2 and
  for the owner of a single-player world. `/mahjongcraft_client server_config screen` opens it too, and
  `/mahjongcraft config set` changes a setting by command, also from the console. Comments in the settings file are kept,
  and changes that delete match history ask for confirmation.
- `/mahjongcraft_client theme` and `/mahjongcraft_client hud_layout` change the theme and open the theme screen and the
  HUD layout editor. The `label` and `hand_sort` commands accept `on` and `off` besides `toggle`.
- `/mahjongcraft_client config set` changes a client setting without opening the settings screen, and
  `/mahjongcraft_client mouse_mode` enters or leaves Mouse Mode.
- [Commands](https://github.com/doublemoon1119/MahjongCraft/blob/main/platform/minecraft/commands.md) lists every command.
- Riichi mahjong: Liability Payment can be turned off in the room settings, for four and three players.
- Match data: the new Match Data entry in the handbook shows your average rank, win rate, deal-in rate, how often you
  finished at each rank, your last 10 ranks and more, such as the riichi rate. `/mahjongcraft_client statistics screen`
  and a key opens it too. Each rule is counted separately. You can limit it to the last 100 matches or to matches with
  other players. Matches still in the history are added once; from then on clearing the history does not change it.
- Nine advancements for reaching a number of matches, wins, self-draw wins or first places in any rule, wins with riichi,
  ippatsu or a yakuman in riichi mahjong, and Full Flush wins in Taiwan and Sichuan mahjong. The rule-specific ones use
  match data, so they are granted after the match ends and also count matches added from the history.
- For mod developers: `MahjongCraftEvents.PLAYER_STATISTICS_UPDATED` reports updated match data,
  and `PlayerStatisticsQueries` reads it. It also lists the players with match data and whether other players may see it.
  See [Game Event Hooks](https://github.com/doublemoon1119/MahjongCraft/blob/main/docs/contributing/event-hooks.md#match-data).
- Extension API `MinecraftMahjongExtension.registerPlayerStatisticsItemDisplays`: the names of the match data items of a
  rule, how its win patterns and largest win are shown, and the advancement tab whose goals become badges.
- For data packs: the advancement trigger `mahjongcraft:player_statistics` checks match data, such as matches, first
  places, deal-ins and wins with a certain yaku. [Data Packs](https://github.com/doublemoon1119/MahjongCraft/blob/main/platform/minecraft/data-packs.md)
  explains it and `mahjongcraft:mahjong_achievement`, and lists the IDs.
- Match data also shows the largest win of your last 10 matches with its tiles, and how often you achieved each yaku,
  tai pattern or fan.
- Match data shows your challenge and goal advancements of the selected rule as badges below your name. Click a badge on
  your own screen to pin it to the front; other players see the same order.
- Sharing match data: a button posts your match data in the chat for everyone to open. It is private by default; a share
  of private data works for 10 minutes or until you stop sharing. You can also make it public, and search for the match
  data of other players, including offline ones. Server administrators may see private data.
- Server settings: `[statistics]` turns match data, viewing it and sharing it on or off, and sets the default visibility,
  the time between shares and how long a share works.
- Replays: tiles discarded right after being drawn look darker in the discards. This can be turned off in the
  visibility settings of the replay. It also works for matches saved earlier.
- Replays show what each player waits for, with how many are left and states such as furiten, and mark the tiles in hand
  that would deal in in red. Each can be turned off in the visibility settings of the replay. Replays saved by 0.4.0 show
  only the tiles each player waits for, and nothing for players who chose a void suit in Sichuan mahjong.
- Replays: the faces of transparent tiles in standing hands are also shown on the table in front of them, except for the
  hand you are looking from. These and the wall can be hidden in the visibility settings of the replay. Face-up tiles in
  the wall stay on the table.

### Changed

- By default the records of the last 3000 matches are kept with no age limit, instead of 100 matches for 90 days. The
  limit of 256 MiB on disk stays. Existing config files keep their values, so older records are still removed there. To
  use the new values, set `max-matches = 3000` and `retention-days = 0` under `[history]`, in
  `config/mahjongcraft/server.toml` on a server or `serverconfig/mahjongcraft.toml` in the save of a single-player
  world.
- On Forge and NeoForge, the portrait of a maid from Touhou Little Maid shows her head instead of the whole body.
- Discards in riichi and Sichuan mahjong now go to the corner on the player's right after three rows, in rows of three,
  and stack from the first discard once that corner is full. Placed discards no longer move when the wall runs out.
  Extension rules with discards in rows follow the same layout. When their tilted or inset wall leaves no room for the
  corner, discards stack after three rows.
- Tiles and items in the middle of the table are placed in centred rows of three instead of one long row.
- Categories without any setting no longer appear in the room settings.
- Scattered discards in Taiwanese mahjong keep the centre of the table free and use the area around it last. Replays of
  earlier matches show discards at their new positions.
- Sichuan mahjong: Golden Single Wait replaces Single Wait on the Last Tile. It adds a fan when all four sets are
  melds and only one tile is left waiting for the pair, whether or not it is the last tile.
- Sichuan mahjong: Kan Transfer now moves the payments of every consecutive kan before the discard, not only the
  last one.
- Sichuan mahjong: at an exhaustive draw, a flower pig also pays the players who have already won.
- Sichuan mahjong: in blood battle and blood flow, the won tile moves in front of the winner after the win effects.
  In blood battle the winner's hand is put face down after that, in the order it was shown. When several players win on one tile, it goes to the first of them after the player it was taken from.
- When a kan is robbed, the tile stays in the kan while the win effects play instead of going back to the hand first.
- Sichuan mahjong: exchanged tiles now circle the centre of the table inside the wall, and fly to and from the hand in
  full view.
- Sichuan mahjong: blood flow no longer plays the big hand showcase, which would reveal a hand that is still in play.
- Sichuan mahjong: in blood battle and blood flow, the hand analysis is no longer shown for the rest of the round after
  you win.
- Replays: watching from a player's seat now looks and works like spectating in Mouse Mode. The table fills the view and
  that player's hand is shown large in front of you. The round info and every player's info are shown on the screen, and
  can be hidden in the visibility settings. Drag with the right mouse button to turn the camera, scroll to zoom,
  and hold Ctrl while scrolling to change the angle. Choose the seat again to straighten the view, or click another
  player's info panel to watch from there. The free view is unchanged.
- A drawn tile that is sorted to the right end of your hand now slides into place instead of lifting over nothing.
- The Game Panels, Appearance & Feedback and Mouse Mode tabs of the client settings group their options under headings.

### Fixed

- Riichi, Taiwanese and Sichuan mahjong: the wall is now opened in front of the right player. The dice total is counted
  counter-clockwise from the dealer, so for example 2 opens the wall of the player on the dealer's right. It was counted
  the other way round.
- The commands for discarding, special actions, calls, the table to join, automatic controls, and for removing or changing
  computer players now only suggest what matches the text you typed.
- Texts that do not fit are cut with the same mark everywhere, and score changes always use the same minus sign.
- When an add-on's code throws a cancellation while the game calls it, for example to draw a portrait or place a computer
  player, only that call fails. It no longer stops the work around it.
- `/mahjongcraft_client config show` now lists every client setting, grouped by category.
- Tiles in the getting started guide and in replays now show their corner labels and the text of flower tiles.
- Sichuan mahjong: robbing a kan no longer aborts the match when the round goes on. When two or more players rob
  the kan at the first win of a round, the robbed player deals next.
- Riichi mahjong: Chanta no longer adds to Honroutou, and it counts when only the pair is an honor.
- Riichi mahjong: Ittsuu needs the sequences 123, 456 and 789, not only one tile of each number.
- Riichi mahjong: four identical sequences count as Ryanpeikou.
- Riichi mahjong: Shousangen is no longer listed beside a yakuman.
- Sichuan mahjong: in blood battle, your winning hand no longer loses its order for a moment before it is laid down.
- The big hand showcase picks up the winner's tiles in the order they were laid down.
- Taiwanese mahjong: a flower drawn as the last tile is now shown in the flower area before the round ends in a draw.
- Replays: when a self-drawn win keeps the hand hidden, as in blood flow, the won tile now lies down before the win
  effects, as it does at the table.
- Replays: the hands are now shown or put face down when a round ends in an abortive draw, as they are at the table.
  Matches saved earlier keep the hands standing.
- Replays: tiles received in an exchange, and flower replacements drawn before play starts, now join the right end of
  the hand first and are sorted in afterwards, as they are at the table.
- A hand you arranged yourself now ends up in the same order for you and for everyone else after it is laid open.
- When the table is laid out again after loading a save, a hand that was already laid open for a win keeps its order.
- An action or choice is no longer refused as if the table were busy at the moment a tile animation that should not
  hold up play ends, for example while other players lay down their exchange tiles.
- The score ranking no longer suggests looking at a player for details when only one player has any. The line between the
  ranking and the details no longer disappears behind the background.
- The game no longer crashes when the area around a table with AI robots is unloaded while a player can still see them.
- Replays: the info panels show the portraits the AI players had in that match instead of a question mark.
- Client settings are now saved even when another program has the settings file open for a moment. On Windows this
  could make saving fail.
- The HUD layout editor now shows why applying a layout failed, also after choosing to apply when leaving. A saved
  layout no longer counts as unsaved when the automatic sorting preference could not be sent to the server, and a
  discarded layout is no longer saved later.
- Client settings: a value the mod cannot read no longer makes the next change overwrite the other settings in the file.
  The screen asks you to correct `client.toml` instead. Choosing to apply when leaving the screen also no longer
  overwrites automatic controls that changed in the meantime.
- Applying a layout in the HUD layout editor no longer saves the other client settings you had not applied yet.
- The preview of client setting changes shows small layout changes with decimals, so the two values are no longer equal.
- Room settings: the + and − buttons now continue from the number you typed, a rejected number stays visible in red, and
  long numbers are no longer cut to a different one.
- Room settings: leaving with changes that cannot be applied now asks first instead of discarding them.
- Room settings: changing the thinking time from only a base time to only a reserve time, or the other way round, is no
  longer refused.

### 不相容改動

### 已棄用

- 擴充 API `TableTileLayoutProfile`：散放的牌河因為牌牆斜擺或內縮，只剩桌子中央放得下牌的配置，從 0.4.1 起棄用。
  這些配置仍可使用，但會記錄警告。最早從 0.5.0 起拒絕登記。請調低 `wallYaw` 或 `wallInset`。
- 擴充 API 中一直沒有作用的設定，從 0.4.1 起棄用：`MatchSettlementPresentationTemplate.scoreRgb`、
  `PresentationContainerStyle.dividerArgb` 與 `dividerWidth`，以及 `GameConfigEditorSpec.IntegerInput.unitTranslationKey`。
  沒有替代的設定，不再填寫即可。最早在 0.5.0 移除。
- 擴充 API `RuleCatalogueProvider.defaultRuleConfig()`，從 0.4.1 起棄用。0.4.x 仍要實作，並填入與
  `GameConfigPresentationDefinition.defaultRuleConfig` 相同的設定，之後會由後者取代。最早在 0.5.0 移除，屆時再刪掉實作。
  在那之前 Kotlin 會對實作發出警告，請在該處抑制 `OVERRIDE_DEPRECATION`。

### 新增

- 四人國標麻將，包含全部 82 個番種、可選的花牌（可設定為自動補花或由玩家決定），以及專屬的規則手冊、動作語音與成就。
- 四人香港麻將，包含 31 個番種，3 番起糊、10 番封頂。花牌、起糊番數、出銃付法、番數倍率、一炮多響、包牌與連莊
  都可以在房間設定調整，並有專屬的規則手冊、動作語音與成就。
- 桌子中央新增局況面板，顯示各家的風位與分數、莊家、輪到誰，以及目前的局數。對面板按右鍵，可以在文字與放在桌子中央的牌或物件之間切換。
  牌譜回放也會顯示，並可在用戶端設定關閉。
- 擴充 API `WinDetailAchievementResolver`：依打完一場與和牌的各個項目發出成就。
- 擴充 API `SingleQuantityDetailTextFormatter`：和牌詳情只有一個數量時的文字，例如總番數，其他內容交給備用的格式器。
- 擴充 API `RoundInfoLineProvider.buildTableLines`：提供這個面板用的較短文字，預設與本局資訊相同。
- 擴充 API `MinecraftMatchAbortReasonIds.ABORTED_BY_ADMINISTRATOR`：伺服器管理員以指令中止對局時的原因。
- 擴充 API `MahjongTables.interact` 可傳入點擊位置，讓桌面高度相同的自訂桌子也能點擊面板。
- 資源包可以替換介面的按鈕，以及介面、HUD 與牌桌上各種面板的背景。
- 可以在用戶端設定更換模組的主題，套用前能先預覽介面、方塊、物品、實體和場景。內建「木質主題」，包含木紋與綠絨布介面，
  以及木紋牌背。
- 滑鼠模式：對局中按 `'` 從上方俯視牌桌，用游標打牌。點手牌打出，拖曳可以自己排列，吃碰槓與和牌使用手牌上方的按鈕。
  右上角的「設定」可以調整鏡頭與顯示的內容，也可以移動畫面上的資訊。
- 滑鼠模式也可以用來旁觀附近的對局，從任何角度觀看。房間允許旁觀者看手牌時，可以攤開各家的手牌、
  看到各家聽哪些牌，會放銃的牌以紅色標示。對局中的玩家不會收到這些資訊。
- 可以吃、碰、槓或胡牌等，需要自己選擇時播放提示音。可以在用戶端設定關閉，也可以用資源包替換。
- 資源包可以單獨替換結算面板與大牌演出的音效，不影響遊戲中其他地方的同一個音效。
- 內建可選用的「傳統牌面」資源包，只更換麻將牌的牌面，可以搭配任何主題使用。
- `/mahjongcraft game decide` 可以回答規則要求的選擇，例如定缺、換三張要交出的牌或花牌胡牌；`/mahjongcraft game hand`
  會列出目前的選擇。
- `/mahjongcraft room allow` 讓房主允許被移出的玩家重新加入房間。
- 房間邀請：房主可以點擊房間畫面的空位，邀請線上玩家。被邀請的玩家會在聊天欄收到訊息，
  2 分鐘內點擊按鈕就能加入。`/mahjongcraft room invite` 的效果相同。邀請被移出的玩家時，也會允許對方重新加入。
  不想收到邀請時可以在用戶端設定關閉。
- 伺服器設定 `teleport-to-table`：在遠處接受邀請時，把玩家移到牌桌旁。預設關閉，玩家要走到桌邊加入。
- `/mahjongcraft room config` 現在可以更換規則與玩法、修改房間的每一項設定並重設為預設值，不必開啟設定畫面。
- `/mahjongcraft table list` 與 `/mahjongcraft table abort` 讓伺服器管理員列出進行中的對局並中止其中一場，主控台也能使用，
  牌桌所在的區塊不必載入。
- 在遊戲內調整伺服器設定：權限等級 2 的玩家與單人世界的擁有者，可以從麻將手冊的「伺服器設定」開啟畫面，也可以用
  `/mahjongcraft_client server_config screen` 開啟；`/mahjongcraft config set` 以指令修改設定，主控台也能使用。
  設定檔中的註解會保留，會刪除對局歷史的修改需要再次確認。
- `/mahjongcraft_client theme` 與 `/mahjongcraft_client hud_layout` 可以更換主題、開啟主題畫面與 HUD 位置編輯器。
  `label` 與 `hand_sort` 指令除了 `toggle`，也能用 `on` 與 `off`。
- `/mahjongcraft_client config set` 可以直接修改用戶端設定，不必開啟設定畫面；`/mahjongcraft_client mouse_mode`
  可以進入或離開滑鼠模式。
- [指令說明](https://github.com/doublemoon1119/MahjongCraft/blob/main/platform/minecraft/commands.md)（英文）列出所有指令。
- 日本麻將：四人與三人的房間設定都可以關閉包牌。
- 對局數據：麻將手冊新增「對局數據」，顯示平均順位、和牌率、放銃率、各名次的比例、最近 10 場的名次，以及立直率等規則的項目。
  也可以用 `/mahjongcraft_client statistics screen` 或按鍵開啟。各規則分開計算，可以只看最近 100 場或有其他玩家的對局。
  還留在對局歷史中的對局會自動加入一次，之後清除對局歷史不影響對局數據。
- 新增九個累計進度：不分規則的對局、和牌、自摸與第一名次數，日麻以立直、一發或役滿和牌的次數，以及台麻與川麻的清一色次數。
  各規則專屬的進度依對局數據判定，在對局結束後取得，由對局歷史加入的對局也計算在內。
- 給模組開發者：`MahjongCraftEvents.PLAYER_STATISTICS_UPDATED` 通知對局數據更新，`PlayerStatisticsQueries` 可以查詢，也能列出有對局數據的玩家與是否公開。
  詳見[遊戲事件說明](https://github.com/doublemoon1119/MahjongCraft/blob/main/docs/contributing/event-hooks.md#match-data)（英文）。
- 擴充 API `MinecraftMahjongExtension.registerPlayerStatisticsItemDisplays`：登記規則的對局數據項目名稱、役種與最大和牌的顯示方式，
  以及達成後顯示為徽章的進度分頁。
- 給資料包作者：進度觸發條件 `mahjongcraft:player_statistics` 可以依對局數據判定，例如對局數、第一名次數、放銃局數，
  以及某個役種的和牌次數。[資料包說明](https://github.com/doublemoon1119/MahjongCraft/blob/main/platform/minecraft/data-packs.md)（英文）
  說明它與 `mahjongcraft:mahjong_achievement` 的用法，並列出所有 ID。
- 對局數據也會列出最近 10 場中最大的一次和牌與它的牌，以及各個役種、台型或番種達成過幾次。
- 對局數據在名稱下方以徽章顯示目前規則的挑戰與目標類進度。在自己的畫面點擊徽章可以釘選到最前面，其他玩家看到的順序也相同。
- 分享對局數據：按下「分享」會在聊天室送出訊息，所有玩家都能點開查看。對局數據預設只有自己看得到，這時分享在 10 分鐘內有效，
  也可以提前停止。可以改成公開，也可以搜尋其他玩家的對局數據，包括離線的玩家。伺服器管理員可能看得到未公開的對局數據。
- 伺服器設定：`[statistics]` 可以開關對局數據、查看與分享，並設定預設的公開範圍、分享的間隔與有效時間。
- 牌譜回放：摸進後直接打出的牌在牌河中會變暗，以前保存的牌譜也適用。可以在回放的可見性設定關閉。
- 牌譜回放：列出各家聽哪些牌、剩餘張數與振聽等狀態，手牌中會放銃的牌以紅色標示，可以在回放的可見性設定各自關閉。
  0.4.0 的牌譜只列出各家聽的牌，川麻選了定缺的玩家不列出。
- 牌譜回放：立著的手牌中，透明牌的牌面也會顯示在前方的桌面上，正在看的那一家除外。回放的可見性設定可以隱藏
  這些牌面與牌牆，牌牆中翻開的牌仍留在桌上。

### 變更

- 預設保留最近 3000 場牌譜，不限天數；原本是 100 場、90 天。磁碟用量上限維持 256 MiB。已有的設定檔維持原本的數值，舊牌譜仍會
  照舊被清理。要改用新的預設值，請在 `[history]` 將 `max-matches` 改為 `3000`、`retention-days` 改為 `0`。伺服器的設定檔是
  `config/mahjongcraft/server.toml`，單人世界的在存檔資料夾的 `serverconfig/mahjongcraft.toml`。
- Forge 與 NeoForge：車萬女僕的女僕頭像改為只顯示頭部，不再是縮小的全身。
- 日麻與四川麻將的牌河超過三排後，改放到玩家右手邊的角落，每排三張，角落放滿後從第一張的位置往上疊。
  牌牆摸完時，已經打出的牌不再移動位置。牌河整齊排列的擴充規則也採用這個擺法。牌牆斜擺或內縮得讓角落放不下時，
  放滿三排後直接往上疊。
- 放在桌子中央的牌與物件改成每排三個並置中，不再排成一長排。
- 房間設定不再顯示沒有任何設定的分類。
- 台灣麻將散放的捨牌會避開桌子正中央，周圍一圈也留到最後才放。以前的牌譜回放時，捨牌會顯示在新的位置。
- 四川麻將：金鉤釣取代海底單吊。四組都已經碰或槓出、手上只剩一張牌單吊將時加一番，不必是最後一張牌。
- 四川麻將：呼叫轉移會轉出打牌前每個連續槓的槓錢，不再只轉最後一次槓。
- 四川麻將：流局查花豬時，花豬也要付給已經和牌的玩家。
- 四川麻將：血戰到底與血流成河在和牌特效播完後，會把和下的牌移到贏家面前，血戰到底的贏家手牌在這之後才照攤開的順序蓋起來。多人和同一張牌時，放在從被和的玩家下家起算的第一位贏家面前。
- 搶槓時，被搶的牌在和牌特效播放期間留在槓的副露，不再先收回手牌。
- 四川麻將：換三張的牌改成在牌牆內側繞著桌子中央移動，進出手牌時也看得到整段飛行。
- 四川麻將：血流成河不再播放大牌演出，以免洩露贏家還在用的手牌。
- 四川麻將：血戰到底與血流成河中，自己和牌後到這一局結束前不再顯示手牌分析。
- 牌譜回放：從某一家的視角觀看時，畫面與操作改成和滑鼠模式的旁觀相同。牌桌填滿畫面，那一家的手牌放大顯示在前方。
  本局資訊與各家資訊固定在畫面上，可以在可見性設定隱藏。
  按住右鍵拖曳可以轉動鏡頭，滾輪可以拉近拉遠，按住 Ctrl 滾動可以改變俯視的角度。再選一次那一家就會轉正，
  點另一家的玩家資訊面板可以改看那一家。自由視角維持不變。
- 摸到的牌理牌後仍在自己手牌最右邊時，改成直接平移，不再抬起來。
- 客戶端設定的遊戲面板、外觀與提示、滑鼠模式分頁，選項依用途分段並加上標題。

### 修正

- 日本、台灣與四川麻將：開門的牌牆現在是正確玩家面前的那一面。骰子總點數從莊家逆時針數，例如 2 點開下家（莊家右手邊）的牌牆，
  先前數成相反的方向。
- 打牌、特殊動作、選牌、加入牌桌、自動操作，以及移出或更換電腦玩家的指令，補全時只列出符合已輸入文字的項目。
- 放不下的文字在各個畫面都用相同的省略號，分數增減也都用相同的減號。
- 遊戲呼叫附屬模組的程式時，例如繪製頭像或安排電腦玩家入座，如果對方丟出「取消」，現在只有那一次呼叫失敗，不會中斷其餘的工作。
- `/mahjongcraft_client config show` 現在會依分類列出所有用戶端設定。
- 「如何開始」與回放場景裡的麻將牌，現在會顯示角落標示與花牌文字。
- 四川麻將：搶槓和牌後本局繼續時，對局不再中止。一局的第一次和牌就有兩人以上搶槓時，下一局由被搶的玩家坐莊。
- 日本麻將：混老頭不再另外加計混全帶么九；只有雀頭是字牌時也算混全帶么九。
- 日本麻將：一氣通貫要有 123、456、789 三個順子，不再只看九種數字是否都有。
- 日本麻將：四個相同的順子算二杯口。
- 日本麻將：役滿不再同時列出小三元。
- 四川麻將：血戰到底和牌時，自己的手牌不會在攤開前短暫打亂順序。
- 大牌演出開始時，贏家的手牌會維持攤開的順序，不會突然打亂。
- 台灣麻將：最後一張摸到花牌時，會先把花牌亮到花牌區，再流局。
- 牌譜回放：自摸但不攤手牌時（例如血流成河），和牌張會先倒下再播放和牌特效，與對局中相同。
- 牌譜回放：途中流局時，各家手牌會照對局中的方式公開或蓋起來。先前保存的牌譜仍維持手牌立著。
- 牌譜回放：換牌收到的牌與開打前補花補到的牌，會先接在手牌最右邊，再理進手牌，與對局中相同。
- 自己調整過順序的手牌攤開後，自己與其他人看到的順序會一致。
- 讀取存檔後需要重新擺放牌桌時，和牌時攤開過的手牌會維持原本的順序。
- 不該擋住遊戲的牌動畫（例如其他玩家放下換三張的牌）結束的瞬間，動作或選擇不會再被當成牌桌忙碌而拒絕。
- 分數排行只有一位玩家有明細時，不再提示可以查看其他玩家的明細。排行與明細之間的分隔線也不再被背景蓋住。
- 有 AI 機器人的牌桌所在區域卸載時，如果還有玩家看得到機器人，遊戲不會再當掉。
- 牌譜回放：各家資訊中的 AI 頭像改為顯示那一場對局的外觀，不再是問號。
- 其他程式短暫開著設定檔時，仍能保存客戶端設定。先前在 Windows 上可能因此保存失敗。
- HUD 編輯畫面會顯示套用失敗的實際原因，離開時選擇套用也一樣。自動理牌偏好無法同步至伺服器時，已保存的配置不再算成未保存，放棄的配置也不會在之後被存下來。
- 用戶端設定：檔案裡有模組讀不懂的值時，下一次修改不再覆蓋檔案裡的其他設定，而是提示先修正 `client.toml`。
  離開畫面時選擇套用，也不再覆蓋這段期間已經改變的自動操作。
- 在 HUD 編輯畫面套用配置時，不再一併保存還沒套用的其他用戶端設定。
- 用戶端設定的變更預覽會以小數顯示很小的配置變化，不再出現前後數值相同的情況。
- 房間設定：加減按鈕改為從輸入的數字繼續計算，不能使用的數字會以紅字留在畫面上，很長的數字也不再被截成另一個數字。
- 房間設定：有不能套用的變更時離開會先詢問，不再直接放棄。
- 房間設定：思考時間從只有基本時間改成只有保留時間，或反過來時，不再被拒絕。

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
