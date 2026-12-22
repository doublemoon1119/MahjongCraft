package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomRosterChangePolicy
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import kotlin.uuid.Uuid

/**
 * 在房間中新增電腦玩家（AI）的應用層用例。
 *
 * 負責處理房主發起的「新增 AI」請求。此用例會產生一個全新的 Uuid 作為 AI 識別碼，
 * 並將其加入房間的成員清單與 AI 清單中，同時預設 AI 為已準備狀態。
 *
 * @property roomRepository 權威房間數據倉庫。
 * @property aiStrategies 確認 AI 策略已登記，而且適用房間的規則。
 * @property rosterPolicy 不讀取外部狀態的名冊位置限制。
 * @property ids 新加入 AI 玩家識別碼的來源。
 */
class AddAiPlayerUseCase(
    private val roomRepository: RoomRepository,
    private val aiStrategies: RoomAiStrategies,
    private val rosterPolicy: RoomRosterChangePolicy = RoomRosterChangePolicy.UNRESTRICTED,
    private val ids: IdSource = IdSource.RANDOM,
) {
    /**
     * 執行新增 AI 玩家邏輯。
     *
     * @param roomId 房間 Uuid。
     * @param operatorId 發起請求的玩家 Uuid（必須為房主）。
     * @param strategyKey 該 AI 玩家使用的策略登記 key。不傳時使用房間規則的預設策略。
     *   未登記的 key 以 [RoomError.UnknownAiStrategy] 拒絕，不適用房間規則的 key 以 [RoomError.AiStrategyNotForRule] 拒絕。
     * @return 新增 AI 的結果，成功時包含 [AddAiPlayerResult]，失敗時為 [RoomError]。
     */
    suspend operator fun invoke(
        roomId: Uuid,
        operatorId: Uuid,
        strategyKey: String? = null,
    ): Outcome<AddAiPlayerResult, RoomError> {
        // 以原子方式讀取房間、驗證業務規則並寫回，避免與其他加入/踢出操作產生競態（如人數上限被同時突破）
        return roomRepository.update(roomId) { room ->
            if (room == null) return@update room to Outcome.Error(RoomError.RoomNotFound(roomId))
            if (operatorId != room.hostId) return@update room to Outcome.Error(RoomError.NotHost(operatorId))
            val resolvedStrategyKey = strategyKey ?: aiStrategies.defaultKeyFor(room.gameConfig.ruleConfig)
            val strategyRejection = aiStrategies.rejectionOf(roomId, room.gameConfig.ruleConfig, resolvedStrategyKey)
            when {
                strategyRejection != null -> room to Outcome.Error(strategyRejection)
                room.isFull -> room to Outcome.Error(RoomError.RoomIsFull(roomId))
                else -> {
                    // 產生 AI 的 Uuid 並更新領域模型
                    val aiId = ids.next()
                    val updatedRoom = room.copy(
                        playerIds = room.playerIds + aiId,
                        aiPlayerStrategyKeys = room.aiPlayerStrategyKeys + (aiId to resolvedStrategyKey),
                        readyPlayerIds = room.readyPlayerIds + aiId, // AI 會直接進入準備就緒狀態
                    )
                    if (!rosterPolicy.allows(room, updatedRoom)) {
                        return@update room to Outcome.Error(RoomError.RoomLayoutConflict(roomId))
                    }
                    updatedRoom to Outcome.Success(AddAiPlayerResult(aiId, resolvedStrategyKey))
                }
            }
        }
    }
}
