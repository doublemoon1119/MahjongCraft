@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import kotlin.uuid.Uuid

/**
 * 一個場地在同一份權威狀態中的對局與房間。對局轉回房間在同一次交易中完成，所以同一份狀態不會兩者都有或只讀到一半。
 *
 * @property game 場地的對局。沒有時為 null。
 * @property room 場地的房間。沒有時為 null。
 * @property readyGame 對局可以接受下一個操作時為那一局，見 [isGameReady]。
 */
internal data class VenueSnapshot(val game: Game?, val room: Room?, val readyGame: Game?) {
    /** 對局的場次。沒有對局時為 null。 */
    val matchId: Uuid? get() = game?.matchId

    /** 對局已經結束、等著回到房間：結束與排定回房在同一次寫入記下。 */
    val returnPending: Boolean get() = game?.pendingTransition == PendingGameTransition.ReturnToRoom

    override fun toString(): String = when {
        game != null -> "match ${game.matchId} (over ${game.isMatchOver}, pending ${game.pendingTransition})"
        room != null -> "room ${room.admission.instanceId} (last match ${room.lastMatchId})"
        else -> "no game or room"
    }

    /** 建立快照。 */
    companion object {
        /**
         * 從一份權威狀態取出場地。
         *
         * @param state 權威狀態。
         * @param venueId 場地識別碼。
         * @param presentationBusy 場地是否在播演出。
         * @return 快照。
         */
        fun of(state: AuthoritativeStateSnapshot, venueId: Uuid, presentationBusy: Boolean): VenueSnapshot {
            val game = state.games[venueId]
            val room = state.rooms[venueId]
            val ready = game?.takeIf { !it.isMatchOver && it.pendingTransition == null && !presentationBusy }
            return VenueSnapshot(game = game, room = room, readyGame = ready)
        }

        /**
         * 讀一個場地目前的樣子。只在伺服器主執行緒上呼叫。
         *
         * - 對局與房間取自同一份權威狀態。
         * - 讀完狀態後對局又換了一份時，視為還在播演出：下一次讀取會看到新的那份。
         *
         * @param services 場地所屬存檔的伺服器端服務。
         * @param venueId 場地識別碼。
         * @return 快照。
         */
        fun read(services: WorldEntryServices, venueId: Uuid): VenueSnapshot {
            val state = services.authoritativeStore.state.value
            val busy = services.presentationBusyTracker.isBusy(venueId)
            val changed = services.authoritativeStore.state.value.games[venueId] !== state.games[venueId]
            return of(state = state, venueId = venueId, presentationBusy = busy || changed)
        }
    }
}
