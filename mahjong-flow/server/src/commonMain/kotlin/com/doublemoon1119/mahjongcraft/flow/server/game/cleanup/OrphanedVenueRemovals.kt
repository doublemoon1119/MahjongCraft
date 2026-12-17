package com.doublemoon1119.mahjongcraft.flow.server.game.cleanup

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.OrphanedVenueRemoval
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.OrphanedVenueRemovalScope
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.UnavailableVenueWrite
import kotlin.uuid.Uuid

/**
 * 移除來源已不在的場地的權威內容，例如牌桌被拆掉，在持有場地寫入內一次交易完成：
 *
 * - [isSourceCurrent] 在交易內確認清理針對的來源仍在；不成立時不修改，回報 [OrphanedVenueRemoval.Stale]。
 * - 依 [scope] 移除房間或對局。移除還沒結束的對局時記錄以 [abortReasonId] 中止，被移除的那一場留下的資源交給
 *   [GamePresentationPublisher.clearRemovedMatch]，放開寫入之前恰好交出一次；清除失敗在返回前丟出。
 * - 之後同場地的寫入看到場地不可用，見 [UnavailableVenueWrite.CLEANUP]。
 *
 * @param venueId 場地。
 * @param scope 要移除的內容。
 * @param abortReasonId 移除還沒結束的對局時記錄的中止原因。
 * @param presentation 清除被移除的那一場留下的資源。
 * @param isSourceCurrent 清理針對的來源是否仍在；只讀取已發布資料，不阻塞也不寫入。
 * @return 結果。
 */
suspend fun AuthoritativeStateStore.removeOrphanedVenue(
    venueId: Uuid,
    scope: OrphanedVenueRemovalScope,
    abortReasonId: String,
    presentation: GamePresentationPublisher,
    isSourceCurrent: () -> Boolean,
): OrphanedVenueRemoval {
    var clear: RemovedMatchClear? = null
    val removal = writeVenue(venueId) { proof ->
        update(held = proof) { state ->
            if (!isSourceCurrent()) return@update AuthoritativeStateUpdate(state, OrphanedVenueRemoval.Stale)
            val room = state.rooms[venueId]
            val game = state.games[venueId]
            when {
                room == null && game == null -> AuthoritativeStateUpdate(state, OrphanedVenueRemoval.Empty)
                scope == OrphanedVenueRemovalScope.NONE -> AuthoritativeStateUpdate(state, OrphanedVenueRemoval.Retained)
                game != null && scope == OrphanedVenueRemovalScope.WAITING_ROOM -> AuthoritativeStateUpdate(state, OrphanedVenueRemoval.Retained)
                room != null -> AuthoritativeStateUpdate(
                    state = state.copy(rooms = state.rooms - venueId),
                    result = OrphanedVenueRemoval.Removed(game = false, playerIds = room.playerIds.toSet(), humanPlayerIds = room.humanPlayerIds.toSet()),
                    unavailableVenueWrite = UnavailableVenueWrite.CLEANUP,
                )
                else -> {
                    val removedGame = checkNotNull(game)
                    val removedMatchClear = RemovedMatchClear(presentation, venueId, removedGame.matchId).also { clear = it }
                    AuthoritativeStateUpdate(
                        state = state.copy(games = state.games - venueId),
                        afterReleased = removedMatchClear.afterReleased(),
                        unavailableVenueWrite = UnavailableVenueWrite.CLEANUP,
                        result = OrphanedVenueRemoval.Removed(
                            game = true,
                            playerIds = removedGame.tableState.players.map { it.id }.toSet(),
                            humanPlayerIds = removedGame.humanPlayerIds,
                        ),
                        historyDraftsByVenueId = if (removedGame.isMatchOver) {
                            emptyMap()
                        } else {
                            mapOf(venueId to listOf(HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.MatchAborted(abortReasonId))))
                        },
                    )
                }
            }
        }
    }
    clear?.rethrow()
    return removal
}

/**
 * 釋放 [removeOrphanedVenue] 移除的房間或對局中玩家的場地歸屬，保留每位玩家各自的條件釋放，見
 * [PlayerMembershipRepository.releaseIf]：場地仍沒有房間與對局、[isSourceCurrent] 仍成立時才釋放。
 *
 * @param store 確認場地仍沒有房間與對局。
 * @param venueId 場地。
 * @param playerIds 要釋放的玩家，見 [OrphanedVenueRemoval.Removed.playerIds]。
 * @param isSourceCurrent 清理針對的來源是否仍在；只讀取已發布資料，不阻塞也不寫入。
 * @return 全部釋放時為 true；條件在某位玩家釋放前不再成立時為 false，之後的玩家不釋放。
 */
internal suspend fun PlayerMembershipRepository.releaseRemovedVenueMemberships(
    store: AuthoritativeStateStore,
    venueId: Uuid,
    playerIds: Set<Uuid>,
    isSourceCurrent: () -> Boolean,
): Boolean {
    val isStillValid = {
        val current = store.state.value
        venueId !in current.rooms && venueId !in current.games && isSourceCurrent()
    }
    return playerIds.all { playerId -> releaseIf(playerId, venueId, isStillValid) }
}
