package com.doublemoon1119.mahjongcraft.platform.minecraft.config

/** Client Config Screen 使用的集中式翻譯鍵。 */
object MinecraftClientConfigScreenKeys {
    /** 畫面標題。 */
    const val TITLE: String = "mahjongcraft.client_config.title"

    /** 自動操作分類。 */
    const val CATEGORY_AUTOMATIC: String = "mahjongcraft.client_config.category.automatic"

    /** 本局控制與永久偏好的分隔說明。 */
    const val AUTOMATIC_ROUND_ONLY: String = "mahjongcraft.client_config.automatic.round_only"

    /** 不在對局時的說明。 */
    const val AUTOMATIC_UNAVAILABLE: String = "mahjongcraft.client_config.automatic.unavailable"

    /** 目前規則未提供本局控制時的說明。 */
    const val AUTOMATIC_EMPTY: String = "mahjongcraft.client_config.automatic.empty"

    /** 等待伺服器確認。 */
    const val AUTOMATIC_PENDING: String = "mahjongcraft.client_config.automatic.pending"

    /** 本局控制草稿因權威狀態更新而過期。 */
    const val AUTOMATIC_STALE: String = "mahjongcraft.client_config.automatic.stale"

    /** 等不到伺服器確認，正在重新同步。 */
    const val AUTOMATIC_RESYNCING: String = "mahjongcraft.client_config.automatic.resyncing"

    /** 重新同步確認更新沒有生效，可以再套用一次。 */
    const val AUTOMATIC_NOT_APPLIED: String = "mahjongcraft.client_config.automatic.not_applied"

    /** 無法確認更新是否生效，需要復原載入最新狀態。 */
    const val AUTOMATIC_UNCONFIRMED: String = "mahjongcraft.client_config.automatic.unconfirmed"

    /** HUD 類別。 */
    const val CATEGORY_HUD: String = "mahjongcraft.client_config.category.hud"

    /** 遊戲面板類別。 */
    const val CATEGORY_GAME_PANELS: String = "mahjongcraft.client_config.category.game_panels"

    /** 外觀與提示類別。 */
    const val CATEGORY_VISUAL_FEEDBACK: String = "mahjongcraft.client_config.category.visual_feedback"

    /** 指令列出設定時，平常的 HUD 位置分類。 */
    const val SECTION_HUD_POSITIONS: String = "mahjongcraft.client_config.section.hud_positions"

    /** 指令列出設定時，滑鼠模式的 HUD 位置分類。 */
    const val SECTION_MOUSE_MODE_HUD_POSITIONS: String = "mahjongcraft.client_config.section.mouse_mode_hud_positions"

    /** 開啟客戶端設定的快捷鍵。 */
    const val OPEN_CLIENT_CONFIG_KEY: String = "key.mahjongcraft.open_client_config"

    /** 開啟對局歷史的快捷鍵。 */
    const val OPEN_HISTORY_KEY: String = "key.mahjongcraft.open_history"

    /** 開啟規則一覽的快捷鍵。 */
    const val OPEN_RULE_CATALOGUE_KEY: String = "key.mahjongcraft.open_rule_catalogue"

    /** 自動整理手牌欄位。 */
    const val AUTO_SORT_HAND: String = "mahjongcraft.client_config.auto_sort_hand"

    /** 自動整理手牌說明。 */
    const val AUTO_SORT_HAND_DESCRIPTION: String = "mahjongcraft.client_config.auto_sort_hand.description"

    /** 牌面輔助標籤欄位。 */
    const val TILE_LABELS: String = "mahjongcraft.client_config.tile_labels"

    /** 接收房間邀請的設定名稱。 */
    const val ACCEPT_ROOM_INVITATIONS: String = "mahjongcraft.client_config.accept_room_invitations"

    /** 接收房間邀請的設定說明。 */
    const val ACCEPT_ROOM_INVITATIONS_DESCRIPTION: String = "mahjongcraft.client_config.accept_room_invitations.description"

    /** 牌面輔助標籤說明。 */
    const val TILE_LABELS_DESCRIPTION: String = "mahjongcraft.client_config.tile_labels.description"

    /** 顯示開關：局況資訊。 */
    const val PRESENTATION_ROUND_INFO: String = "mahjongcraft.client_config.presentation.round_info"

    /** 顯示開關說明：局況資訊。 */
    const val PRESENTATION_ROUND_INFO_DESCRIPTION: String = "mahjongcraft.client_config.presentation.round_info.description"

    /** 顯示開關：桌面局況面板。 */
    const val PRESENTATION_TABLE_STATUS: String = "mahjongcraft.client_config.presentation.table_status"

    /** 顯示開關說明：桌面局況面板。 */
    const val PRESENTATION_TABLE_STATUS_DESCRIPTION: String = "mahjongcraft.client_config.presentation.table_status.description"

    /** 顯示開關：玩家資訊。 */
    const val PRESENTATION_PLAYER_INFO: String = "mahjongcraft.client_config.presentation.player_info"

    /** 顯示開關說明：玩家資訊。 */
    const val PRESENTATION_PLAYER_INFO_DESCRIPTION: String = "mahjongcraft.client_config.presentation.player_info.description"

    /** 顯示開關：大廳資訊。 */
    const val PRESENTATION_LOBBY_INFO: String = "mahjongcraft.client_config.presentation.lobby_info"

    /** 顯示開關說明：大廳資訊。 */
    const val PRESENTATION_LOBBY_INFO_DESCRIPTION: String = "mahjongcraft.client_config.presentation.lobby_info.description"

    /** 顯示開關：骰子結果。 */
    const val PRESENTATION_DICE_RESULT: String = "mahjongcraft.client_config.presentation.dice_result"

    /** 顯示開關說明：骰子結果。 */
    const val PRESENTATION_DICE_RESULT_DESCRIPTION: String = "mahjongcraft.client_config.presentation.dice_result.description"

    /** 顯示開關：精簡提示。 */
    const val PRESENTATION_COMPACT_PROMPT: String = "mahjongcraft.client_config.presentation.compact_prompt"

    /** 顯示開關說明：精簡提示。 */
    const val PRESENTATION_COMPACT_PROMPT_DESCRIPTION: String = "mahjongcraft.client_config.presentation.compact_prompt.description"

    /** 顯示開關：捨牌分析。 */
    const val PRESENTATION_DISCARD_ANALYSIS: String = "mahjongcraft.client_config.presentation.discard_analysis"

    /** 顯示開關說明：捨牌分析。 */
    const val PRESENTATION_DISCARD_ANALYSIS_DESCRIPTION: String = "mahjongcraft.client_config.presentation.discard_analysis.description"

    /** 顯示開關：自動操作狀態。 */
    const val PRESENTATION_AUTOMATIC_CONTROL_STATUS: String = "mahjongcraft.client_config.presentation.automatic_control_status"

    /** 顯示開關說明：自動操作狀態。 */
    const val PRESENTATION_AUTOMATIC_CONTROL_STATUS_DESCRIPTION: String = "mahjongcraft.client_config.presentation.automatic_control_status.description"

    /** 顯示開關：選項提示音。 */
    const val PRESENTATION_CHOICE_SOUND: String = "mahjongcraft.client_config.presentation.choice_sound"

    /** 顯示開關說明：選項提示音。 */
    const val PRESENTATION_CHOICE_SOUND_DESCRIPTION: String = "mahjongcraft.client_config.presentation.choice_sound.description"

    /** 顯示開關：和牌結算。 */
    const val PRESENTATION_WIN_SETTLEMENT: String = "mahjongcraft.client_config.presentation.win_settlement"

    /** 顯示開關說明：和牌結算。 */
    const val PRESENTATION_WIN_SETTLEMENT_DESCRIPTION: String = "mahjongcraft.client_config.presentation.win_settlement.description"

    /** 顯示開關：流局結算。 */
    const val PRESENTATION_DRAW_SETTLEMENT: String = "mahjongcraft.client_config.presentation.draw_settlement"

    /** 顯示開關說明：流局結算。 */
    const val PRESENTATION_DRAW_SETTLEMENT_DESCRIPTION: String = "mahjongcraft.client_config.presentation.draw_settlement.description"

    /** 顯示開關：整場結算。 */
    const val PRESENTATION_MATCH_SETTLEMENT: String = "mahjongcraft.client_config.presentation.match_settlement"

    /** 顯示開關說明：整場結算。 */
    const val PRESENTATION_MATCH_SETTLEMENT_DESCRIPTION: String = "mahjongcraft.client_config.presentation.match_settlement.description"

    /** 顯示開關：相同牌標示。 */
    const val PRESENTATION_MATCHING_TILE_HIGHLIGHT: String = "mahjongcraft.client_config.presentation.matching_tile_highlight"

    /** 顯示開關說明：相同牌標示。 */
    const val PRESENTATION_MATCHING_TILE_HIGHLIGHT_DESCRIPTION: String = "mahjongcraft.client_config.presentation.matching_tile_highlight.description"

    /** 最新捨牌標示開關名稱。 */
    const val PRESENTATION_LATEST_DISCARD_HIGHLIGHT: String = "mahjongcraft.client_config.presentation.latest_discard_highlight"

    /** 最新捨牌標示開關說明。 */
    const val PRESENTATION_LATEST_DISCARD_HIGHLIGHT_DESCRIPTION: String =
        "mahjongcraft.client_config.presentation.latest_discard_highlight.description"

    /** 捨牌來源開關名稱。 */
    const val PRESENTATION_DISCARD_SOURCE: String = "mahjongcraft.client_config.presentation.discard_source"

    /** 捨牌來源開關說明。 */
    const val PRESENTATION_DISCARD_SOURCE_DESCRIPTION: String = "mahjongcraft.client_config.presentation.discard_source.description"

    /** 顯示開關：打牌提示。 */
    const val PRESENTATION_DISCARD_POPUP: String = "mahjongcraft.client_config.presentation.discard_popup"

    /** 顯示開關說明：打牌提示。 */
    const val PRESENTATION_DISCARD_POPUP_DESCRIPTION: String = "mahjongcraft.client_config.presentation.discard_popup.description"

    /** 顯示開關：鳴牌提示。 */
    const val PRESENTATION_MELD_POPUP: String = "mahjongcraft.client_config.presentation.meld_popup"

    /** 顯示開關說明：鳴牌提示。 */
    const val PRESENTATION_MELD_POPUP_DESCRIPTION: String = "mahjongcraft.client_config.presentation.meld_popup.description"

    /** HUD 位置編輯器入口。 */
    const val EDIT_HUD_LAYOUT: String = "mahjongcraft.client_config.edit_hud_layout"

    /** HUD 位置編輯器入口說明。 */
    const val EDIT_HUD_LAYOUT_DESCRIPTION: String = "mahjongcraft.client_config.edit_hud_layout.description"

    /** 自動操作狀態 HUD 顯示的溢出摘要。 */
    const val HUD_AUTOMATIC_CONTROL_MORE: String = "mahjongcraft.hud.automatic_control_more"

    /** 聊天畫面中滑鼠指著關閉中的自動操作時的提示。參數是項目名稱。 */
    const val HUD_AUTOMATIC_CONTROL_CLICK_ENABLE: String = "mahjongcraft.hud.automatic_control_click_enable"

    /** 聊天畫面中滑鼠指著開啟中的自動操作時的提示。參數是項目名稱。 */
    const val HUD_AUTOMATIC_CONTROL_CLICK_DISABLE: String = "mahjongcraft.hud.automatic_control_click_disable"

    /** 聊天畫面中滑鼠指著溢出摘要時的提示。 */
    const val HUD_AUTOMATIC_CONTROL_CLICK_MORE: String = "mahjongcraft.hud.automatic_control_click_more"

    /** HUD 位置編輯器標題。 */
    const val HUD_LAYOUT_TITLE: String = "mahjongcraft.hud_layout.title"

    /** 操作面板預覽名稱。 */
    const val HUD_LAYOUT_DECISION_PANEL: String = "mahjongcraft.hud_layout.decision_panel"

    /** 一般倒數與等待提醒預覽名稱。 */
    const val HUD_LAYOUT_COMPACT_PROMPT: String = "mahjongcraft.hud_layout.compact_prompt"

    /** 手牌分析預覽名稱。 */
    const val HUD_LAYOUT_DISCARD_ANALYSIS: String = "mahjongcraft.hud_layout.discard_analysis"

    /** HUD 位置編輯器中的自動操作狀態元素名稱。 */
    const val HUD_LAYOUT_AUTOMATIC_CONTROL_STATUS: String = "mahjongcraft.hud_layout.automatic_control_status"

    /** 編輯器中平常 HUD 的頁面名稱。 */
    const val HUD_LAYOUT_PAGE_STANDARD: String = "mahjongcraft.hud_layout.page.standard"

    /** 編輯器中滑鼠模式 HUD 的頁面名稱。 */
    const val HUD_LAYOUT_PAGE_MOUSE_MODE: String = "mahjongcraft.hud_layout.page.mouse_mode"

    /** 頁面切換按鈕的標籤。 */
    const val HUD_LAYOUT_SELECTOR_PAGE: String = "mahjongcraft.hud_layout.selector.page"

    /** 頁面切換按鈕的說明。 */
    const val HUD_LAYOUT_SELECTOR_PAGE_DESCRIPTION: String = "mahjongcraft.hud_layout.selector.page.description"

    /** 滑鼠模式 HUD 在變更清單中的名稱。 */
    const val HUD_LAYOUT_MOUSE_MODE_ELEMENT: String = "mahjongcraft.hud_layout.mouse_mode_element"

    /** 本局資訊的名稱。 */
    const val HUD_LAYOUT_ROUND_INFO: String = "mahjongcraft.hud_layout.round_info"

    /** 對面玩家資訊的名稱。 */
    const val HUD_LAYOUT_PLAYER_ACROSS: String = "mahjongcraft.hud_layout.player_across"

    /** 左邊玩家資訊的名稱。 */
    const val HUD_LAYOUT_PLAYER_LEFT: String = "mahjongcraft.hud_layout.player_left"

    /** 右邊玩家資訊的名稱。 */
    const val HUD_LAYOUT_PLAYER_RIGHT: String = "mahjongcraft.hud_layout.player_right"

    /** 自己資訊的名稱。 */
    const val HUD_LAYOUT_PLAYER_SELF: String = "mahjongcraft.hud_layout.player_self"

    /** 滑鼠模式中展開設定面板的按鈕的名稱。 */
    const val HUD_LAYOUT_SETTINGS_BUTTON: String = "mahjongcraft.hud_layout.settings_button"

    /** 操作按鈕的名稱。 */
    const val HUD_LAYOUT_ACTIONS: String = "mahjongcraft.hud_layout.actions"

    /** 倒數的名稱。 */
    const val HUD_LAYOUT_COUNTDOWN: String = "mahjongcraft.hud_layout.countdown"

    /** 重設 HUD 配置按鈕。 */
    const val HUD_LAYOUT_RESET: String = "mahjongcraft.hud_layout.reset"

    /** 返回按鈕。 */
    const val BACK: String = "mahjongcraft.client_config.back"

    /** Client Config、HUD 版面編輯器與 Room 設定頁共用的未套用變更確認標題。 */
    const val UNSAVED_CHANGES_TITLE: String = "mahjongcraft.settings.unsaved_changes.title"

    /** 未套用變更確認說明。 */
    const val UNSAVED_CHANGES_MESSAGE: String = "mahjongcraft.settings.unsaved_changes.message"

    /** 套用並返回按鈕。 */
    const val APPLY_AND_BACK: String = "mahjongcraft.settings.unsaved_changes.apply_and_back"

    /** 放棄變更按鈕。 */
    const val DISCARD_CHANGES: String = "mahjongcraft.settings.unsaved_changes.discard_changes"

    /** 繼續編輯按鈕。 */
    const val CONTINUE_EDITING: String = "mahjongcraft.settings.unsaved_changes.continue_editing"

    /** 單一 X、Y HUD 位置格式。 */
    const val HUD_LAYOUT_XY_CHANGE: String = "mahjongcraft.hud_layout.change.xy"

    /** 單一 Y 軸 HUD 位置格式。 */
    const val HUD_LAYOUT_Y_CHANGE: String = "mahjongcraft.hud_layout.change.y"

    /** Client 設定差異 tooltip 標題。 */
    const val CONFIG_CHANGES: String = "mahjongcraft.client_config.changes"

    /** Client 設定差異列格式。 */
    const val CONFIG_VALUE_CHANGE: String = "mahjongcraft.client_config.change.value"

    /** 吃、碰、槓預覽情境。 */
    const val HUD_LAYOUT_SCENARIO_CALL: String = "mahjongcraft.hud_layout.scenario.call"

    /** 接在規則登記的預覽情境名稱後面，標出加入這個情境的規則。參數是規則名稱。 */
    const val HUD_LAYOUT_SCENARIO_RULE: String = "mahjongcraft.hud_layout.scenario.rule"

    /** HUD 選擇器上方的標籤。 */
    const val HUD_LAYOUT_SELECTOR_HUD: String = "mahjongcraft.hud_layout.selector.hud"

    /** HUD 選擇器的說明。 */
    const val HUD_LAYOUT_SELECTOR_HUD_DESCRIPTION: String = "mahjongcraft.hud_layout.selector.hud.description"

    /** 其他 HUD 顯示方式按鈕上方的標籤。 */
    const val HUD_LAYOUT_SELECTOR_VISIBILITY: String = "mahjongcraft.hud_layout.selector.visibility"

    /** 其他 HUD 顯示方式按鈕的說明。 */
    const val HUD_LAYOUT_SELECTOR_VISIBILITY_DESCRIPTION: String = "mahjongcraft.hud_layout.selector.visibility.description"

    /** 預覽情境按鈕上方的標籤。 */
    const val HUD_LAYOUT_SELECTOR_SCENARIO: String = "mahjongcraft.hud_layout.selector.scenario"

    /** 預覽情境按鈕的說明。 */
    const val HUD_LAYOUT_SELECTOR_SCENARIO_DESCRIPTION: String = "mahjongcraft.hud_layout.selector.scenario.description"

    /** 選取的 HUD 沒有情境時，預覽情境按鈕停用的原因。參數為 HUD 名稱。 */
    const val HUD_LAYOUT_SELECTOR_SCENARIO_UNAVAILABLE: String = "mahjongcraft.hud_layout.selector.scenario.unavailable"

    /** 滑鼠模式的頁面中，其他 HUD 的顯示方式按鈕停用的原因。 */
    const val HUD_LAYOUT_SELECTOR_VISIBILITY_UNAVAILABLE: String = "mahjongcraft.hud_layout.selector.visibility.unavailable"

    /** 隱藏 editor 控制項按鈕。 */
    const val HUD_LAYOUT_HIDE_CONTROLS: String = "mahjongcraft.hud_layout.hide_controls"

    /** 恢復 editor 控制項提示。 */
    const val HUD_LAYOUT_SHOW_CONTROLS_HINT: String = "mahjongcraft.hud_layout.show_controls_hint"

    /** 只顯示非作用中 HUD 外框。 */
    const val HUD_LAYOUT_VISIBILITY_OUTLINE: String = "mahjongcraft.hud_layout.visibility.outline"

    /** 隱藏非作用中 HUD 預覽。 */
    const val HUD_LAYOUT_VISIBILITY_HIDDEN: String = "mahjongcraft.hud_layout.visibility.hidden"

    /** Boolean 開啟文字。 */
    const val ENABLED: String = "mahjongcraft.client_config.enabled"

    /** Boolean 關閉文字。 */
    const val DISABLED: String = "mahjongcraft.client_config.disabled"

    /** 恢復程式預設值按鈕。 */
    const val RESET_DEFAULTS: String = "mahjongcraft.client_config.reset_defaults"

    /** 恢復預設值按鈕的說明。 */
    const val RESET_DEFAULTS_DESCRIPTION: String = "mahjongcraft.client_config.reset_defaults.description"

    /** 外觀設定段落的標題。 */
    const val HEADING_APPEARANCE: String = "mahjongcraft.client_config.heading.appearance"

    /** 滑鼠模式鏡頭段落的標題。 */
    const val HEADING_CAMERA: String = "mahjongcraft.client_config.heading.camera"

    /** 對局資訊段落的標題。 */
    const val HEADING_MATCH_INFO: String = "mahjongcraft.client_config.heading.match_info"

    /** 其他設定段落的標題。 */
    const val HEADING_OTHER: String = "mahjongcraft.client_config.heading.other"

    /** 只在遊玩時有作用的段落的標題。 */
    const val HEADING_PLAYING: String = "mahjongcraft.client_config.heading.playing"

    /** 結算段落的標題。 */
    const val HEADING_SETTLEMENT: String = "mahjongcraft.client_config.heading.settlement"

    /** 只在旁觀時有作用的段落的標題。 */
    const val HEADING_SPECTATING: String = "mahjongcraft.client_config.heading.spectating"

    /** 牌桌顯示段落的標題。 */
    const val HEADING_TABLE_DISPLAY: String = "mahjongcraft.client_config.heading.table_display"

    /** 牌的提示段落的標題。 */
    const val HEADING_TILE_HINTS: String = "mahjongcraft.client_config.heading.tile_hints"

    /** 滑鼠模式類別。 */
    const val CATEGORY_MOUSE_MODE: String = "mahjongcraft.client_config.category.mouse_mode"

    /** 對局開始時自動進入滑鼠模式的欄位。 */
    const val MOUSE_MODE_AUTO_ENTER: String = "mahjongcraft.client_config.mouse_mode.auto_enter"

    /** 對局開始時自動進入滑鼠模式的說明。 */
    const val MOUSE_MODE_AUTO_ENTER_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.auto_enter.description"

    /** 鏡頭遠近的欄位。 */
    const val MOUSE_MODE_ZOOM: String = "mahjongcraft.client_config.mouse_mode.zoom"

    /** 鏡頭遠近的說明。 */
    const val MOUSE_MODE_ZOOM_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.zoom.description"

    /** 俯視角度的欄位。 */
    const val MOUSE_MODE_PITCH: String = "mahjongcraft.client_config.mouse_mode.pitch"

    /** 俯視角度的說明。 */
    const val MOUSE_MODE_PITCH_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.pitch.description"

    /** 手牌傾斜的欄位。 */
    const val MOUSE_MODE_HAND_TILT: String = "mahjongcraft.client_config.mouse_mode.hand_tilt"

    /** 手牌傾斜的說明。 */
    const val MOUSE_MODE_HAND_TILT_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.hand_tilt.description"

    /** 手牌直立。 */
    const val MOUSE_MODE_HAND_TILT_UPRIGHT: String = "mahjongcraft.client_config.mouse_mode.hand_tilt.upright"

    /** 打牌方式的欄位。 */
    const val MOUSE_MODE_DISCARD_STYLE: String = "mahjongcraft.client_config.mouse_mode.discard_style"

    /** 打牌方式的說明。 */
    const val MOUSE_MODE_DISCARD_STYLE_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.discard_style.description"

    /** 點一下打出。 */
    const val MOUSE_MODE_DISCARD_STYLE_SINGLE: String = "mahjongcraft.client_config.mouse_mode.discard_style.single"

    /** 點兩下打出。 */
    const val MOUSE_MODE_DISCARD_STYLE_DOUBLE: String = "mahjongcraft.client_config.mouse_mode.discard_style.double"

    /** 快速跳過的欄位。 */
    const val MOUSE_MODE_QUICK_PASS: String = "mahjongcraft.client_config.mouse_mode.quick_pass"

    /** 快速跳過的說明。 */
    const val MOUSE_MODE_QUICK_PASS_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.quick_pass.description"

    /** 快速打出剛摸到的牌的欄位。 */
    const val MOUSE_MODE_QUICK_DISCARD: String = "mahjongcraft.client_config.mouse_mode.quick_discard"

    /** 快速打出剛摸到的牌的說明。 */
    const val MOUSE_MODE_QUICK_DISCARD_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.quick_discard.description"

    /** 顯示牌牆的欄位。 */
    const val MOUSE_MODE_WALL: String = "mahjongcraft.client_config.mouse_mode.wall"

    /** 顯示牌牆的說明。 */
    const val MOUSE_MODE_WALL_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.wall.description"

    /** 旁觀時攤開其他手牌的欄位。 */
    const val MOUSE_MODE_LAID_HANDS: String = "mahjongcraft.client_config.mouse_mode.laid_hands"

    /** 旁觀時攤開其他手牌的說明。 */
    const val MOUSE_MODE_LAID_HANDS_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.laid_hands.description"

    /** 滑鼠模式旁觀時顯示各家聽的牌設定。 */
    const val MOUSE_MODE_WAITS: String = "mahjongcraft.client_config.mouse_mode.waits"

    /** 滑鼠模式旁觀時顯示各家聽的牌設定說明。 */
    const val MOUSE_MODE_WAITS_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.waits.description"

    /** 滑鼠模式旁觀時標示放銃牌設定。 */
    const val MOUSE_MODE_DEAL_IN_TILES: String = "mahjongcraft.client_config.mouse_mode.deal_in_tiles"

    /** 滑鼠模式旁觀時標示放銃牌設定說明。 */
    const val MOUSE_MODE_DEAL_IN_TILES_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.deal_in_tiles.description"

    /** 投影透明牌的欄位。 */
    const val MOUSE_MODE_TILE_PROJECTION: String = "mahjongcraft.client_config.mouse_mode.tile_projection"

    /** 投影透明牌的說明。 */
    const val MOUSE_MODE_TILE_PROJECTION_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.tile_projection.description"

    /** 滑鼠模式手牌分析的欄位。 */
    const val MOUSE_MODE_HAND_ANALYSIS: String = "mahjongcraft.client_config.mouse_mode.hand_analysis"

    /** 滑鼠模式手牌分析的說明。 */
    const val MOUSE_MODE_HAND_ANALYSIS_DESCRIPTION: String = "mahjongcraft.client_config.mouse_mode.hand_analysis.description"

    /** 以右鍵觸發快速操作。 */
    const val MOUSE_MODE_QUICK_RIGHT_CLICK: String = "mahjongcraft.client_config.mouse_mode.quick.right_click"

    /** 以雙擊空白處觸發快速操作。 */
    const val MOUSE_MODE_QUICK_DOUBLE_CLICK: String = "mahjongcraft.client_config.mouse_mode.quick.double_click"

    /** 滑鼠模式不受顯示開關影響的說明。 */
    const val MOUSE_MODE_PANELS_NOTE: String = "mahjongcraft.client_config.mouse_mode.panels_note"

    /** 復原未套用變更按鈕。 */
    const val UNDO: String = "mahjongcraft.client_config.undo"

    /** 套用草稿按鈕。 */
    const val APPLY: String = "mahjongcraft.client_config.apply"

    /** 套用並離開按鈕。 */
    const val DONE: String = "mahjongcraft.client_config.done"

    /** 保存失敗狀態。 */
    const val SAVE_FAILED: String = "mahjongcraft.client_config.save_failed"

    /** 草稿因外部設定變更而過期。 */
    const val DRAFT_STALE: String = "mahjongcraft.client_config.draft_stale"

    /** 開啟設定畫面的按鍵名稱。 */
    const val OPEN_KEY: String = OPEN_CLIENT_CONFIG_KEY

    /** MahjongCraft 按鍵分類。 */
    const val KEY_CATEGORY: String = "key.category.mahjongcraft.main"
}
