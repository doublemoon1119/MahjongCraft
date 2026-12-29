package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

/** 一位玩家在結算排名面板上的分數與名次，和牌與流局的面板共用。 */
interface SettlementRankingSnapshot {
    /** 玩家識別碼。 */
    val playerId: String

    /** 座位索引。 */
    val seatIndex: Int

    /** 是否由 AI 操控。 */
    val isAi: Boolean

    /** 結算前分數。 */
    val previousScore: Int

    /** 結算後分數。 */
    val currentScore: Int

    /** 結算前名次。 */
    val previousRank: Int

    /** 結算後名次。 */
    val currentRank: Int

    /** 依原因逐筆列出的收付，依結算順序排列。 */
    val paymentReasons: List<SettlementPaymentReasonSnapshot>
}
