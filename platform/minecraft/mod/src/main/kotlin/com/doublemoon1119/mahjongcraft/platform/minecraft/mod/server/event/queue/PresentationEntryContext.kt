package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

/**
 * 呈現項目的本體可用的環境。世界與共享呈現狀態的每一段寫入都要經 [effect] 或 [cleanup]。
 *
 * - 區塊不能掛起，執行期間持有佇列的效果鎖；世界被處置時，處置者等區塊結束才推進。
 * - 條件只讀取狀態，不寫入、不觸發處置。條件成立之後佇列再確認一次尚未截止，才執行區塊。
 * - 在伺服器執行緒上，處置者已開始取得效果鎖時不執行，直接回傳 false。
 * - 區塊使用的伺服器、世界與桌子位置一律來自 [world]，不經任何 holder 查詢。
 *
 * @param W 擷取的伺服器執行緒型別。
 */
interface PresentationEntryContext<W : PresentationServerThread> {
    /** 項目所屬 session 擷取的伺服器。 */
    val world: W

    /** 診斷用的項目名稱。 */
    val operation: String

    /**
     * 產生新的效果。佇列已關閉或已截止，或 [condition] 不成立時不執行。
     *
     * @param condition 取得效果鎖之後確認的唯讀條件，例如場地仍是這一場。
     * @param block 不掛起的寫入。
     * @return 已執行時為 true。
     */
    fun effect(condition: () -> Boolean = { true }, block: () -> Unit): Boolean

    /**
     * 收尾自己產生的效果，例如清除自己生成的骰子。佇列已關閉但尚未截止時仍執行；必須在伺服器執行緒呼叫。
     *
     * @param condition 取得效果鎖之後確認的唯讀條件，例如這個項目仍是資源的確切擁有者。
     * @param block 不掛起的收尾。
     * @return 已執行時為 true。
     */
    fun cleanup(condition: () -> Boolean = { true }, block: () -> Unit): Boolean
}
