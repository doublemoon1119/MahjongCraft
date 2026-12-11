package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi

/**
 * 開發工具觀察與調整 [HistoryOutboxWriter] 寫入的入口，例如檢查關服的最後寫入寫進了哪些事件。
 *
 * - 兩個方法都在寫入的執行緒上同步呼叫，可能持有保留政策的鎖；不可等待、不可呼叫寫入器。
 * - 沒有設定時寫入器照常寫入。
 */
@MahjongCraftInternalApi
interface HistoryWriteProbe {
    /**
     * 決定背景寫入要留在待寫佇列的事件。
     *
     * - 每次背景寫入挑選這一批之前呼叫；寫完一批後判斷是否已沒有可寫的事件、可以封存時也會呼叫。
     * - 留下的事件不算可寫，其他場次照常封存；留下事件的場次因為仍有待寫事件，不會封存。
     * - 關服的最後寫入不經過這個方法；其他條件（例如已有 Replay 的場次、session 被結束）照常決定寫不寫。
     *
     * @param candidates 目前的待寫事件，依佇列順序。
     * @return 背景寫入不寫的事件；不在 [candidates] 中的項目沒有作用。
     */
    fun heldFromBackgroundWrite(candidates: List<HistoryOutboxEvent>): Set<HistoryOutboxEvent>

    /**
     * 關服的最後寫入把一批事件寫進資料庫、確認之前呼叫。資料庫裡已有相同內容的列時，寫入不改變它，仍會列在這一批。
     *
     * @param events 這一批寫入的事件。
     */
    fun onFinalWriteCommitted(events: List<HistoryOutboxEvent>)
}
