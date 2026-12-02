package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.toSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout

/** 正常終局與提前中止共用的房間還原資料與呈現，不決定何時結束對局。 */
internal object GameRoomRestoration {
    /**
     * 依開局時保留的房間資訊還原參與者，真人重新準備、AI 維持就緒。
     *
     * @param game 要返回房間的對局。
     * @return 尚未寫入權威狀態的房間。
     */
    fun roomFor(game: Game): Room = Room(
        id = game.id,
        hostId = game.hostId,
        gameConfig = GameConfig(ruleConfig = game.tableState.config, flowConfig = game.flowConfig),
        playerIds = game.roomPlayerIds,
        readyPlayerIds = game.aiPlayerIds.toList() - game.hostId,
        aiPlayerStrategyKeys = game.aiPlayerStrategyKeys,
        admission = game.roomAdmission,
    )

    /**
     * 在權威轉移後清除舊呈現並同步房間。中止使用自己的加入原因，不冒充正常打完。
     *
     * - 每項清除、每位玩家的快照與通知各為一個步驟，一步失敗不影響其他步驟。
     * - 先寫完所有快照再通知。只通知這次快照寫入成功的玩家，避免以舊快照搭配這次的回房原因送出。
     *
     * @param room 已提交的房間。
     * @param reason 正常終局或提前中止的回房原因。
     * @param snapshots 房間觀察者快照來源。
     * @param events 房間通知出口。
     * @param presentation 清除舊對局呈現的出口。
     * @param steps 本次收尾的步驟執行器。
     */
    suspend fun publish(
        room: Room,
        reason: JoinReason,
        snapshots: RoomSnapshotRepository,
        events: RoomEventPublisher,
        presentation: GamePresentationPublisher,
        steps: CleanupSteps,
    ) {
        steps.step("clear-wall") {
            presentation.publishWallStructure(
                gameId = room.id,
                assemblyStructure = emptyMap(),
                layout = TileWallPhysicalLayout(emptyMap()),
                dealerSeatIndex = 0,
                reservedWallTileIds = emptySet(),
                openingDiceCounts = emptyList(),
                isNewOpening = false,
            )
        }
        steps.step("clear-player-tiles") { presentation.clearPlayerTiles(room.id) }
        val snapshotted = room.playerIds.filter { playerId ->
            steps.step("room-snapshot", playerId) { snapshots.setSnapshot(playerId, room.toSnapshot(playerId)) }
        }
        snapshotted.forEach { playerId ->
            steps.step("room-join", playerId) { events.publishJoin(room.id, playerId, playerId, reason) }
        }
    }
}
