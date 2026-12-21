package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomAdmissionState
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.MembershipAttempt
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.publishedVenue
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import kotlin.uuid.Uuid

/**
 * 創建房間的實例化用例。
 *
 * 負責處理玩家發起的開房請求，初始化房間狀態並登記房主的場地歸屬。
 *
 * @property authoritativeStateStore Room 與 Game 共用的權威狀態儲存。
 * @property membershipRepository 玩家唯一場地歸屬倉庫。
 * @property aiStrategies 確認 AI 房主的策略已登記，而且適用房間的規則。
 * @property ids 這次房間識別碼的來源。
 */
class CreateRoomUseCase(
    private val authoritativeStateStore: AuthoritativeStateStore,
    private val membershipRepository: PlayerMembershipRepository,
    private val aiStrategies: RoomAiStrategies,
    private val ids: IdSource = IdSource.RANDOM,
) {
    /**
     * 使用完整規則與流程設定建立房間。
     *
     * @param roomId 房間的唯一識別碼。
     * @param hostId 房主的玩家 Uuid。
     * @param gameConfig 房間開局時採用的完整遊戲設定。
     * @param hostAiStrategyKey 房主的 AI 策略識別碼。為 null 時維持真人房主，否則保存 AI 身分。
     *   策略沒有登記或不適用規則時拒絕建立。
     * @return 創建結果，成功時包含 [Room] 實例，失敗時為 [RoomError]。
     */
    suspend operator fun invoke(
        roomId: Uuid,
        hostId: Uuid,
        gameConfig: GameConfig,
        hostAiStrategyKey: String? = null,
    ): Outcome<Room, RoomError> {
        hostAiStrategyKey?.let { key ->
            aiStrategies.rejectionOf(roomId, gameConfig.ruleConfig, key)?.let { return Outcome.Error(it) }
        }
        // 歸屬在建立期間保留。建立失敗而玩家也沒有因同一玩家的其他請求進入這個場地時退回。
        val attempt = membershipRepository.attemptWithClaim(
            playerId = hostId,
            venueId = roomId,
            keepClaim = { authoritativeStateStore.state.value.publishedVenue(roomId).isParticipant(hostId) },
        ) {
            // 在同一筆 store 交易中檢查 Room／Game 並建立 Room，避免巢狀 repository 鎖與競態條件。
            authoritativeStateStore.writeVenue(roomId) { proof ->
                authoritativeStateStore.update(held = proof) { state ->
                    when {
                        state.rooms[roomId] != null ->
                            AuthoritativeStateUpdate(state, Outcome.Error(RoomError.RoomAlreadyExists(roomId)))
                        state.games[roomId] != null ->
                            AuthoritativeStateUpdate(state, Outcome.Error(RoomError.GameAlreadyInProgress(roomId)))
                        else -> {
                            // 房主不參與準備集合；AI 房主只保存策略，與其餘 AI 的準備狀態分開。
                            val newRoom = Room(
                                id = roomId,
                                hostId = hostId,
                                gameConfig = gameConfig,
                                playerIds = listOf(hostId),
                                readyPlayerIds = emptyList(),
                                aiPlayerStrategyKeys = if (hostAiStrategyKey == null) emptyMap() else mapOf(hostId to hostAiStrategyKey),
                                admission = RoomAdmissionState(instanceId = ids.next()),
                            )
                            AuthoritativeStateUpdate(
                                state = state.copy(rooms = state.rooms + (roomId to newRoom)),
                                result = Outcome.Success(newRoom),
                            )
                        }
                    }
                }
            }
        }
        return when (attempt) {
            is MembershipAttempt.HeldElsewhere -> Outcome.Error(RoomError.PlayerAlreadyInAnotherGame(hostId, attempt.venueId))
            is MembershipAttempt.Completed -> attempt.result
        }
    }
}
