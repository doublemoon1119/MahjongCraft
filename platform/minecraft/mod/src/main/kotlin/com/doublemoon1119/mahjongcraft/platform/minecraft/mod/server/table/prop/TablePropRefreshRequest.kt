package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop

import kotlin.uuid.Uuid

/**
 * 一張桌子合併後的桌面物件重擺請求。
 *
 * - 環境請求：桌子或桌面環境改變（例如桌子載入），以場地執行時的目前場次重擺。
 * - 擁有者請求：某一場要求的重擺（例如它的重擺失敗重試、等搜尋範圍就緒的延後），只在那一場仍是目前場次時重擺。
 *
 * @property tableId 桌子。
 * @property environment 是否有環境請求。
 * @property owners 提出擁有者請求的場次。
 */
data class TablePropRefreshRequest(val tableId: Uuid, val environment: Boolean, val owners: Set<Uuid>) {
    /**
     * 這個請求是否要把 [currentMatchId] 這一場重擺。
     *
     * @param currentMatchId 場地目前的場次。沒有對局時為 null。
     * @return 有環境請求或 [currentMatchId] 提出過請求時為 true。沒有對局時為 false。
     */
    fun drawsMatch(currentMatchId: Uuid?): Boolean = currentMatchId != null && (environment || currentMatchId in owners)

    /**
     * 只留下 [currentMatchId] 的擁有者請求。
     *
     * @param currentMatchId 場地目前的場次。沒有對局時為 null。
     * @return 留下的請求。環境請求與擁有者請求都沒有剩下時為 null。
     */
    fun keepingOwner(currentMatchId: Uuid?): TablePropRefreshRequest? {
        val kept = owners.filterTo(mutableSetOf()) { it == currentMatchId }
        return if (!environment && kept.isEmpty()) null else copy(owners = kept)
    }
}
