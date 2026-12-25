package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

/** 四川麻將玩家面前的規則牌區。 */
object SichuanPlayerTileAreaIds {
    /** 血戰到底與血流成河時和下的牌，和牌後本局繼續時放在贏家面前。多人和同一張牌時放在第一位贏家面前。 */
    const val WON_TILES: String = "mahjongcraft:sichuan/won_tiles"

    /** 換三張時正要交給其他玩家的牌，背面朝上放在持有人面前。只出現在換牌過程中呈現的桌況，換牌完成後清空。 */
    const val EXCHANGE: String = "mahjongcraft:sichuan/exchange"
}
