package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryPageDirectionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundPositionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateRequestDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseQuery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryRoundNavigation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayBuffer

/** 歷史瀏覽查詢意圖的不可變條件與世代。 */
internal sealed interface HistoryBrowseIntent {
    /** 只有同世代回應能更新呈現。 */
    val generation: Long

    /**
     * 列表的一頁查詢。
     *
     * @property generation 提出意圖時的條件世代。
     * @property query 有效且正規化的查詢條件。
     * @property cursor 回覆提供的游標。沒有游標時從第一筆或最後一筆開始。
     * @property direction 從游標往哪一邊取一頁。
     */
    data class ListQuery(
        override val generation: Long,
        val query: HistoryBrowseQuery,
        val cursor: String?,
        val direction: HistoryPageDirectionDto,
    ) : HistoryBrowseIntent

    /**
     * 同場摘要查詢。
     *
     * @property generation 提出意圖時的導航世代。
     * @property matchId 欲查閱的對局。
     * @property query 當時的有效查閱範圍。
     */
    data class Summary(override val generation: Long, val matchId: String, val query: HistoryBrowseQuery) : HistoryBrowseIntent

    /**
     * 同場規則設定查詢。
     *
     * @property generation 提出意圖時的條件世代。
     * @property matchId 欲查閱的對局。
     * @property query 當時的有效查閱範圍。
     */
    data class RuleSettings(override val generation: Long, val matchId: String, val query: HistoryBrowseQuery) : HistoryBrowseIntent

    /**
     * 單局事件頁。
     *
     * @property generation 導航世代。
     * @property matchId 對局識別碼。
     * @property query 有效查閱範圍。
     * @property roundNumber 局序號。
     * @property starts 成功後才提交的事件頁起點堆疊。
     */
    data class RoundEvents(
        override val generation: Long,
        val matchId: String,
        val query: HistoryBrowseQuery,
        val roundNumber: Int,
        val starts: List<Int>,
    ) : HistoryBrowseIntent {
        /**
         * 建立本次查詢封套。
         *
         * @param requestId 傳輸配對鍵。
         * @return 事件頁要求。
         */
        fun request(requestId: String = ""): HistoryRoundEventsRequestDto = HistoryRoundEventsRequestDto(requestId, matchId, query.scope, roundNumber, starts.last(), limit = HistoryRoundNavigation.EVENTS_PAGE_SIZE)
    }

    /**
     * 單局完整牌面查詢。
     *
     * @property generation 導航世代。
     * @property matchId 對局識別碼。
     * @property query 有效查閱範圍。
     * @property roundNumber 局序號。
     * @property position 欲確認的局內位置。
     */
    data class RoundState(
        override val generation: Long,
        val matchId: String,
        val query: HistoryBrowseQuery,
        val roundNumber: Int,
        val position: HistoryRoundPositionDto,
    ) : HistoryBrowseIntent {
        /**
         * 建立本次查詢封套。
         *
         * @param requestId 傳輸配對鍵。
         * @return 牌面要求。
         */
        fun request(requestId: String = ""): HistoryRoundStateRequestDto = HistoryRoundStateRequestDto(requestId, matchId, query.scope, roundNumber, position, count = 1, includeStepFrames = true)
    }

    /**
     * 回放暫存一次要的一段連續牌面。
     *
     * @property generation 提出意圖時的條件世代。
     * @property matchId 對局識別碼。
     * @property query 有效查閱範圍。
     * @property roundNumber 局序號。
     * @property start 第一步：0 是初始牌面，k 是第 k - 1 筆交易完成後。
     * @property count 連續幾步。
     */
    data class ReplayStates(
        override val generation: Long,
        val matchId: String,
        val query: HistoryBrowseQuery,
        val roundNumber: Int,
        val start: Int,
        val count: Int,
    ) : HistoryBrowseIntent {
        /**
         * 建立本次查詢封套。
         *
         * @param requestId 傳輸配對鍵。
         * @return 連續牌面要求。
         */
        fun request(requestId: String = ""): HistoryRoundStateRequestDto = HistoryRoundStateRequestDto(requestId, matchId, query.scope, roundNumber, HistoryReplayBuffer.positionOf(start), count, includeStepFrames = true)
    }

    /**
     * 回放在背景讀取的一頁事件。
     *
     * @property generation 提出意圖時的條件世代。
     * @property matchId 對局識別碼。
     * @property query 有效查閱範圍。
     * @property roundNumber 局序號。
     * @property start 這一頁的第一筆交易索引。
     */
    data class ReplayEvents(
        override val generation: Long,
        val matchId: String,
        val query: HistoryBrowseQuery,
        val roundNumber: Int,
        val start: Int,
    ) : HistoryBrowseIntent {
        /**
         * 建立本次查詢封套。頁大小與事件頁相同，兩者共用快取。
         *
         * @param requestId 傳輸配對鍵。
         * @return 事件頁要求。
         */
        fun request(requestId: String = ""): HistoryRoundEventsRequestDto = HistoryRoundEventsRequestDto(requestId, matchId, query.scope, roundNumber, start, limit = HistoryRoundNavigation.EVENTS_PAGE_SIZE)
    }
}
