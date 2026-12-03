package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.network.dto.config.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.GameUpdatePayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HandReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.RoomUpdateEventDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.RoomUpdatePayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.model.LeaveReasonDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.toDomain
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import kotlin.uuid.Uuid

/**
 * 主動同步快照帶來的手牌分析，以及產生它的權威對局版本。
 *
 * 分析是伺服器依 [revision] 那份權威狀態算出的。動作更新只帶對局快照，兩種封包的抵達順序不固定，
 * 因此以版本判斷分析是否仍符合目前桌況。
 *
 * @property analysis 手牌分析。
 * @property revision 與分析一起抵達的對局版本。
 */
private data class SourcedHandReadinessAnalysis(
    val analysis: HandReadinessAnalysisDto,
    val revision: Long,
)

/**
 * 單一桌子的 read-side 快照集合。[ClientMahjongStateStore] 依桌子 UUID 各自保存一份，互不覆蓋。
 *
 * @property tableOccupancy 該桌目前的大廳占用狀態。
 * @property roomSnapshot 等待室快照。
 * @property gameSnapshot 對局快照。
 * @property gameRevision [gameSnapshot] 的權威對局版本。沒有對局快照時為 null。
 * @property gameAiPlayerIds 由 AI 操控的玩家 UUID。
 * @property handReadinessAnalysis 只提供給該桌參與者的手牌分析，以及產生它的對局版本。
 * @property managedTileSnapshotsByTileId 依牌 entity UUID 索引的管理中牌快照。
 */
private data class ClientTableState(
    val tableOccupancy: TableOccupancyPayloadDto? = null,
    val roomSnapshot: RoomSnapshot? = null,
    val gameSnapshot: TableStateSnapshot? = null,
    val gameRevision: Long? = null,
    val gameAiPlayerIds: Set<Uuid> = emptySet(),
    val handReadinessAnalysis: SourcedHandReadinessAnalysis? = null,
    val managedTileSnapshotsByTileId: Map<Uuid, IdentifiedTileSnapshot> = emptyMap(),
) {
    /** 依目前 [gameSnapshot] 那份權威狀態算出的手牌分析。分析來自另一個版本時為 `null`，等到對應的主動同步快照抵達才顯示。 */
    val currentHandReadinessAnalysis: HandReadinessAnalysisDto?
        get() = handReadinessAnalysis?.takeIf { it.revision == gameRevision }?.analysis

    /**
     * 判斷收到的對局快照是否比手上的舊。版本相同代表同一份權威狀態，仍然套用。
     *
     * @param revision 收到的快照的權威對局版本。
     * @return 手上已有更新版本的快照時為 true。
     */
    fun isOlderThanCurrent(revision: Long): Boolean = gameRevision != null && revision < gameRevision

    /**
     * 更新 [gameSnapshot] 時一併更新 [gameRevision]、[gameAiPlayerIds] 並重建 [managedTileSnapshotsByTileId]，四者不會不同步。
     *
     * @param snapshot 新的對局快照。`null` 代表清除對局資料。
     * @param revision [snapshot] 的權威對局版本。清除快照時忽略。
     * @param aiPlayerIds 由 AI 操控的玩家 UUID。清除快照時會一併清空。
     * @return 更新後的桌子狀態。
     */
    fun withGameSnapshot(snapshot: TableStateSnapshot?, revision: Long? = null, aiPlayerIds: Set<Uuid> = emptySet()): ClientTableState = copy(
        gameSnapshot = snapshot,
        gameRevision = if (snapshot == null) null else revision,
        gameAiPlayerIds = if (snapshot == null) emptySet() else aiPlayerIds,
        handReadinessAnalysis = if (snapshot == null) null else handReadinessAnalysis,
        managedTileSnapshotsByTileId = buildManagedTileIndex(snapshot),
    )

    private companion object {
        /**
         * 彙整已按讀取者裁切的各區域牌張，依 UUID 建立索引。
         * 牌河、副露及移出牌區直接使用收到的快照，不重新授權或強制公開牌面。
         *
         * @param snapshot 對局快照。`null` 時回傳空索引。
         * @return 依牌 entity UUID 索引的管理中牌快照。
         */
        fun buildManagedTileIndex(snapshot: TableStateSnapshot?): Map<Uuid, IdentifiedTileSnapshot> {
            if (snapshot == null) return emptyMap()
            val wallTiles = snapshot.tileWall.tiles
            val handTiles = snapshot.players.flatMap { player ->
                player.hand.standingTiles + listOfNotNull(player.hand.lastDrawn)
            }
            val meldTiles = snapshot.players.flatMap { player ->
                player.hand.melds.flatMap { meld -> meld.tiles }
            }
            val discardTiles = snapshot.players.flatMap { player ->
                player.discardPile.entries.map { entry -> entry.tile }
            }
            val setAsideTiles = snapshot.players.flatMap { player ->
                player.setAsideTiles
            }
            // 已公開但仍在手牌中的牌（等待搶和的宣告牌、被搶和胡走的牌）對其他觀察者是隱藏的手牌；排在最後覆蓋成公開牌面。
            return buildList {
                addAll(wallTiles)
                addAll(handTiles)
                addAll(meldTiles)
                addAll(discardTiles)
                addAll(setAsideTiles)
            }.associateBy { it.id }
        }
    }
}

/**
 * 用戶端主執行緒持有的最新房間與遊戲 read-side 狀態，供後續 GUI／渲染讀取。
 *
 * 依桌子 UUID 索引，不是單一全域欄位：一個 client 同時可能對好幾張桌子都有資料——除了自己所在的房間，
 * 任何因為 entity tracking 觸發被動旁觀的其他桌子也會推播資料進來。用單一全域欄位存放的話，不相干
 * 桌子的推播會互相覆蓋（例如旁邊桌子隨便一個動作，就把自己正在看的房間資料洗掉、連帶把畫面關掉）。
 *
 * @property networkRegistries 網路 DTO 與領域快照轉換所需的 registry。
 */
class ClientMahjongStateStore(
    private val networkRegistries: NetworkDtoRegistries,
) {
    private val tables = mutableMapOf<Uuid, ClientTableState>()

    /**
     * 查詢指定桌子的大廳占用狀態。
     *
     * @param tableId 桌子 UUID。
     */
    fun tableOccupancy(tableId: Uuid): TableOccupancyPayloadDto? = tables[tableId]?.tableOccupancy

    /**
     * 查詢指定桌子的等待室快照。
     *
     * @param tableId 桌子 UUID。
     */
    fun roomSnapshot(tableId: Uuid): RoomSnapshot? = tables[tableId]?.roomSnapshot

    /**
     * 查詢指定桌子的對局快照。
     *
     * @param tableId 桌子 UUID。
     */
    fun gameSnapshot(tableId: Uuid): TableStateSnapshot? = tables[tableId]?.gameSnapshot

    /**
     * 目前持有對局快照的桌子，包含本人所坐與正在旁觀的桌子。
     *
     * @return 桌子識別碼。
     */
    fun gameTableIds(): Set<Uuid> = tables.filterValues { it.gameSnapshot != null }.keys.toSet()

    /**
     * 取得指定桌子目前對局中由 AI 操控的玩家。沒有對局快照時為空集合。
     *
     * @param tableId 桌子 UUID。
     */
    fun gameAiPlayerIds(tableId: Uuid): Set<Uuid> = tables[tableId]?.gameAiPlayerIds.orEmpty()

    /**
     * 取得只向該桌參與者本人同步的目前手牌分析。
     *
     * 分析只在依目前對局快照算出時回傳。動作更新已換掉快照、對應的主動同步快照還沒抵達時為 `null`。
     *
     * @param tableId 桌子 UUID。
     */
    fun handReadinessAnalysis(tableId: Uuid): HandReadinessAnalysisDto? = tables[tableId]?.currentHandReadinessAnalysis

    /**
     * 依管理中麻將牌 entity UUID 查詢指定桌子目前快照中的可見性與牌面。查不到代表這張牌不在目前對局範圍內。
     *
     * @param tableId 桌子 UUID。
     * @param tileEntityId 麻將牌 entity UUID。
     */
    fun findManagedTileSnapshot(tableId: Uuid, tileEntityId: Uuid): IdentifiedTileSnapshot? = tables[tableId]?.managedTileSnapshotsByTileId?.get(tileEntityId)

    /**
     * 找出本地玩家目前真正身處（不是被動旁觀）的桌子 ID。等待室階段看 [RoomSnapshot.isInRoom]，
     * 對局中看玩家是否還在座位名單裡，兩者最多同時只有一個成立。找不到代表玩家目前不在任何房間內。
     *
     * @param localPlayerId 本地玩家 UUID。
     */
    fun findTableWhereSeated(localPlayerId: Uuid): Uuid? = tables.entries.firstOrNull { (_, state) ->
        state.roomSnapshot?.isInRoom == true || state.gameSnapshot?.players?.any { it.id == localPlayerId } == true
    }?.key

    /**
     * 接收帶事件的房間更新並保存其最新快照。同一張桌子不會同時是房間又是對局，一併清掉舊的遊戲快照。
     *
     * 解散是唯一看事件種類的情況：房間已經不存在，payload 附帶的是解散前的快照，保存它會讓畫面退回
     * 解散前的內容，因此改為清除（[applySnapshotCleared]）。
     *
     * @param payload 房間更新事件與其快照。
     */
    fun apply(payload: RoomUpdatePayloadDto) {
        val tableId = parseCanonicalUuid(payload.roomId)
        val event = payload.event
        if (event is RoomUpdateEventDto.Leave && event.reason == LeaveReasonDto.Dissolved) {
            applySnapshotCleared(tableId)
            return
        }
        updateTable(tableId) { current ->
            current.withGameSnapshot(null).copy(
                roomSnapshot = payload.snapshot.toDomain(networkRegistries),
                tableOccupancy = current.tableOccupancy?.copy(occupancy = TableOccupancyDto.ROOM),
                handReadinessAnalysis = null,
            )
        }
    }

    /**
     * 保存 RoomScreen 的桌級狀態。等待房間 payload 同時更新其內嵌快照。
     *
     * @param payload 桌級占用狀態與可選的房間快照。
     */
    fun apply(payload: TableOccupancyPayloadDto) {
        val tableId = parseCanonicalUuid(payload.tableId)
        updateTable(tableId) { current ->
            current.copy(
                tableOccupancy = payload,
                roomSnapshot = payload.roomSnapshot?.toDomain(networkRegistries) ?: current.roomSnapshot,
            )
        }
    }

    /**
     * 接收帶動作的遊戲更新並保存其最新快照。
     *
     * - 版本比手上的快照舊時不套用：兩種封包的抵達順序不固定，較舊的桌況不能覆蓋已收到的較新桌況。
     * - 手牌分析只隨主動同步快照（[applyGameSnapshot]）更新。動作更新保留已收到的分析，由 [handReadinessAnalysis]
     *   依版本判斷分析是否符合目前桌況。
     *
     * @param payload 遊戲狀態更新及 AI 操控玩家清單。
     */
    fun apply(payload: GameUpdatePayloadDto) {
        val tableId = parseCanonicalUuid(payload.gameId)
        if (tables[tableId]?.isOlderThanCurrent(payload.revision) == true) return
        updateTable(tableId) { current ->
            val waitingConfig = current.roomSnapshot?.gameConfig?.toDto(networkRegistries)
            current.withGameSnapshot(
                snapshot = payload.snapshot.toDomain(networkRegistries),
                revision = payload.revision,
                aiPlayerIds = payload.aiPlayerIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
            ).copy(
                tableOccupancy = current.tableOccupancy?.copy(
                    occupancy = TableOccupancyDto.GAME,
                    playingGameConfig = current.tableOccupancy.playingGameConfig ?: waitingConfig,
                ),
                roomSnapshot = null,
            )
        }
    }

    /**
     * 保存沒有伴隨房間事件的主動同步快照。同一張桌子不會同時是房間又是對局，一併清掉舊的遊戲快照。
     *
     * @param roomId 房間 UUID，須與 [snapshot] 識別碼相同。
     * @param snapshot 最新房間快照。
     */
    fun applyRoomSnapshot(roomId: Uuid, snapshot: RoomSnapshot) {
        require(snapshot.id == roomId) { "Room snapshot ID does not match its payload ID." }
        updateTable(roomId) { current ->
            current.withGameSnapshot(null).copy(
                roomSnapshot = snapshot,
                tableOccupancy = current.tableOccupancy?.copy(occupancy = TableOccupancyDto.ROOM),
            )
        }
    }

    /**
     * 清除一張桌子的房間與對局快照。房間與對局都不存在，已保存的大廳狀態改為空桌。
     *
     * @param tableId 要清除狀態的桌子 UUID。
     */
    fun applySnapshotCleared(tableId: Uuid) {
        updateTable(tableId) { current ->
            current.withGameSnapshot(null).copy(
                roomSnapshot = null,
                handReadinessAnalysis = null,
                tableOccupancy = current.tableOccupancy?.copy(
                    occupancy = TableOccupancyDto.VACANT,
                    roomSnapshot = null,
                    playingPlayerIds = emptyList(),
                    playingAiPlayerIds = emptyList(),
                    playingGameConfig = null,
                ),
            )
        }
    }

    /**
     * 移除一張已不存在的麻將桌及其所有桌級 read-side 狀態。
     *
     * 與 [applySnapshotCleared] 不同，這裡不保留空桌 occupancy。同一桌子識別碼日後重新出現時，
     * 必須由新的占用或快照 payload 重新建立完整狀態。
     *
     * @param tableId 要移除的桌子 UUID。
     */
    fun removeTable(tableId: Uuid) {
        tables.remove(tableId)
    }

    /**
     * 保存沒有伴隨遊戲動作的主動同步快照。[aiPlayerIds] 為該對局由 AI 操控的玩家。版本比手上的快照舊時不套用。
     *
     * @param gameId 對局／桌子 UUID。
     * @param snapshot 對局狀態快照，識別碼須與 [gameId] 相同。
     * @param revision [snapshot] 的權威對局版本。
     * @param aiPlayerIds 由 AI 操控的玩家 UUID。
     * @param handReadinessAnalysis 伺服器依 [snapshot] 同一份權威狀態算出的手牌分析。沒有時為 `null`。
     */
    fun applyGameSnapshot(
        gameId: Uuid,
        snapshot: TableStateSnapshot,
        revision: Long,
        aiPlayerIds: Set<Uuid>,
        handReadinessAnalysis: HandReadinessAnalysisDto? = null,
    ) {
        require(snapshot.id == gameId) { "Game snapshot ID does not match its payload ID." }
        if (tables[gameId]?.isOlderThanCurrent(revision) == true) return
        updateTable(gameId) { current ->
            val waitingConfig = current.roomSnapshot?.gameConfig?.toDto(networkRegistries)
            current.withGameSnapshot(snapshot = snapshot, revision = revision, aiPlayerIds = aiPlayerIds).copy(
                tableOccupancy = current.tableOccupancy?.copy(
                    occupancy = TableOccupancyDto.GAME,
                    playingGameConfig = current.tableOccupancy.playingGameConfig ?: waitingConfig,
                ),
                handReadinessAnalysis = handReadinessAnalysis?.let { analysis ->
                    SourcedHandReadinessAnalysis(analysis = analysis, revision = revision)
                },
                roomSnapshot = null,
            )
        }
    }

    /**
     * 以轉換函式更新單一桌子的 read-side 狀態。
     *
     * @param tableId 要更新的桌子 UUID。
     * @param transform 由目前狀態產生新狀態的轉換函式。
     */
    private fun updateTable(tableId: Uuid, transform: (ClientTableState) -> ClientTableState) {
        tables[tableId] = transform(tables[tableId] ?: ClientTableState())
    }

    /** 清除離開伺服器後不再有效的 client-side 狀態。 */
    fun clear() {
        tables.clear()
    }
}
