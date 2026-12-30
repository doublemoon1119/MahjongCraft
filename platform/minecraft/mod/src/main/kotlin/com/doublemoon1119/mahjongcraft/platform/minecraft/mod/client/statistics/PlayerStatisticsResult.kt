package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseFailure

/**
 * 一次對局數據要求的結果。
 *
 * @param T 成功時的回覆。
 */
internal sealed interface PlayerStatisticsResult<out T> {
    /** 是否因為連線已經切換或不能查看而沒有結果。同一個畫面不應該再查詢。 */
    val endsQuerying: Boolean get() = this is Failed && (reason == HistoryBrowseFailure.DISCONNECTED || reason == HistoryBrowseFailure.ACCESS_DENIED)

    /**
     * 伺服器成功回覆。
     *
     * @param T 回覆的型別。
     * @property response 沒有錯誤碼的回覆。
     */
    data class Loaded<T>(val response: T) : PlayerStatisticsResult<T>

    /**
     * 要求失敗。
     *
     * @property reason 失敗種類。
     */
    data class Failed(val reason: HistoryBrowseFailure) : PlayerStatisticsResult<Nothing>
}
