package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.TableSourceService
import kotlin.uuid.Uuid

/**
 * 讀檔時已結束、還沒回房的場次。桌子這次執行期第一次可用時，由 [TableSourceService] 決定是否重新排出整場結算面板。
 * 只在伺服器主執行緒呼叫。
 *
 * - 開始 session 時（[start]）記下每個這樣的場地與場次，並各取得一張屬於該場的忙碌 lease：回房要等呈現空閒，所以在補排或放棄之前
 *   不會回房。
 * - 取出（[take]）只有一次，在桌子可用時進行：場次仍是記下的那一場時交出 lease，由呼叫端在補排的呈現工作加入之後完成；
 *   場地已沒有對局或換成別場時當場完成。
 * - 桌子一直沒有可用時記錄留到 session 結束。lease 只在場次仍是場地目前的場次時讓桌子忙碌，而場地不可用期間本來就不會回房。
 * - 結束 session 時（[clear]）完成所有 lease 並清空。
 *
 * @property busyTracker 取得讓回房等待的忙碌 lease。
 */
class MatchSettlementReplays(private val busyTracker: TablePresentationBusyTracker) {
    /**
     * 一個還沒決定的場地。
     *
     * @property matchId 讀檔時已結束的場次。
     * @property lease 讓回房等待的忙碌 lease。
     */
    private class Pending(val matchId: Uuid, val lease: TablePresentationBusyTracker.PendingLease)

    /** 以場地索引、還沒決定的場地。 */
    private val pending = mutableMapOf<Uuid, Pending>()

    /**
     * 記下讀到的對局中已結束、有終局結果的場次，取代之前的記錄。
     *
     * @param games 讀檔後的對局。
     */
    fun start(games: Collection<Game>) {
        clear()
        games.filter { it.isMatchOver && it.matchResult != null }.forEach { game ->
            pending[game.id] = Pending(game.matchId, busyTracker.beginPending(game.id, game.matchId, OPERATION))
        }
    }

    /**
     * 取出場地的記錄。
     *
     * @param venueId 場地。
     * @param matchId 場地目前的場次。場地沒有對局時為 null。
     * @return 記下的場次就是 [matchId] 時為它的 lease，呼叫端負責完成。沒有記錄或場次不同時為 null。
     */
    fun take(venueId: Uuid, matchId: Uuid?): TablePresentationBusyTracker.PendingLease? {
        val entry = pending.remove(venueId) ?: return null
        if (entry.matchId == matchId) return entry.lease
        entry.lease.complete()
        return null
    }

    /** 完成所有 lease 並清空。 */
    fun clear() {
        pending.values.forEach { it.lease.complete() }
        pending.clear()
    }

    /** 診斷名稱。 */
    private companion object {
        /** 忙碌 lease 的工作名稱。 */
        const val OPERATION = "match settlement replay"
    }
}
