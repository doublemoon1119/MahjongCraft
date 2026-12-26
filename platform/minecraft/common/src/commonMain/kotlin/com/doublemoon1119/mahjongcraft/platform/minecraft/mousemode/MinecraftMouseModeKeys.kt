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

    /** 展開設定面板的按鈕。 */
    const val SETTINGS: String = "mahjongcraft.mouse_mode.settings"

    /** 設定面板中，開啟完整客戶端設定的按鈕。 */
    const val MORE_SETTINGS: String = "mahjongcraft.mouse_mode.more_settings"

    /** 開啟完整客戶端設定的按鈕說明。 */
    const val MORE_SETTINGS_DESCRIPTION: String = "mahjongcraft.mouse_mode.more_settings.description"
}
