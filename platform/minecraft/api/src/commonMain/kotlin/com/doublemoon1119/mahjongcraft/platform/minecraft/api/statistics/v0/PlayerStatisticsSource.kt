package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/** 目前世界讀取對局數據的方式，由平台安裝到 [PlayerStatisticsQueries]。每個方法都不等待結果。 */
@MahjongCraftPlatformApi
interface PlayerStatisticsSource {
    /**
     * 讀取一位玩家的累計對局數據。
     *
     * @param playerId 玩家 UUID。
     * @param callback 在伺服器主執行緒接收結果。
     */
    fun readTotals(playerId: Uuid, callback: PlayerStatisticsTotalsCallback)

    /**
     * 讀取一位玩家的公開設定。
     *
     * @param playerId 玩家 UUID。
     * @param callback 在伺服器主執行緒接收結果。
     */
    fun readPlayer(playerId: Uuid, callback: StatisticsPlayerCallback)

    /**
     * 讀取有對局數據的全部玩家。
     *
     * @param callback 在伺服器主執行緒接收結果。
     */
    fun readPlayers(callback: StatisticsPlayersCallback)
}
