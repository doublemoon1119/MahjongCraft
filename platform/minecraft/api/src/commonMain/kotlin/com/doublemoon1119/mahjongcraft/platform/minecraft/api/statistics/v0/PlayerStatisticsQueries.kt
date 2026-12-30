package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.jvm.JvmStatic
import kotlin.jvm.JvmSynthetic
import kotlin.uuid.Uuid

/**
 * 供伺服器端擴充查詢玩家的累計對局數據。
 *
 * 不檢查玩家的公開設定與伺服器的查閱設定。把結果顯示給其他玩家之前，由擴充自行確認玩家是否願意公開。
 */
@OptIn(ExperimentalAtomicApi::class)
object PlayerStatisticsQueries {
    /** 目前世界的讀取方式。沒有開啟的世界時為 null。 */
    private val source = AtomicReference<PlayerStatisticsTotalsSource?>(null)

    /**
     * 查詢一位玩家在各規則的累計對局數據，在背景讀取，不佔用呼叫的執行緒。
     *
     * - 結果在伺服器主執行緒交給 [callback]，只呼叫一次。等待結果時世界關閉則不再呼叫。
     * - 沒有開啟的世界時立即在目前的執行緒以 `null` 呼叫 [callback]。
     * - 玩家不必在線上。
     *
     * @param playerId 玩家 UUID。
     * @param callback 接收結果。
     */
    @JvmStatic
    fun readTotals(playerId: Uuid, callback: PlayerStatisticsTotalsCallback) {
        source.load()?.readTotals(playerId, callback) ?: callback.onTotals(null)
    }

    /**
     * 安裝目前世界的讀取方式，取代之前的方式。只由世界的生命週期呼叫。
     *
     * @param source 讀取方式，解除時傳給 [clear]。
     */
    @MahjongCraftPlatformApi
    @JvmSynthetic
    fun install(source: PlayerStatisticsTotalsSource) {
        this.source.store(source)
    }

    /**
     * 只在目前的讀取方式仍是 [source] 時解除，之後安裝的方式不受影響。只由世界的生命週期呼叫。
     *
     * @param source 安裝過的讀取方式。
     */
    @MahjongCraftPlatformApi
    @JvmSynthetic
    fun clear(source: PlayerStatisticsTotalsSource) {
        this.source.compareAndSet(source, null)
    }
}
