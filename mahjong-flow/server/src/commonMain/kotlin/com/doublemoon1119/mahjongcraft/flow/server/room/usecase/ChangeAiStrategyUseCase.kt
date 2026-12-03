package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import kotlin.uuid.Uuid

/**
 * 替房間內既有 AI 玩家更換策略的應用層用例。
 *
 * - 只更新 [Room.aiPlayerStrategyKeys]，不影響成員清單或準備狀態。
 * - 房間快照包含 AI 的策略 key，所有成員都看得到。策略確實改變時寫入快照，並通知寫入快照的成員房間已更新。
 * - 換成相同的策略不寫入也不通知。
 *
 * @property roomRepository 權威房間數據倉庫。
 * @property strategyRegistry 確認 AI 策略已登記。未登記的 key 不會寫入房間。
 * @property snapshotRepository 房間快照數據倉庫。
 * @property eventPublisher 房間通知服務。
 */
class ChangeAiStrategyUseCase(
    private val roomRepository: RoomRepository,
    private val strategyRegistry: MahjongAiStrategyRegistry,
    private val snapshotRepository: RoomSnapshotRepository,
    private val eventPublisher: RoomEventPublisher,
) {
    /**
     * 執行更換 AI 策略邏輯。
     *
     * @param roomId 房間 Uuid。
     * @param operatorId 發起請求的玩家 Uuid（必須為房主）。
     * @param targetAiId 欲更換策略的 AI 玩家 Uuid，必須是房間內的 AI。
     * @param strategyKey 新的策略登記 key。未登記的 key 以 [RoomError.UnknownAiStrategy] 拒絕。
     * @return 更換結果，成功時為更換前的策略登記 key（供呼叫端組出「舊策略 → 新策略」的呈現），
     *   失敗時為 [RoomError]。
     */
    suspend operator fun invoke(
        roomId: Uuid,
        operatorId: Uuid,
        targetAiId: Uuid,
        strategyKey: String,
    ): Outcome<String, RoomError> {
        val outcome = roomRepository.update(roomId) { room ->
            when {
                room == null -> room to Outcome.Error(RoomError.RoomNotFound(roomId))
                operatorId != room.hostId -> room to Outcome.Error(RoomError.NotHost(operatorId))
                targetAiId !in room.playerIds -> room to Outcome.Error(RoomError.PlayerNotInRoom(targetAiId, roomId))
                !room.isAi(targetAiId) -> room to Outcome.Error(RoomError.NotAiPlayer(targetAiId, roomId))
                strategyKey !in strategyRegistry.getAllStrategyKeys() -> room to Outcome.Error(RoomError.UnknownAiStrategy(roomId))
                else -> {
                    // isAi 以 aiPlayerStrategyKeys 是否持有成員判定，通過時一定有這個 key。
                    val previousStrategyKey = room.aiPlayerStrategyKeys.getValue(targetAiId)
                    if (previousStrategyKey == strategyKey) return@update room to Outcome.Success(previousStrategyKey to null)
                    val updatedRoom = room.copy(
                        aiPlayerStrategyKeys = room.aiPlayerStrategyKeys + (targetAiId to strategyKey),
                    )
                    updatedRoom to Outcome.Success(previousStrategyKey to updatedRoom)
                }
            }
        }
        return when (outcome) {
            is Outcome.Error -> outcome
            is Outcome.Success -> {
                val (previousStrategyKey, updatedRoom) = outcome.value
                if (updatedRoom != null) {
                    val written = RoomSnapshotPublication.write(updatedRoom, snapshotRepository, roomRepository::getPublishedRoom)
                    written.forEach { memberId -> eventPublisher.publishUpdated(updatedRoom, memberId) }
                }
                Outcome.Success(previousStrategyKey)
            }
        }
    }
}
