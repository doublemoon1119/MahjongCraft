package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/**
 * 仍有效的投擲：骰子與點數面板只在所屬投擲仍有效時顯示。
 *
 * - 每一次投擲一個隨機識別碼，在擺出骰子之前登記。
 * - 正式開局的投擲記下場地與場次，只在那一場仍是場地目前的場次（讀 [currentMatch]）時有效；換場或回到等待室後立即無效，
 *   不必等開局退休讓它無效。
 * - 正式投擲被明確作廢時記下場地，[drainRetiredVenues] 取出後由已載入實體的登記立即重新判斷那個場地的實體。
 * - 正式開局的投擲與開發工具預覽的投擲分開登記：清除開局狀態時只讓正式投擲無效，預覽由自己的清除處理。
 * - 一個伺服器 session 一份。新的 session 從空的開始，所以伺服器重開後舊投擲一律無效。
 * - 登記與移除在伺服器執行緒；實體在自己的 tick 查詢。
 *
 * @property currentMatch 讀已發布的權威狀態中場地目前的場次。場地沒有對局時為 null。
 */
class ActiveDiceRolls(private val currentMatch: (Uuid) -> Uuid?) {
    /** 正式開局仍有效的投擲與它所屬的場地與場次。 */
    private val formal = ConcurrentHashMap<Uuid, FormalRoll>()

    /** 正式投擲被明確作廢、還沒被取出的場地。 */
    private val retiredVenues: MutableSet<Uuid> = ConcurrentHashMap.newKeySet()

    /** 開發工具預覽仍有效的投擲。 */
    private val preview: MutableSet<Uuid> = ConcurrentHashMap.newKeySet()

    /**
     * 登記一次正式開局的投擲。
     *
     * @param rollKey 投擲識別碼。
     * @param tableId 投擲所在的場地。
     * @param matchId 投擲所屬的場次。
     */
    fun registerFormal(rollKey: Uuid, tableId: Uuid, matchId: Uuid) {
        formal[rollKey] = FormalRoll(tableId, matchId)
    }

    /**
     * 登記一次開發工具預覽的投擲，再以它的識別碼執行 [setup]（生成預覽並排定清除）。
     *
     * - [setup] 丟出例外時先移除這次登記再往外拋：清除還沒有排定，沒有人會讓它無效。
     * - [setup] 成功後由它排定的清除負責讓這次投擲無效。
     *
     * @param T [setup] 的結果。
     * @param setup 收到投擲識別碼，生成預覽並排定清除。
     * @return [setup] 的結果。
     */
    fun <T> registerPreview(setup: (rollKey: Uuid) -> T): T {
        val rollKey = Uuid.random()
        preview += rollKey
        return try {
            setup(rollKey)
        } catch (failure: Exception) {
            invalidate(rollKey)
            throw failure
        }
    }

    /**
     * 讓一次投擲無效。之後它的骰子與點數面板在下一次實體 tick 移除。
     *
     * @param rollKey 投擲識別碼。
     */
    fun invalidate(rollKey: Uuid) {
        formal.remove(rollKey)?.let { retiredVenues += it.tableId }
        preview -= rollKey
    }

    /** 讓全部正式開局的投擲無效，預覽的投擲不受影響。 */
    fun invalidateFormal() {
        formal.keys.toList().forEach { rollKey -> formal.remove(rollKey)?.let { retiredVenues += it.tableId } }
    }

    /**
     * 取出正式投擲被明確作廢的場地，並清空紀錄。
     *
     * @return 從上次取出後有正式投擲被作廢的場地。
     */
    fun drainRetiredVenues(): Set<Uuid> = retiredVenues.toSet().also { retiredVenues.removeAll(it) }

    /**
     * 投擲是否仍有效。
     *
     * @param rollKey 投擲識別碼。
     * @return 仍有效時為 true。
     */
    fun isActive(rollKey: Uuid): Boolean = rollKey in preview || formal[rollKey]?.let { currentMatch(it.tableId) == it.matchId } == true

    /**
     * 正式投擲所屬的場地與場次。
     *
     * @property tableId 場地。
     * @property matchId 場次。
     */
    private data class FormalRoll(val tableId: Uuid, val matchId: Uuid)
}
