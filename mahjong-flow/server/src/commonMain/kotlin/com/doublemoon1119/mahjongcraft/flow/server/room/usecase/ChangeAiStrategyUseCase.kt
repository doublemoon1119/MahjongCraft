package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomAdmissionState
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import kotlin.uuid.Uuid

/**
 * 替房間內既有 AI 玩家更換策略的應用層用例。
 *
 * - 只更新 [Room.aiPlayerStrategyKeys]，不影響成員清單或準備狀態。
 * - 換成相同的策略不寫入。
 *
 * @property roomRepository 權威房間數據倉庫。
 * @property aiStrategies 確認 AI 策略已登記，而且適用房間的規則。
 */
class ChangeAiStrategyUseCase(
    private val roomRepository: RoomRepository,
    private val aiStrategies: RoomAiStrategies,
) {
    /**
     * 執行更換 AI 策略邏輯。
     *
     * @param roomId 房間 Uuid。
     * @param operatorId 發起請求的玩家 Uuid（必須為房主）。
     * @param targetAiId 欲更換策略的 AI 玩家 Uuid，必須是房間內的 AI。
     * @param strategyKey 新的策略登記 key。未登記的 key 以 [RoomError.UnknownAiStrategy] 拒絕，不適用房間規則的 key 以
     *   [RoomError.AiStrategyNotForRule] 拒絕。
     * @param expectedInstanceId 只更新這個房間實例（[RoomAdmissionState.instanceId]）。房間已換成另一個實例時以
     *   [RoomError.RoomLayoutConflict] 拒絕，不寫入。null 時不限實例。
     * @return 更換結果，成功時為更換前的策略登記 key（供呼叫端組出「舊策略 → 新策略」的呈現），
     *   失敗時為 [RoomError]。
     */
    suspend operator fun invoke(
        roomId: Uuid,
        operatorId: Uuid,
        targetAiId: Uuid,
        strategyKey: String,
        expectedInstanceId: Uuid? = null,
    ): Outcome<String, RoomError> {
        return roomRepository.update(roomId) { room ->
            when {
                room == null -> room to Outcome.Error(RoomError.RoomNotFound(roomId))
                expectedInstanceId != null && room.admission.instanceId != expectedInstanceId ->
                    room to Outcome.Error(RoomError.RoomLayoutConflict(roomId))
                operatorId != room.hostId -> room to Outcome.Error(RoomError.NotHost(operatorId))
                targetAiId !in room.playerIds -> room to Outcome.Error(RoomError.PlayerNotInRoom(targetAiId, roomId))
                !room.isAi(targetAiId) -> room to Outcome.Error(RoomError.NotAiPlayer(targetAiId, roomId))
                else -> {
                    aiStrategies.rejectionOf(roomId, room.gameConfig.ruleConfig, strategyKey)?.let { return@update room to Outcome.Error(it) }
                    // isAi 以 aiPlayerStrategyKeys 是否持有成員判定，通過時一定有這個 key。
                    val previousStrategyKey = room.aiPlayerStrategyKeys.getValue(targetAiId)
                    if (previousStrategyKey == strategyKey) return@update room to Outcome.Success(previousStrategyKey)
                    val updatedRoom = room.copy(
                        aiPlayerStrategyKeys = room.aiPlayerStrategyKeys + (targetAiId to strategyKey),
                    )
                    updatedRoom to Outcome.Success(previousStrategyKey)
                }
            }
        }
    }
}
