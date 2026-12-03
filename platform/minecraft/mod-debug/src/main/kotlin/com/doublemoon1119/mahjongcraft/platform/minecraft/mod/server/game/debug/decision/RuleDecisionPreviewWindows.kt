package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.decision

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.uuid.Uuid

/**
 * 記錄各牌桌最近一次開啟的開發用規則選擇預覽視窗。
 *
 * - 記錄只在記憶體；伺服器重新載入後不記得先前開啟的預覽。
 * - 可由多個指令同時讀寫。登記依開啟順序（[nextOpeningOrder]）取捨，較早開啟卻較晚登記的視窗不會蓋掉較新的記錄。
 * - 取消時讀到的記錄不保證仍是權威對局中開著的視窗，關閉前要在寫入交易內核對。
 */
internal class RuleDecisionPreviewWindows {
    private val openingOrder = AtomicLong()
    private val entriesByTableId = ConcurrentHashMap<Uuid, Entry>()

    /**
     * 取得下一個開啟順序。在建立預覽視窗的權威寫入交易內呼叫，順序才與實際開啟的先後一致。
     *
     * @return 遞增的開啟順序。
     */
    fun nextOpeningOrder(): Long = openingOrder.incrementAndGet()

    /**
     * 登記 [tableId] 開啟的預覽視窗。記錄中已有更晚開啟的視窗時不登記。
     *
     * @param tableId 牌桌識別碼。
     * @param windowId 預覽視窗的身分。
     * @param order 建立這個視窗時取得的開啟順序。
     */
    fun opened(tableId: Uuid, windowId: Uuid, order: Long) {
        entriesByTableId.merge(tableId, Entry(order, windowId)) { current, new -> if (new.order > current.order) new else current }
    }

    /**
     * 取得記錄中 [tableId] 的預覽視窗。
     *
     * @param tableId 牌桌識別碼。
     * @return 記錄中的預覽視窗身分。沒有記錄或已標記關閉時為 null。
     */
    fun latest(tableId: Uuid): Uuid? = entriesByTableId[tableId]?.windowId

    /**
     * 把已關閉的預覽視窗標記為關閉。記錄已換成其他視窗時保留記錄；仍保留開啟順序，之後較早開啟的視窗不會再被登記。
     *
     * @param tableId 牌桌識別碼。
     * @param windowId 已關閉的預覽視窗。
     */
    fun closed(tableId: Uuid, windowId: Uuid) {
        entriesByTableId.computeIfPresent(tableId) { _, entry -> if (entry.windowId == windowId) entry.copy(windowId = null) else entry }
    }

    /**
     * 一張牌桌的記錄。
     *
     * @property order 記錄中視窗的開啟順序。
     * @property windowId 記錄中的預覽視窗身分。已標記關閉時為 null；視窗也可能已由其他流程關閉。
     */
    private data class Entry(val order: Long, val windowId: Uuid?)
}
