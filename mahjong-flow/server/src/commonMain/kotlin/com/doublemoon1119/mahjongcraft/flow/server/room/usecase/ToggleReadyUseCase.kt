package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import kotlin.uuid.Uuid

/**
 * 切換玩家準備狀態的應用層用例。
 *
 * 負責處理房間內非房主玩家的準備狀態變更。變更後會向所有相關觀察者同步最新的房間快照。
 *
 * @property roomRepository 權威房間數據倉庫。
 */
class ToggleReadyUseCase(
    private val roomRepository: RoomRepository,
) {
    /**
     * 執行準備狀態切換邏輯。
     *
     * @param roomId 房間 Uuid。
     * @param playerId 發起請求的玩家 Uuid。
     * @return 切換準備狀態的結果，成功時為切換後是否為已準備，失敗時為 [RoomError]。
     */
    suspend operator fun invoke(
        roomId: Uuid,
        playerId: Uuid,
    ): Outcome<Boolean, RoomError> {
        // 1. 以原子方式讀取房間、切換準備狀態並寫回，避免並發切換請求互相覆蓋。
        //    房主不參與準備狀態切換，一律視為未準備。
        val outcome = roomRepository.update(roomId) { room ->
            when {
                room == null -> room to Outcome.Error(RoomError.RoomNotFound(roomId))
                !room.playerIds.contains(playerId) -> room to Outcome.Error(RoomError.PlayerNotInRoom(playerId, roomId))
                playerId == room.hostId -> room to Outcome.Success(false)
                else -> {
                    val newReadyPlayerIds = if (room.readyPlayerIds.contains(playerId)) {
                        room.readyPlayerIds - playerId
                    } else {
                        room.readyPlayerIds + playerId
                    }
                    val updatedRoom = room.copy(readyPlayerIds = newReadyPlayerIds)
                    updatedRoom to Outcome.Success(playerId in newReadyPlayerIds)
                }
            }
        }

        return outcome
    }
}
