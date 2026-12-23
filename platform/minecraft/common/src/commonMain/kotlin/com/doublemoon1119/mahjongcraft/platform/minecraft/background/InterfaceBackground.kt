package com.doublemoon1119.mahjongcraft.platform.minecraft.background

/**
 * 可以由資源包換成底圖的介面背景。
 *
 * - 底圖是 `assets/mahjongcraft/textures/gui/background/<[fileName]>.png`，延展方式見 [BackgroundScalingParser]。
 * - 模組不附底圖。資源包沒有提供時，各處以自己的顏色繪製，[SCREEN] 與按鈕則使用原版的樣子。
 *
 * @property fileName 底圖的檔名，不含副檔名。
 * @property base 沒有自己的底圖時改用的一般狀態。本身就是一般狀態時為 null。
 */
enum class InterfaceBackground(val fileName: String, val base: InterfaceBackground? = null) {
    /** 本模組各畫面最後方的整片背景。 */
    SCREEN("screen"),

    /** 按鈕，包含外框。 */
    BUTTON("button"),

    /** 游標停留或以鍵盤選到的按鈕，包含外框。 */
    BUTTON_HOVER("button_hover", BUTTON),

    /** 不能按的按鈕，包含外框。 */
    BUTTON_DISABLED("button_disabled", BUTTON),

    /** 各畫面的卡片與可點擊的列。 */
    CARD("card"),

    /** 游標停留的卡片。 */
    CARD_HOVER("card_hover", CARD),

    /** 展開的下拉選單，包含外框。 */
    DROPDOWN("dropdown"),

    /** 沒有選取的頁籤，包含外框。 */
    TAB("tab"),

    /** 游標停留的頁籤，包含外框。 */
    TAB_HOVER("tab_hover", TAB),

    /** 選取的頁籤，包含外框。 */
    TAB_SELECTED("tab_selected", TAB),

    /** 回放畫面的控制列與結算卡片。 */
    REPLAY_PANEL("replay_panel"),

    /** 回放畫面中牌桌場景後方的底。 */
    REPLAY_SCENE("replay_scene"),

    /** 操作決策面板。 */
    HUD_DECISION("hud_decision"),

    /** 手牌分析面板。 */
    HUD_ANALYSIS("hud_analysis"),

    /** 自動操作狀態。 */
    HUD_AUTOMATIC("hud_automatic"),

    /** 桌邊的玩家資訊。 */
    WORLD_PLAYER_INFO("world_player_info"),

    /** 桌上的本局資訊。 */
    WORLD_ROUND_INFO("world_round_info"),

    /** 等待房間的資訊。 */
    WORLD_ROOM_INFO("world_room_info"),

    /** 骰子結果。 */
    WORLD_DICE("world_dice"),

    /** 牌上方的動作提示。 */
    WORLD_TILE_POPUP("world_tile_popup"),

    /** 選取多張牌時的確認面板。 */
    WORLD_CONFIRM("world_confirm"),

    /** 胡牌、流局、排名與終局的結算面板。 */
    SETTLEMENT("settlement"),
    ;

    /** 底圖在 `mahjongcraft` 命名空間內的資源路徑。 */
    val texturePath: String get() = "textures/gui/background/$fileName.png"

    /**
     * 從資源包提供的底圖中選出這個背景要用的一張。
     *
     * @param T 底圖的型別。
     * @param provided 資源包提供的底圖。
     * @return 自己的底圖，沒有時為一般狀態的底圖。都沒有時為 null。
     */
    fun <T : Any> select(provided: Map<InterfaceBackground, T>): SelectedBackground<T>? {
        provided[this]?.let { return SelectedBackground(it, substituted = false) }
        return base?.let(provided::get)?.let { SelectedBackground(it, substituted = true) }
    }
}
