package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 四川麻將的玩家結算狀態與收付原因識別碼。 */
object SichuanSettlementIds {
    /** 手上還有定缺花色的牌的玩家。 */
    val FLOWER_PIG: String = MahjongCraftMetadata.id("sichuan/flower_pig")

    /** 查花豬：花豬付給其他玩家。 */
    val FLOWER_PIG_CHECK: String = MahjongCraftMetadata.id("sichuan/flower_pig_check")

    /** 查大叫：沒聽牌的玩家付給聽牌的玩家。 */
    val NOT_READY_CHECK: String = MahjongCraftMetadata.id("sichuan/not_ready_check")

    /** 退槓錢：花豬與沒聽牌的玩家退還這局收到的槓錢。 */
    val KAN_REFUND: String = MahjongCraftMetadata.id("sichuan/kan_refund")

    /** 刮風：明槓或加槓當下收的槓錢。 */
    val KAN_WIND: String = MahjongCraftMetadata.id("sichuan/kan_wind")

    /** 下雨：暗槓當下收的槓錢。 */
    val KAN_RAIN: String = MahjongCraftMetadata.id("sichuan/kan_rain")

    /** 呼叫轉移：點炮者把剛收的槓錢轉給和牌者。 */
    val KAN_TRANSFER: String = MahjongCraftMetadata.id("sichuan/kan_transfer")
}
