package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueWriteProof
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 設定「是否自動整理手牌」偏好（[HandSortPreferenceStore]）。啟用時，若玩家目前正坐在進行中對局且沒有尚未決定的摸牌，會立即整理
 * 並以這位玩家整理手牌（[TableStepEvent.HandsSorted]）的一步重新呈現手牌，不用等到下一次摸牌／打牌才生效。停用時只更新偏好，不會立即改變目前手牌順序。
 *
 * 若玩家手上還有一張尚未決定的摸牌（`Hand.lastDrawn != null`），這次先不整理——`Hand.organize` 會把
 * `lastDrawn` 併入排序結果，在玩家還沒決定要不要留下這張牌之前這麼做會打斷現有「摸牌獨立顯示」的
 * 呈現設計，等下一次真正呼叫 `organize()` 的時機點（打牌／鳴牌後）自然套用即可。
 *
 * 與同桌其他寫入的先後：
 * - 玩家屬於某個場地（房間或對局，見 [PlayerMembershipRepository]）時，偏好的更新與立即整理都在持有那個場地的寫入時進行，
 *   所以排在前面的寫入讀到舊值，排在後面的讀到新值。
 * - 持有之後發現玩家已不在那個場地，而歸屬已換到另一個場地時，改到新的場地再做一次。
 * - 玩家不屬於任何場地時直接更新偏好，之後再找一次場地；這時已加入的話改走持有寫入的路徑，不會錯過立即整理。
 *
 * @property gameRepository 權威對局資料倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心，用於取得手牌排序規則。
 * @property preferenceStore 玩家自動理牌偏好儲存。
 * @property presentationPublisher 對局呈現更新觸發器。
 * @property store 取得場地寫入與讀取房間成員的權威狀態。
 * @property memberships 玩家目前所屬的場地。
 */
class SetHandSortPreferenceUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val preferenceStore: HandSortPreferenceStore,
    private val presentationPublisher: GamePresentationPublisher,
    private val store: AuthoritativeStateStore,
    private val memberships: PlayerMembershipRepository,
) {
    /**
     * 依 [mode] 更新 [enabled] 偏好。
     *
     * - 重連恢復只更新暫存值。
     * - 玩家主動啟用時，目前手牌可安全整理才立即整理並重新發布。
     * - 停用不會整理手牌。
     *
     * 重連可能發生在開局發牌尚未呈現完時。若誤當成 [HandSortPreferenceUpdateMode.USER_CHANGE]，重新發布手牌會打斷
     * 尚未完成的開局發牌呈現。
     *
     * @param playerId 更新偏好的玩家識別碼。
     * @param enabled 是否啟用自動整理。
     * @param mode 更新來源及允許套用的方式。
     */
    suspend operator fun invoke(
        playerId: Uuid,
        enabled: Boolean,
        mode: HandSortPreferenceUpdateMode,
    ) {
        var venueId = memberships.getVenueId(playerId)
        if (venueId == null) {
            preferenceStore.set(playerId, enabled)
            venueId = memberships.getVenueId(playerId) ?: return
        }
        while (true) {
            val held = venueId ?: return
            val member = store.writeVenue(held) { proof -> applyHolding(held, playerId, enabled, mode, proof) }
            if (member) return
            val current = memberships.getVenueId(playerId)
            if (current == null || current == held) {
                // 已不屬於任何場地，或成員資料與場地狀態不一致：只記錄偏好，不整理任何牌桌。
                preferenceStore.set(playerId, enabled)
                return
            }
            venueId = current
        }
    }

    /**
     * 持有 [venueId] 的寫入時，玩家仍屬於這個場地才更新偏好；坐在這個場地的對局中時依 [mode] 立即整理手牌。
     * 玩家已離開時不更新，讓玩家新場地上較早排入的寫入仍看到原本的偏好。
     *
     * @param venueId 持有寫入的場地。
     * @param playerId 更新偏好的玩家。
     * @param enabled 是否啟用自動整理。
     * @param mode 更新來源及允許套用的方式。
     * @param proof 場地的寫入證明。
     * @return 玩家仍屬於這個場地時為 true。
     */
    private suspend fun applyHolding(
        venueId: Uuid,
        playerId: Uuid,
        enabled: Boolean,
        mode: HandSortPreferenceUpdateMode,
        proof: VenueWriteProof,
    ): Boolean {
        val seated = gameRepository.getTableState(venueId)?.players?.any { it.id == playerId } == true
        if (!seated) {
            val inRoom = store.snapshot().rooms[venueId]?.playerIds?.contains(playerId) == true
            if (inRoom) preferenceStore.set(playerId, enabled)
            return inRoom
        }
        preferenceStore.set(playerId, enabled)
        if (mode == HandSortPreferenceUpdateMode.RESTORE || !enabled) return true
        sortHolding(venueId, playerId, proof)
        return true
    }

    /**
     * 持有 [gameId] 的寫入時整理玩家手牌，並以整理後的桌況重新呈現這個座位。
     *
     * @param gameId 玩家所在的對局。
     * @param playerId 整理手牌的玩家。
     * @param proof 場地的寫入證明。
     */
    private suspend fun sortHolding(gameId: Uuid, playerId: Uuid, proof: VenueWriteProof) {
        // 手牌已經整齊、寫入沒有改變時也重新呈現這個座位。這一步宣告這位玩家整理了手牌，先前直接補進、還沒理過的牌一起收進手牌。
        val present: (Game?, TableState?) -> (() -> Unit)? = { game, newState ->
            if (game == null || newState == null) {
                null
            } else {
                {
                    presentationPublisher.publishTableSteps(
                        gameId = gameId,
                        matchId = game.matchId,
                        openingGeneration = game.openingGeneration,
                        steps = listOf(TableStep(newState, listOf(TableStepEvent.HandsSorted(setOf(playerId))))),
                    )
                }
            }
        }
        gameRepository.updateConcluding(gameId = gameId, afterReleased = present, afterUnchanged = present, held = proof) { state ->
            val player = state?.players?.firstOrNull { it.id == playerId }
            if (state == null || player == null || player.hand.lastDrawn != null) {
                state to null
            } else {
                val module = moduleRegistry.getModule(state.config)
                val organizedPlayer = player.copy(hand = player.hand.organize(module.tileOrder))
                val updatedState = state.copy(players = state.players.map { if (it.id == playerId) organizedPlayer else it })
                updatedState to updatedState
            }
        }
    }
}
