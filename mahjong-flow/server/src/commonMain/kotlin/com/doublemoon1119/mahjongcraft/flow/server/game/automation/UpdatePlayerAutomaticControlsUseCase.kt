package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.forcedAutomaticControlIds
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.module.internal.requireValidAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import kotlin.uuid.Uuid

/**
 * 以 revision 保護的原子操作替換單一玩家在目前這一局啟用的自動操作集合。
 *
 * 本用例只接受完整集合，並在同一次 [GameRepository.updateGame] 中完成成員、場次、規則支援清單及 revision
 * 驗證。呼叫端必須以可信任的連線身分提供 `playerId`，不得採用提交內容自行宣稱的玩家 ID。
 *
 * @property gameRepository 權威對局資料倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心，用於取得支援的自動操作 ID。
 */
class UpdatePlayerAutomaticControlsUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
) {
    /**
     * 嘗試將 [playerId] 的本局控制替換成 [enabledControlIds]。
     *
     * @param gameId 對局識別碼。
     * @param playerId 由可信任呼叫邊界確認的玩家識別碼。
     * @param expectedMatchId 提交草稿所依據的場次。不是目前那一場時回覆過期，附目前快照。
     * @param expectedRevision 提交草稿所依據的權威 revision。
     * @param enabledControlIds 欲啟用的完整控制 ID 集合。
     * @param onChanged 集合實際改變並被採用時，以對局與這一場的場次呼叫，例如登記這一場的推進。在仍持有場地寫入時同步呼叫，
     *   不會因呼叫端之後被取消而遺漏；未改變、過期、被拒或無法提供時不呼叫。
     * @return 權威更新結果，包含接受、版本過期、拒絕或無法提供狀態的情況。
     * @throws IllegalStateException 實際變更時 revision 已用完。對局不改變。
     */
    suspend operator fun invoke(
        gameId: Uuid,
        playerId: Uuid,
        expectedMatchId: Uuid,
        expectedRevision: Long,
        enabledControlIds: Set<String>,
        onChanged: (gameId: Uuid, matchId: Uuid) -> Unit = { _, _ -> },
    ): UpdatePlayerAutomaticControlsResult = gameRepository.updateGame(
        gameId = gameId,
        afterReleased = { adopted, result ->
            if (adopted != null && result is UpdatePlayerAutomaticControlsResult.Accepted && result.changed) {
                { onChanged(gameId, adopted.matchId) }
            } else {
                null
            }
        },
    ) { game ->
        if (game == null) {
            return@updateGame null to UpdatePlayerAutomaticControlsResult.Unavailable(
                reason = AutomaticControlUpdateUnavailableReason.GAME_NOT_FOUND,
            )
        }
        if (game.isMatchOver) {
            return@updateGame game to UpdatePlayerAutomaticControlsResult.Unavailable(
                reason = AutomaticControlUpdateUnavailableReason.MATCH_OVER,
            )
        }
        if (game.tableState.players.none { player -> player.id == playerId }) {
            return@updateGame game to UpdatePlayerAutomaticControlsResult.Rejected(
                reason = AutomaticControlUpdateRejection.PLAYER_NOT_IN_GAME,
            )
        }

        val module = moduleRegistry.getModule(game.tableState.config)
        val supportedControlIds = module.getSupportedAutomaticControlIds()
        requireValidAutomaticControlIds(supportedControlIds)
        // 規則強制打開的控制不寫進玩家的選擇；玩家送來的集合有沒有它都照原樣保存。
        val forcedControlIds = game.forcedAutomaticControlIds(playerId, module)
        val currentSnapshot = game.automaticControlSnapshotFor(playerId, module.id, supportedControlIds, forcedControlIds)
        // 草稿屬於同桌的另一場時，它的控制與 revision 都不適用於這一場。
        if (expectedMatchId != game.matchId) {
            return@updateGame game to UpdatePlayerAutomaticControlsResult.Stale(currentSnapshot)
        }

        if (enabledControlIds.any { controlId -> !NamespacedId.isValid(controlId) }) {
            return@updateGame game to UpdatePlayerAutomaticControlsResult.Rejected(
                reason = AutomaticControlUpdateRejection.INVALID_CONTROL_ID,
                snapshot = currentSnapshot,
            )
        }
        if (enabledControlIds.any { controlId -> controlId !in supportedControlIds }) {
            return@updateGame game to UpdatePlayerAutomaticControlsResult.Rejected(
                reason = AutomaticControlUpdateRejection.UNSUPPORTED_CONTROL_ID,
                snapshot = currentSnapshot,
            )
        }
        if (expectedRevision != game.automaticControlRevision) {
            return@updateGame game to UpdatePlayerAutomaticControlsResult.Stale(currentSnapshot)
        }

        val currentEnabledIds = game.enabledAutomaticControlIdsByPlayerId[playerId].orEmpty()
        if (currentEnabledIds == enabledControlIds) {
            return@updateGame game to UpdatePlayerAutomaticControlsResult.Accepted(currentSnapshot, changed = false)
        }

        val updatedByPlayerId = game.enabledAutomaticControlIdsByPlayerId.toMutableMap().apply {
            if (enabledControlIds.isEmpty()) remove(playerId) else put(playerId, enabledControlIds.toSet())
        }
        val updatedGame = game.copy(
            enabledAutomaticControlIdsByPlayerId = updatedByPlayerId,
            automaticControlRevision = game.nextAutomaticControlRevision(),
        )
        updatedGame to UpdatePlayerAutomaticControlsResult.Accepted(
            snapshot = updatedGame.automaticControlSnapshotFor(playerId, module.id, supportedControlIds, forcedControlIds),
            changed = true,
        )
    }
}
