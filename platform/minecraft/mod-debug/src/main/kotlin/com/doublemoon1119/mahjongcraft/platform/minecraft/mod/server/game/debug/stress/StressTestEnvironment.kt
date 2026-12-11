package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessStepTimer
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryDataSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressHistoryMode
import kotlin.uuid.Uuid

/**
 * 壓力測試專用的資料環境：所有測試對局共用的權威來源、分項計時器，以及依 [StressHistoryMode] 處理歷史的背景工作。
 *
 * 歷史不接觸正式對局的待寫佇列，也不套用正式的保留與記錄政策。
 *
 * @property store 所有測試對局共用的權威來源。
 * @property historyMode 歷史處理方式。
 * @property historyTimer [store] 的歷史記錄觀察者，累計歷史記錄耗時與新加入待寫佇列的事件數。各桌的其他環節由各桌自己的計時器累計。
 * @property writerTimer 累計歷史背景工作各環節耗時與已處理事件數。
 * @property sink 處理待寫佇列的背景工作。
 */
class StressTestEnvironment internal constructor(
    val store: AuthoritativeStateStore,
    val historyMode: StressHistoryMode,
    val historyTimer: HeadlessStepTimer,
    val writerTimer: StressWriterTimer,
    internal val sink: StressHistorySink,
) {
    /** 對局歷史畫面讀取壓力測試紀錄的資料來源。只有寫進資料庫的模式才有。 */
    val historySource: HistoryDataSource? = (sink as? StressHistorySink.Database)?.let { HistoryDataSource(it.writer, store) }

    /**
     * 處理歷史的背景工作是否發生錯誤或暫停。
     *
     * @return 背景工作已失敗或暫停時為 `true`。
     */
    suspend fun historyFailed(): Boolean = sink.failed()

    /**
     * 停止背景工作。有資料庫時，最後寫入與關閉都及時回報成功才嘗試刪除資料庫及其附屬檔案，刪不掉的檔案保留並記錄；呼叫端取消後，
     * 關閉與刪除的決定仍在背景完成。
     *
     * @return 沒有留下檔案時為 `true`；有檔案保留（見伺服器日誌）時為 `false`。
     */
    suspend fun closeAndDelete(): Boolean = sink.close()

    /** 不等待地取消背景工作並釋放外部資源，不刪除檔案。可從任何執行緒呼叫。 */
    fun abandon() = sink.abandon()
}

/**
 * 把多桌從共用權威來源移除。每桌各自取得自己的場地寫入，在一筆交易中移除房間與對局；桌與桌之間沒有順序。
 *
 * @param store 這些桌所在的共用權威來源。
 * @param venueIds 要移除的桌的場地識別碼。
 */
internal suspend fun discardStressTables(store: AuthoritativeStateStore, venueIds: Collection<Uuid>) {
    venueIds.toSet().forEach { venueId ->
        store.writeVenue(venueId) { proof ->
            store.update { state ->
                AuthoritativeStateUpdate(state.copy(rooms = state.rooms - venueId, games = state.games - venueId), Unit, writeProof = proof)
            }
        }
    }
}
