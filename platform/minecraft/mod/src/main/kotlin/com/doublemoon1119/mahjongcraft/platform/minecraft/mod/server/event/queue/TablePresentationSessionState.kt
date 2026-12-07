package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

/**
 * 呈現佇列在處置與致命錯誤時清理的 session 呈現狀態，例如忙碌標記、開局狀態與桌面物件的重擺債務。
 *
 * 除了 [hasRepairDebt] 之外，每個方法都在持有佇列效果鎖時呼叫，各步驟由佇列隔離失敗。
 *
 * @param W 呈現佇列擷取的伺服器執行緒型別。
 */
interface TablePresentationSessionState<W : PresentationServerThread> {
    /**
     * 清除 session 呈現狀態的單位。正常停機與世界處置時呼叫；可以在任何執行緒呼叫。
     *
     * @return 依序執行的清除單位與診斷名稱。佇列逐一執行，一個單位失敗不影響後面的單位。
     */
    fun clearSession(): List<Pair<String, () -> Unit>>

    /**
     * 世界仍在運作時的呈現拆除。只在擷取的伺服器執行緒、致命錯誤退休時呼叫。
     *
     * @return 依序執行的拆除單位與診斷名稱。每個單位開始前，佇列確認世界沒有被放棄。
     */
    fun fatalTeardown(): List<Pair<String, () -> Unit>>

    /** 是否還欠桌面物件的重擺。只在伺服器執行緒、取得效果鎖之前呼叫，只讀取。 */
    fun hasRepairDebt(): Boolean

    /**
     * 重試一次欠下的重擺。致命錯誤退休後，佇列在每個 tick 結束取得效果鎖、確認仍允許修復之後呼叫。
     *
     * @param world 退休的 session 擷取的伺服器。
     */
    fun repair(world: W)
}
