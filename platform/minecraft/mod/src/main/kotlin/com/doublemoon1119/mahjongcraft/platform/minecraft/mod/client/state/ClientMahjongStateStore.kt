package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.network.dto.config.GameConfigDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HandReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.toDomain
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocation
import kotlin.uuid.Uuid

/**
 * 單一桌子的 read-side 快照集合。[ClientMahjongStateStore] 依桌子 UUID 各自保存一份，互不覆蓋。
 *
 * @property interaction 最近一次開啟回覆帶來的桌子位置。沒收到開啟回覆時為 null。
 * @property pendingOpen 開啟回覆在任何桌子內容之前到達，等第一份內容套用後才開啟畫面。
 * @property hasContent 已收到空桌、房間或對局內容。
 * @property roomSnapshot 等待室快照。
 * @property gameSnapshot 對局快照。
 * @property gameAiPlayerIds 由 AI 操控的玩家 UUID，依視圖送來的順序。
 * @property gameConfig 目前對局的線路設定，與 [gameSnapshot] 來自同一份視圖。
 * @property matchId 目前對局所屬的場次。沒有對局時為 null。
 * @property openingGeneration 目前對局所屬的開局世代。沒有對局時為 null。
 * @property handReadinessAnalysis 只提供給該桌參與者的手牌分析，與 [gameSnapshot] 來自同一份視圖。
 * @property managedTileSnapshotsByTileId 依牌 entity UUID 索引的管理中牌快照。
 */
private data class ClientTableState(
    val interaction: TableLocation? = null,
    val pendingOpen: Boolean = false,
    val hasContent: Boolean = false,
    val roomSnapshot: RoomSnapshot? = null,
    val gameSnapshot: TableStateSnapshot? = null,
    val gameAiPlayerIds: List<Uuid> = emptyList(),
    val gameConfig: GameConfigDto? = null,
    val matchId: Uuid? = null,
    val openingGeneration: Long? = null,
    val handReadinessAnalysis: HandReadinessAnalysisDto? = null,
    val managedTileSnapshotsByTileId: Map<Uuid, IdentifiedTileSnapshot> = emptyMap(),
) {
    /**
     * 更新 [gameSnapshot] 時一併更新 [gameAiPlayerIds]、[gameConfig]、[matchId]、[openingGeneration]、[handReadinessAnalysis]
     * 並重建 [managedTileSnapshotsByTileId]，七者不會不同步。
     *
     * @param snapshot 新的對局快照。`null` 代表清除對局資料。
     * @param aiPlayerIds 由 AI 操控的玩家 UUID，依視圖送來的順序。清除快照時會一併清空。
     * @param config [snapshot] 所屬對局的線路設定。清除快照時忽略。
     * @param matchId [snapshot] 所屬的場次。清除快照時忽略。
     * @param openingGeneration [snapshot] 所屬的開局世代。清除快照時忽略。
     * @param analysis 與 [snapshot] 同一份視圖的手牌分析。清除快照時忽略。
     * @return 更新後的桌子狀態。
     */
    fun withGameSnapshot(
        snapshot: TableStateSnapshot?,
        aiPlayerIds: List<Uuid> = emptyList(),
        config: GameConfigDto? = null,
        matchId: Uuid? = null,
        openingGeneration: Long? = null,
        analysis: HandReadinessAnalysisDto? = null,
    ): ClientTableState = copy(
        gameSnapshot = snapshot,
        gameAiPlayerIds = if (snapshot == null) emptyList() else aiPlayerIds,
        gameConfig = if (snapshot == null) null else config,
        matchId = if (snapshot == null) null else matchId,
        openingGeneration = if (snapshot == null) null else openingGeneration,
        handReadinessAnalysis = if (snapshot == null) null else analysis,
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

    /** 目前接受的同步輪次。還沒收到任何輪次時為 null，此時不接受任何視圖。 */
    internal var currentEpoch: Long? = null
        private set

    /**
     * 每張桌子的存取世代。客戶端失去這張桌子的內容時加一，與桌子狀態分開保存，桌子狀態移除後仍會遞增，不會重用舊值。
     */
    private val accessGenerations = mutableMapOf<Uuid, Long>()

    /**
     * 取得桌子目前的存取世代。畫面開啟時記下，世代改變代表客戶端已失去這張桌子當時的內容，畫面與返回目標都不再有效。
     *
     * @param tableId 桌子 UUID。
     * @return 目前的存取世代。
     */
    fun accessGeneration(tableId: Uuid): Long = accessGenerations[tableId] ?: 0L

    /**
     * 取得桌子目前對局所屬的場次。
     *
     * @param tableId 桌子 UUID。
     * @return 目前對局的場次。沒有對局時為 null。
     */
    fun matchId(tableId: Uuid): Uuid? = tables[tableId]?.matchId

    /**
     * 取得桌子目前對局所屬的開局世代。
     *
     * @param tableId 桌子 UUID。
     * @return 目前對局的開局世代。沒有對局時為 null。
     */
    fun openingGeneration(tableId: Uuid): Long? = tables[tableId]?.openingGeneration

    /**
     * 查詢指定桌子在畫面上的占用狀態，由開啟回覆的位置與目前視圖內容組成。
     *
     * @param tableId 桌子 UUID。
     * @return 占用狀態。沒收到開啟回覆，或還沒收到任何桌子內容時為 null。
     */
    fun tableOccupancy(tableId: Uuid): ClientTableOccupancy? {
        val state = tables[tableId] ?: return null
        val location = state.interaction ?: return null
        if (!state.hasContent) return null
        val game = state.gameSnapshot
        return ClientTableOccupancy(
            tableId = tableId,
            kind = when {
                game != null -> ClientTableOccupancyKind.GAME
                state.roomSnapshot != null -> ClientTableOccupancyKind.ROOM
                else -> ClientTableOccupancyKind.VACANT
            },
            location = location,
            gamePlayerIds = game?.players?.map { it.id }.orEmpty(),
            gameAiPlayerIds = state.gameAiPlayerIds,
            gameConfig = state.gameConfig,
        )
    }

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
    fun gameAiPlayerIds(tableId: Uuid): Set<Uuid> = tables[tableId]?.gameAiPlayerIds.orEmpty().toSet()

    /**
     * 取得只向該桌參與者本人同步的目前手牌分析，與目前對局快照來自同一份視圖。
     *
     * @param tableId 桌子 UUID。
     */
    fun handReadinessAnalysis(tableId: Uuid): HandReadinessAnalysisDto? = tables[tableId]?.handReadinessAnalysis

    /**
     * 依邏輯牌識別碼查詢指定桌子目前快照中的可見性與牌面。牌所屬的場次不是快照的場次時，視為不在目前對局範圍內。
     *
     * @param tableId 桌子 UUID。
     * @param matchId 牌所屬的場次。未知時為 null。
     * @param tileId 邏輯牌識別碼。未知時為 null。
     * @return 快照中的牌。查不到時為 null。
     */
    fun findManagedTileSnapshot(tableId: Uuid, matchId: Uuid?, tileId: Uuid?): IdentifiedTileSnapshot? {
        val state = tables[tableId] ?: return null
        if (matchId == null || tileId == null || state.matchId != matchId) return null
        return state.managedTileSnapshotsByTileId[tileId]
    }

    /**
     * 查詢一張管理中麻將牌實體在所屬桌子目前快照中的可見性與牌面。
     *
     * @param tile 管理中的麻將牌實體。
     * @return 快照中的牌。自由放置、不屬於快照的場次或查不到時為 null。
     */
    fun findManagedTileSnapshot(tile: MahjongTileEntity): IdentifiedTileSnapshot? = tile.managedTableId?.let { tableId ->
        findManagedTileSnapshot(tableId, tile.managedMatchId, tile.logicalTileId)
    }

    /**
     * 一張管理中麻將牌實體在所屬桌子目前快照中的牌識別碼。
     *
     * @param tile 麻將牌實體。
     * @return 邏輯牌識別碼。自由放置或不屬於快照的場次時為 null。
     */
    fun snapshotTileId(tile: MahjongTileEntity): Uuid? = tile.managedTableId?.let { tableId -> tile.snapshotTileId(matchId(tableId)) }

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
     * 開始一輪新的同步：清掉所有桌子的視圖、開啟位置與待開啟，並讓它們的畫面失效。之後只接受這一輪的視圖。
     *
     * 輪次不大於目前輪次時不做任何事。
     *
     * @param newEpoch 新的同步輪次。
     * @return 清掉內容的桌子。輪次被拒絕時為 null。
     */
    fun beginEpoch(newEpoch: Long): Set<Uuid>? {
        currentEpoch?.let { current -> if (newEpoch <= current) return null }
        currentEpoch = newEpoch
        val cleared = tables.keys.toSet()
        cleared.forEach(::loseAccess)
        tables.clear()
        return cleared
    }

    /**
     * 以伺服器送來的一般視圖整份替換一張桌子的內容。不是目前同步輪次的視圖直接丟棄；場地移除不經這裡，見 [removeTable]。
     *
     * - 看不到：移除這張桌子的內容、開啟位置與待開啟，並讓畫面失效。
     * - 空桌、房間或對局：取代內容，記下已收到內容。開啟位置不受影響，只由開啟回覆建立。
     * - 沒有帶桌子內容：只確認同步輪次，桌子內容不變。
     *
     * @param payload 一張桌子的一般視圖。
     * @return 已套用時為 true。
     */
    fun apply(payload: ObserverViewPayloadDto): Boolean {
        require(payload.base != ObserverBaseDto.Removed) { "A removed venue is not an ordinary view update." }
        if (payload.epoch != currentEpoch) return false
        val tableId = parseCanonicalUuid(payload.venueId)
        when (val base = payload.base) {
            null, ObserverBaseDto.Removed -> Unit
            ObserverBaseDto.Hidden -> {
                loseAccess(tableId)
                tables.remove(tableId)
            }
            ObserverBaseDto.Vacant -> updateTable(tableId) { current ->
                current.withGameSnapshot(null).copy(roomSnapshot = null, hasContent = true)
            }
            is ObserverBaseDto.Room -> {
                val snapshot = base.snapshot.toDomain(networkRegistries)
                require(snapshot.id == tableId) { "Room snapshot ID does not match its payload ID." }
                updateTable(tableId) { current ->
                    current.withGameSnapshot(null).copy(roomSnapshot = snapshot, hasContent = true)
                }
            }
            is ObserverBaseDto.Game -> {
                val snapshot = base.snapshot.toDomain(networkRegistries)
                require(snapshot.id == tableId) { "Game snapshot ID does not match its payload ID." }
                val aiPlayerIds = base.aiPlayerIds.map(::parseCanonicalUuid).distinct()
                updateTable(tableId) { current ->
                    current.withGameSnapshot(
                        snapshot = snapshot,
                        aiPlayerIds = aiPlayerIds,
                        config = base.config,
                        matchId = parseCanonicalUuid(base.matchId),
                        openingGeneration = base.openingGeneration,
                        analysis = base.handReadinessAnalysis,
                    ).copy(roomSnapshot = null, hasContent = true)
                }
            }
        }
        return true
    }

    /**
     * 記下開啟回覆帶來的桌子位置。
     *
     * @param payload 開啟回覆。
     * @return 已收到這張桌子的內容、可以立即開啟畫面時為 true。尚未收到內容時記為待開啟並回傳 false；桌子 ID 或位置無效時
     *   不記錄並回傳 false。
     */
    fun apply(payload: TableOccupancyPayloadDto): Boolean {
        val tableId = parseCanonicalUuidOrNull(payload.tableId) ?: return false
        val location = runCatching { TableLocation(payload.dimensionId, payload.tableX, payload.tableY, payload.tableZ) }.getOrNull() ?: return false
        var openNow = false
        updateTable(tableId) { current ->
            openNow = current.hasContent
            current.copy(interaction = location, pendingOpen = !current.hasContent)
        }
        return openNow
    }

    /**
     * 取出一張桌子的待開啟：開啟回覆比內容先到、而現在已有內容時，清掉待開啟並回傳 true。
     *
     * @param tableId 桌子 UUID。
     * @return 現在應該開啟畫面時為 true。
     */
    fun takePendingOpen(tableId: Uuid): Boolean {
        val state = tables[tableId] ?: return false
        if (!state.pendingOpen || !state.hasContent) return false
        tables[tableId] = state.copy(pendingOpen = false)
        return true
    }

    /**
     * 移除一張桌子的這一次登記在本機的所有 read-side 狀態，例如收到場地移除時。不比對同步輪次。
     *
     * 開啟位置與待開啟一併移除，畫面失效。同一桌子識別碼日後重新出現時，必須由新的視圖與開啟回覆重新建立完整狀態。
     *
     * @param tableId 要移除的桌子 UUID。
     */
    fun removeTable(tableId: Uuid) {
        loseAccess(tableId)
        tables.remove(tableId)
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

    /** 讓桌子目前的畫面與返回目標失效。 */
    private fun loseAccess(tableId: Uuid) {
        accessGenerations[tableId] = accessGeneration(tableId) + 1
    }

    /** 清除離開伺服器後不再有效的 client-side 狀態。之後要等新的同步輪次才接受視圖。 */
    fun clear() {
        tables.keys.forEach(::loseAccess)
        tables.clear()
        currentEpoch = null
    }
}
