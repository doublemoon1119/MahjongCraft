package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.jvm.JvmSynthetic
import kotlin.uuid.Uuid

/**
 * 對局數據中的一位玩家，取得後不再改變。
 *
 * @property playerId 玩家 UUID。
 * @property isPublic 玩家是否選擇公開對局數據。玩家還沒選擇過時，依伺服器設定的預設公開範圍。有時限的分享不算公開。
 *   伺服器停用查看對局數據時不受影響，仍然是玩家的選擇。玩家可以隨時改變選擇，而且沒有通知，因此在每次顯示之前重新查詢。
 */
class StatisticsPlayer private constructor(
    val playerId: Uuid,
    val isPublic: Boolean,
) {
    /** MahjongCraft 內部建立玩家資料的入口。 */
    @MahjongCraftPlatformApi
    companion object {
        /**
         * 建立玩家資料。
         *
         * @param playerId 玩家 UUID。
         * @param isPublic 是否公開對局數據。
         * @return 玩家資料。
         */
        @JvmSynthetic
        fun create(playerId: Uuid, isPublic: Boolean): StatisticsPlayer = StatisticsPlayer(playerId, isPublic)
    }
}
