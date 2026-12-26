package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import kotlin.uuid.Uuid

/** 記錄每張桌子目前的結算頁有哪些玩家看完了。只在伺服器主執行緒使用。 */
internal class SettlementPageConfirmations {
    /**
     * 一張桌子正在收集的一頁。
     *
     * @property panelId 結算面板。
     * @property page 第幾頁。
     */
    private class Collecting(val panelId: Uuid, val page: Int) {
        /** 看完的玩家。 */
        val players = mutableSetOf<Uuid>()
    }

    /** 各張桌子正在收集的一頁。換頁時由新的一頁取代。 */
    private val collecting = mutableMapOf<Uuid, Collecting>()

    /** 還在等其他玩家看完的頁。 */
    val pending: List<Pending>
        get() = collecting.map { (tableId, current) -> Pending(tableId, current.panelId, current.page) }

    /**
     * 記下一位玩家看完一頁。
     *
     * @param tableId 牌桌。
     * @param panelId 結算面板。
     * @param page 第幾頁。
     * @param playerId 看完的玩家。
     */
    fun confirm(tableId: Uuid, panelId: Uuid, page: Int, playerId: Uuid) {
        val current = collecting[tableId]?.takeIf { it.panelId == panelId && it.page == page }
            ?: Collecting(panelId, page).also { collecting[tableId] = it }
        current.players += playerId
    }

    /**
     * 這張桌子的這一頁是否該看的玩家都看完了。
     *
     * @param tableId 牌桌。
     * @param required 要全部看完才換頁的玩家。沒有任何人時不換頁。
     * @return [required] 都看完了，可以換頁時為 true。
     */
    fun isComplete(tableId: Uuid, required: Set<Uuid>): Boolean = required.isNotEmpty() && collecting[tableId]?.players?.containsAll(required) == true

    /**
     * 清除一張桌子的記錄，例如已經換頁。
     *
     * @param tableId 牌桌。
     */
    fun forget(tableId: Uuid) {
        collecting -= tableId
    }

    /**
     * 還在等其他玩家看完的一頁。
     *
     * @property tableId 牌桌。
     * @property panelId 結算面板。
     * @property page 第幾頁。
     */
    data class Pending(val tableId: Uuid, val panelId: Uuid, val page: Int)
}
