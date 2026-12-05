package com.doublemoon1119.mahjongcraft.testing.flow.common.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.service.GameEventPublisher
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RIICHI_GAME_ACTION
import kotlin.uuid.Uuid

/**
 * 供測試使用的 [GameEventPublisher] 模擬實作。
 *
 * 紀錄所有發送出的對局事件通知，以便在單元測試中驗證業務邏輯是否正確向特定玩家發送了特定動作。
 */
class FakeGameEventPublisher : GameEventPublisher {
    /**
     * 依發送順序紀錄的事件列表。
     *
     * Key: Triple(對局ID, 接收者ID, 執行者ID)
     */
    private val notifications = mutableMapOf<Triple<Uuid, Uuid, Uuid>, MutableList<GameAction>>()

    override suspend fun publish(gameId: Uuid, targetPlayerId: Uuid, actorId: Uuid, action: GameAction) {
        notifications.getOrPut(Triple(gameId, targetPlayerId, actorId)) { mutableListOf() }.add(action)
    }

    /** 測試替身只將事件逐一記錄給 [seatedPlayerIds] 中的玩家，不會另行查找或模擬在場玩家以外的旁觀者。 */
    override suspend fun publishToAllObservers(gameId: Uuid, seatedPlayerIds: Collection<Uuid>, actorId: Uuid, action: GameAction) {
        seatedPlayerIds.forEach { targetPlayerId -> publish(gameId, targetPlayerId, actorId, action) }
    }

    /** 測試替身把 [GameAction.MatchEnded] 逐一記錄給 [seatedPlayerIds] 中的玩家，不檢查場次。 */
    override suspend fun publishMatchEnded(gameId: Uuid, matchId: Uuid, seatedPlayerIds: Collection<Uuid>, actorId: Uuid) {
        publishToAllObservers(gameId, seatedPlayerIds, actorId, GameAction.MatchEnded)
    }

    /**
     * 取得特定玩家最後一次收到的事件動作。
     *
     * - 同一組 (gameId, targetPlayerId, actorId) 收到多次通知時，只回傳最後一次。例如立直宣告會依序廣播
     *   [RIICHI_GAME_ACTION] 與 [GameAction.Discard]。
     * - 需要驗證完整順序時，改用 [getNotifiedActions]。
     *
     * @param gameId 對局 Uuid。
     * @param targetPlayerId 接收通知的玩家 Uuid。
     * @param actorId 發生事件的執行者 Uuid。
     * @return 該事件的 [GameAction]，若無紀錄則回傳 null。
     */
    fun getNotifiedAction(
        gameId: Uuid,
        targetPlayerId: Uuid,
        actorId: Uuid,
    ): GameAction? = notifications[Triple(gameId, targetPlayerId, actorId)]?.lastOrNull()

    /**
     * 獲取特定玩家依發送順序收到的所有事件動作內容。
     *
     * @param gameId 對局 Uuid。
     * @param targetPlayerId 接收通知的玩家 Uuid。
     * @param actorId 發生事件的執行者 Uuid。
     * @return 依發送順序排列的 [GameAction] 列表，若無紀錄則為空列表。
     */
    fun getNotifiedActions(
        gameId: Uuid,
        targetPlayerId: Uuid,
        actorId: Uuid,
    ): List<GameAction> = notifications[Triple(gameId, targetPlayerId, actorId)].orEmpty()
}
