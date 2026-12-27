package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

/**
 * 玩家看著與點擊結算面板上的哪裡，位置都以面板的文字座標表示。
 *
 * @property look 準星或游標的位置。沒有看著面板時為 null。
 * @property clicked 滑鼠模式中最近一次點擊的位置。沒有點在面板上時為 null。
 * @property clickCount 點過幾次。沒有以滑鼠模式看著這張牌桌時為 null。
 */
internal data class SettlementPanelAim(val look: Pair<Float, Float>?, val clicked: Pair<Float, Float>?, val clickCount: Int?) {
    /**
     * 面板內容往上移之後的位置。
     *
     * @param raise 往上移多少，以文字座標表示。
     * @return 相對於移動後內容的位置。
     */
    fun raised(raise: Float): SettlementPanelAim = copy(
        look = look?.let { (x, y) -> x to y + raise },
        clicked = clicked?.let { (x, y) -> x to y + raise },
    )
}
