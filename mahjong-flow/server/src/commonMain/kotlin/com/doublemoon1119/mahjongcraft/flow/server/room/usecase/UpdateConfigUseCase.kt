package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.toSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomRosterChangePolicy
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import kotlin.uuid.Uuid

/**
 * 更新房間配置的應用層用例。
 *
 * 僅允許房主修改房間規則配置。變更後會同步快照給所有觀察者，並通知所有房間成員。
 *
 * @property roomRepository 權威房間數據倉庫。
 * @property snapshotRepository 房間快照數據倉庫。
 * @property eventPublisher 房間通知服務。
 * @property rosterPolicy 不讀取外部狀態的名冊位置限制。
 */
class UpdateConfigUseCase(
    private val roomRepository: RoomRepository,
    private val snapshotRepository: RoomSnapshotRepository,
    private val eventPublisher: RoomEventPublisher,
    private val rosterPolicy: RoomRosterChangePolicy = RoomRosterChangePolicy.UNRESTRICTED,
) {
    /**
     * 更新房間完整遊戲設定。
     *
     * @param roomId 房間 Uuid。
     * @param operatorId 發起請求的玩家 Uuid。
     * @param newConfig 新的規則與流程設定。
     * @return 更新配置的結果，成功時為更新後的完整設定，失敗時為 [RoomError]。
     */
    suspend operator fun invoke(
        roomId: Uuid,
        operatorId: Uuid,
        newConfig: GameConfig,
    ): Outcome<GameConfig, RoomError> = update(roomId, operatorId, newConfig)

    /** 以單次 repository 交易更新設定並同步 read side。 */
    private suspend fun update(
        roomId: Uuid,
        operatorId: Uuid,
        newConfig: GameConfig,
    ): Outcome<GameConfig, RoomError> {
        val normalizedConfig = newConfig.withConsistentSpectatorVisibility()
        // 1. 以原子方式讀取房間、驗證權限並寫回，避免與其他房間操作產生競態
        val outcome = roomRepository.update(roomId) { room ->
            when {
                room == null -> room to Outcome.Error(RoomError.RoomNotFound(roomId))
                operatorId != room.hostId -> room to Outcome.Error(RoomError.NotHost(operatorId))
                room.playerIds.size > normalizedConfig.ruleConfig.maxPlayers ->
                    room to Outcome.Error(RoomError.RoomPlayerCountInvalid(roomId))
                else -> {
                    val updatedRoom = if (room.gameConfig == normalizedConfig) {
                        room
                    } else {
                        room.copy(
                            gameConfig = normalizedConfig,
                            readyPlayerIds = room.aiPlayerIds,
                        )
                    }
                    if (!rosterPolicy.allows(room, updatedRoom)) {
                        return@update room to Outcome.Error(RoomError.RoomLayoutConflict(roomId))
                    }
                    updatedRoom to Outcome.Success(updatedRoom)
                }
            }
        }

        return when (outcome) {
            is Outcome.Error -> outcome
            is Outcome.Success -> {
                val updatedRoom = outcome.value

                // 2. 同步最新快照給所有觀察者
                val observers = snapshotRepository.getAllObservers(roomId)
                observers.forEach { observerId ->
                    snapshotRepository.setSnapshot(observerId, updatedRoom.toSnapshot(observerId))
                }

                // 3. 通知房間內的所有成員（用於顯示系統訊息或提示）
                updatedRoom.playerIds.forEach { memberId ->
                    eventPublisher.publishConfigChanged(
                        roomId = roomId,
                        targetPlayerId = memberId,
                        newConfig = updatedRoom.gameConfig.ruleConfig,
                    )
                }

                Outcome.Success(updatedRoom.gameConfig)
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
