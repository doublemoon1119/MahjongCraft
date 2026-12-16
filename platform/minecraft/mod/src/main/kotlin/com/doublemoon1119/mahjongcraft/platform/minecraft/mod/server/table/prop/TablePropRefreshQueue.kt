package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop

import kotlin.uuid.Uuid

/**
 * 收集桌面物件重擺的請求。
 *
 * - 請求只保存桌子與請求的來源，不直接呼叫呈現器。消費者在伺服器主執行緒確認位置與搜尋範圍可用後，才向呈現器要求重擺。
 * - 同一桌的待處理請求合併成一筆：記著有沒有環境請求，以及提出擁有者請求的場次，彼此不取代，見 [TablePropRefreshRequest]。
 * - 只收目前 session 的請求。
 */
class TablePropRefreshQueue {
    /** 目前接收請求的伺服器 session 與其待處理桌子。 */
    private var active: Session? = null

    /**
     * 開始接收新的伺服器 session 請求。
     *
     * @param server 要接收請求的伺服器。
     */
    @Synchronized
    fun startSession(server: Any) {
        active = Session(server)
    }

    /**
     * 停止接收指定 session 的請求並清除尚未消費的桌子。
     *
     * @param server 要停止的伺服器。
     */
    @Synchronized
    fun stopSession(server: Any) {
        if (active?.server === server) active = null
    }

    /**
     * 登記桌子的環境請求，例如桌子載入。
     *
     * @param server 產生請求的伺服器。
     * @param tableId 桌子。
     */
    @Synchronized
    fun enqueue(server: Any, tableId: Uuid) {
        pendingOf(server, tableId)?.environment = true
    }

    /**
     * 登記 [matchId] 這一場對桌子的重擺請求。
     *
     * @param server 產生請求的伺服器。
     * @param tableId 桌子。
     * @param matchId 提出請求的場次。
     */
    @Synchronized
    fun enqueueOwned(server: Any, tableId: Uuid, matchId: Uuid) {
        pendingOf(server, tableId)?.owners?.add(matchId)
    }

    /**
     * 把取出後還不能執行的請求原樣放回，與期間新加入的請求合併。
     *
     * @param server 產生請求的伺服器。
     * @param request 放回的請求。
     */
    @Synchronized
    fun requeue(server: Any, request: TablePropRefreshRequest) {
        val pending = pendingOf(server, request.tableId) ?: return
        if (request.environment) pending.environment = true
        pending.owners += request.owners
    }

    /**
     * 取出目前 session 的待處理請求。
     *
     * @param server 要消費請求的伺服器。
     * @return 每張桌子一筆合併後的請求，依第一次登記的順序。
     */
    @Synchronized
    fun drain(server: Any): List<TablePropRefreshRequest> {
        val session = active?.takeIf { it.server === server } ?: return emptyList()
        return session.pending.map { (tableId, pending) -> TablePropRefreshRequest(tableId, pending.environment, pending.owners.toSet()) }
            .also { session.pending.clear() }
    }

    /**
     * 查詢目前 session 是否有待處理請求。
     *
     * @param server 要查詢的伺服器。
     * @return 有待處理桌子時為 `true`。
     */
    @Synchronized
    fun hasPending(server: Any): Boolean = active?.let { it.server === server && it.pending.isNotEmpty() } == true

    /**
     * 目前 session 中這張桌子的待處理紀錄，沒有時建立。
     *
     * @param server 產生請求的伺服器。
     * @param tableId 桌子。
     * @return 待處理紀錄。不是目前 session 時為 null。
     */
    private fun pendingOf(server: Any, tableId: Uuid): PendingRefresh? = active?.takeIf { it.server === server }?.pending?.getOrPut(tableId) { PendingRefresh() }

    /**
     * 一張桌子待處理的請求。
     *
     * @property environment 是否有環境請求。
     * @property owners 提出擁有者請求的場次。
     */
    private class PendingRefresh(var environment: Boolean = false, val owners: MutableSet<Uuid> = linkedSetOf())

    /**
     * 一次伺服器 session 的請求狀態。
     *
     * @property server 用身分比對的 session token。
     * @property pending 各桌待處理的請求，依第一次登記的順序。
     */
    private class Session(
        val server: Any,
        val pending: LinkedHashMap<Uuid, PendingRefresh> = linkedMapOf(),
    )
}
