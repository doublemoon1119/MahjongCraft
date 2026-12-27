package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

/** 滑鼠模式使用的翻譯鍵。 */
object MinecraftMouseModeKeys {
    /** 開關滑鼠模式的按鍵名稱。 */
    const val TOGGLE_KEY: String = "key.mahjongcraft.toggle_mouse_mode"

    /** 滑鼠模式的名稱，也是畫面標題。 */
    const val TITLE: String = "mahjongcraft.mouse_mode.title"

    /** 對局開始時提示開啟滑鼠模式的按鍵。參數：按鍵名稱。 */
    const val KEY_HINT: String = "mahjongcraft.mouse_mode.key_hint"

    /** 開始旁觀時說明怎麼換方向看。 */
    const val SPECTATE_HINT: String = "mahjongcraft.mouse_mode.spectate_hint"

    /** 沒有正在進行的對局，附近也沒有可以旁觀的對局，不能進入。 */
    const val NO_MATCH: String = "mahjongcraft.mouse_mode.no_match"

    /** 離牌桌太遠，不能進入。 */
    const val TOO_FAR: String = "mahjongcraft.mouse_mode.too_far"

    /** 受到傷害，已經離開。 */
    const val LEFT_HURT: String = "mahjongcraft.mouse_mode.left.hurt"

    /** 離牌桌太遠，已經離開。 */
    const val LEFT_TOO_FAR: String = "mahjongcraft.mouse_mode.left.too_far"

    /** 可以自摸，要先按跳過才能打牌。 */
    const val WIN_FIRST: String = "mahjongcraft.mouse_mode.win_first"

    /** 拖曳手牌改變順序後，自動整理手牌已經關閉。 */
    const val HAND_SORT_OFF: String = "mahjongcraft.mouse_mode.hand_sort_off"

    /** 選好牌之後送出的按鈕。 */
    const val CONFIRM_SELECTION: String = "mahjongcraft.mouse_mode.confirm_selection"

    /** 展開設定面板的按鈕。 */
    const val SETTINGS: String = "mahjongcraft.mouse_mode.settings"

    /** 設定面板中，開啟完整客戶端設定的按鈕。 */
    const val MORE_SETTINGS: String = "mahjongcraft.mouse_mode.more_settings"

    /** 開啟完整客戶端設定的按鈕說明。 */
    const val MORE_SETTINGS_DESCRIPTION: String = "mahjongcraft.mouse_mode.more_settings.description"

    /** 設定面板中，在牌桌上編輯畫面配置的按鈕。 */
    const val EDIT_LAYOUT: String = "mahjongcraft.mouse_mode.edit_layout"

    /** 編輯畫面配置的按鈕說明。 */
    const val EDIT_LAYOUT_DESCRIPTION: String = "mahjongcraft.mouse_mode.edit_layout.description"

    /** 編輯畫面配置時，復原按鈕的說明。 */
    const val LAYOUT_UNDO_DESCRIPTION: String = "mahjongcraft.mouse_mode.layout.undo.description"

    /** 編輯畫面配置時，提醒對局正在等玩家打牌或選擇。 */
    const val LAYOUT_YOUR_TURN: String = "mahjongcraft.mouse_mode.layout.your_turn"
}
