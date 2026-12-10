package com.doublemoon1119.mahjongcraft.flow.server.state

/**
 * 接收權威狀態的存檔目標，例如平台的世界存檔容器。每個執行階段至多安裝一個，見 [AuthoritativeStateStore.installSaveTarget]。
 *
 * 交接分兩步：
 * - [prepare] 在發布許可之外準備完整的存檔內容，可以花時間，但不得掛起、不得呼叫 store。
 * - [PreparedAuthoritativeSave.publish] 在發布許可內、權威狀態指派之前執行，只做一次不會因內容衝突而失敗的設定與標記待保存。
 */
fun interface AuthoritativeStateSaveTarget {
    /**
     * 依即將採用的狀態準備存檔內容。
     *
     * @param snapshot 即將採用的完整權威狀態。
     * @return 準備好的存檔內容。
     */
    fun prepare(snapshot: AuthoritativeStateSnapshot): PreparedAuthoritativeSave
}
