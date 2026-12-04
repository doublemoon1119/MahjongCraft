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
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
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
     * 回房轉移提交的 [room] 是否仍是場地目前的狀態：場地仍是這個房間，且沒有新的對局。房間之後的任何修改都視為不是目前的狀態。
     *
     * @param store 權威狀態。
     * @param room 回房轉移提交的房間。
     * @return 仍是目前狀態時為 true。
     */
    fun isCurrent(store: AuthoritativeStateStore, room: Room): Boolean {
        val state = store.state.value
        return state.rooms[room.id] === room && room.id !in state.games
    }

    /**
     * 在權威轉移後清除舊呈現並同步房間。中止使用自己的加入原因，不冒充正常打完。
     *
     * - 每項清除、每位玩家的快照與通知各為一個步驟，一步失敗不影響其他步驟。
     * - 每個步驟開始前以 [isCurrent] 確認提交的房間仍是場地目前的狀態。已開新場，或房間之後又有修改（例如有人離開）時略過，
     *   不清掉新場的呈現，也不以舊房間覆蓋新的快照或通知；之後的修改各自發布自己的快照與通知。
     * - 快照在快照倉庫的鎖內再確認一次 [isCurrent] 後才寫入，等鎖期間房間已改變時不以舊房間覆蓋新的快照。
     * - 先寫完快照再通知。只通知這次快照寫入成功的玩家，避免以舊快照搭配這次的回房原因送出。
     *
     * @param store 權威狀態，用於確認提交的房間仍是目前的狀態。
     * @param room 已提交的房間。
     * @param reason 正常終局或提前中止的回房原因。
     * @param snapshots 房間觀察者快照來源。
     * @param events 房間通知出口。
     * @param presentation 清除舊對局呈現的出口。
     * @param steps 本次收尾的步驟執行器。
     */
    suspend fun publish(
        store: AuthoritativeStateStore,
        room: Room,
        reason: JoinReason,
        snapshots: RoomSnapshotRepository,
        events: RoomEventPublisher,
        presentation: GamePresentationPublisher,
        steps: CleanupSteps,
    ) {
        val stillCurrent = { isCurrent(store, room) }
        if (stillCurrent()) {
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
        }
        if (stillCurrent()) steps.step("clear-player-tiles") { presentation.clearPlayerTiles(room.id) }
        val snapshotted = room.playerIds.filter { playerId ->
            var written = false
            stillCurrent() && steps.step("room-snapshot", playerId) { written = snapshots.setSnapshotIf(playerId, room.toSnapshot(playerId), stillCurrent) } && written
        }
        snapshotted.forEach { playerId ->
            if (stillCurrent()) steps.step("room-join", playerId) { events.publishJoin(room.id, playerId, playerId, reason) }
        }
    }
}
