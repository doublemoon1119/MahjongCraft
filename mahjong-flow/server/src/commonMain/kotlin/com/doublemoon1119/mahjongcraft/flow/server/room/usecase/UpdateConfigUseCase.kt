package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomAdmissionState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomRosterChangePolicy
import com.doublemoon1119.mahjongcraft.flow.server.room.newKeys
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import kotlin.uuid.Uuid

/**
 * 更新房間配置的應用層用例。
 *
 * 僅允許房主修改房間規則配置。新規則不適用某位 AI 的策略時，在同一次寫入把那位 AI 改成新規則的預設策略。
 *
 * @property roomRepository 權威房間數據倉庫。
 * @property aiStrategies 判斷 AI 的策略是否適用新規則。
 * @property rosterPolicy 不讀取外部狀態的名冊位置限制。
 */
class UpdateConfigUseCase(
    private val roomRepository: RoomRepository,
    private val aiStrategies: RoomAiStrategies,
    private val rosterPolicy: RoomRosterChangePolicy = RoomRosterChangePolicy.UNRESTRICTED,
) {
    /**
     * 更新房間完整遊戲設定。
     *
     * @param roomId 房間 Uuid。
     * @param operatorId 發起請求的玩家 Uuid。
     * @param newConfig 新的規則與流程設定。
     * @param expectedInstanceId 只更新這個房間實例（[RoomAdmissionState.instanceId]）。房間已換成另一個實例時以
     *   [RoomError.RoomLayoutConflict] 拒絕，不寫入。null 時不限實例。
     * @return 更新配置的結果，成功時為 [UpdateConfigResult]，失敗時為 [RoomError]。
     */
    suspend operator fun invoke(
        roomId: Uuid,
        operatorId: Uuid,
        newConfig: GameConfig,
        expectedInstanceId: Uuid? = null,
    ): Outcome<UpdateConfigResult, RoomError> = update(roomId, operatorId, newConfig, expectedInstanceId)

    /** 以單次 repository 交易更新設定並同步 read side。 */
    private suspend fun update(
        roomId: Uuid,
        operatorId: Uuid,
        newConfig: GameConfig,
        expectedInstanceId: Uuid?,
    ): Outcome<UpdateConfigResult, RoomError> {
        val normalizedConfig = newConfig.withConsistentSpectatorVisibility()
        // 1. 以原子方式讀取房間、驗證權限並寫回，避免與其他房間操作產生競態
        return roomRepository.update(roomId) { room ->
            when {
                room == null -> room to Outcome.Error(RoomError.RoomNotFound(roomId))
                expectedInstanceId != null && room.admission.instanceId != expectedInstanceId ->
                    room to Outcome.Error(RoomError.RoomLayoutConflict(roomId))
                operatorId != room.hostId -> room to Outcome.Error(RoomError.NotHost(operatorId))
                room.playerIds.size > normalizedConfig.ruleConfig.maxPlayers ->
                    room to Outcome.Error(RoomError.RoomPlayerCountInvalid(roomId))
                else -> {
                    val replacements = if (room.gameConfig == normalizedConfig) {
                        emptyList()
                    } else {
                        aiStrategies.replacementsFor(normalizedConfig.ruleConfig, room.aiPlayerIds.associateWith(room.aiPlayerStrategyKeys::getValue))
                    }
                    val updatedRoom = if (room.gameConfig == normalizedConfig) {
                        room
                    } else {
                        room.copy(
                            gameConfig = normalizedConfig,
                            // 房主不參與準備集合，AI 房主也一樣。
                            readyPlayerIds = room.aiPlayerIds - room.hostId,
                            aiPlayerStrategyKeys = room.aiPlayerStrategyKeys + replacements.newKeys(),
                        )
                    }
                    if (!rosterPolicy.allows(room, updatedRoom)) {
                        return@update room to Outcome.Error(RoomError.RoomLayoutConflict(roomId))
                    }
                    updatedRoom to Outcome.Success(UpdateConfigResult(updatedRoom, previousConfig = room.gameConfig, strategyReplacements = replacements))
                }
            }
        }
    }

    /** 禁止在旁觀關閉時保留可公開所有手牌的矛盾設定。 */
    private fun GameConfig.withConsistentSpectatorVisibility(): GameConfig = if (
        flowConfig.spectatingPolicy == SpectatingPolicy.DISABLED &&
        flowConfig.spectatorHandVisibility != SpectatorHandVisibility.HIDDEN
    ) {
        copy(flowConfig = flowConfig.copy(spectatorHandVisibility = SpectatorHandVisibility.HIDDEN))
    } else {
        this
    }
}
