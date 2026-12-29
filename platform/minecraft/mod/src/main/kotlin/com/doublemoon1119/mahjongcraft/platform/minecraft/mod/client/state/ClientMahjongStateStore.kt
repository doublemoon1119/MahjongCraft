package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.client.observer.ClientGameView
import com.doublemoon1119.mahjongcraft.flow.client.observer.ClientObserverStateStore
import com.doublemoon1119.mahjongcraft.flow.client.observer.ClientVenueContent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.SpectatorHandAnalysis
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.format.protocol.config.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDomain
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.uuid.Uuid

/**
 * 一張桌子在 Minecraft 上的開啟狀態，與桌子內容（[ClientObserverStateStore]）分開保存。
 *
 * @property location 最近一次開啟回覆帶來的桌子位置。
 * @property pendingOpen 開啟回覆在任何桌子內容之前到達，等第一份內容套用後才開啟畫面。
 * @property selectableRuleModuleIds 最近一次開啟回覆帶來的伺服器開放規則。
 */
private data class ClientTableInteraction(
    val location: TableLocation,
    val pendingOpen: Boolean,
    val selectableRuleModuleIds: List<String>,
)

/**
 * 用戶端主執行緒持有的各桌最新內容與開啟狀態，供畫面與繪製讀取。
 *
 * - 桌子內容（房間、對局、手牌分析、牌的索引、同步輪次與存取世代）由 [ClientObserverStateStore] 保存；這裡把收到的封包轉成
 *   領域內容交給它。
 * - 開啟回覆帶來的桌子位置與待開啟、以及牌實體的查詢屬於 Minecraft，留在這裡。
 *
 * @property networkRegistries 網路 DTO 與領域快照轉換所需的 registry。
 */
class ClientMahjongStateStore(
    private val networkRegistries: NetworkDtoRegistries,
) {
    /** 各桌的內容。 */
    private val observer = ClientObserverStateStore()

    /** 各桌的開啟狀態。只由開啟回覆建立；看不到或移除桌子時一併移除。 */
    private val interactions = mutableMapOf<Uuid, ClientTableInteraction>()

    /** 目前接受的同步輪次。還沒收到任何輪次時為 null，此時不接受任何視圖。 */
    internal val currentEpoch: Long? get() = observer.currentEpoch

    /**
     * 取得桌子目前的存取世代。畫面開啟時記下，世代改變代表客戶端已失去這張桌子當時的內容，畫面與返回目標都不再有效。
     *
     * @param tableId 桌子 UUID。
     * @return 目前的存取世代。
     */
    fun accessGeneration(tableId: Uuid): Long = observer.accessGeneration(tableId)

    /**
     * 取得桌子目前對局所屬的場次。
     *
     * @param tableId 桌子 UUID。
     * @return 目前對局的場次。沒有對局時為 null。
     */
    fun matchId(tableId: Uuid): Uuid? = observer.game(tableId)?.matchId

    /**
     * 取得桌子目前對局所屬的開局世代。
     *
     * @param tableId 桌子 UUID。
     * @return 目前對局的開局世代。沒有對局時為 null。
     */
    fun openingGeneration(tableId: Uuid): Long? = observer.game(tableId)?.openingGeneration

    /**
     * 查詢指定桌子在畫面上的占用狀態，由開啟回覆的位置與目前視圖內容組成。
     *
     * @param tableId 桌子 UUID。
     * @return 占用狀態。沒收到開啟回覆，或還沒收到任何桌子內容時為 null。
     */
    fun tableOccupancy(tableId: Uuid): ClientTableOccupancy? {
        val location = interactions[tableId]?.location ?: return null
        val content = observer.content(tableId) ?: return null
        val game = (content as? ClientVenueContent.Game)?.view
        return ClientTableOccupancy(
            tableId = tableId,
            kind = when (content) {
                is ClientVenueContent.Game -> ClientTableOccupancyKind.GAME
                is ClientVenueContent.Room -> ClientTableOccupancyKind.ROOM
                else -> ClientTableOccupancyKind.VACANT
            },
            location = location,
            gamePlayerIds = game?.game?.players?.map { it.id }.orEmpty(),
            gameAiPlayerIds = game?.aiPlayerIds.orEmpty(),
            gameConfig = game?.config,
        )
    }

    /**
     * 桌子是否有正在進行、開放旁觀的對局。
     *
     * @param tableId 桌子 UUID。
     * @return 可以旁觀時為 true。沒有對局或不開放旁觀時為 false。
     */
    fun allowsSpectating(tableId: Uuid): Boolean = observer.game(tableId)?.config?.flowConfig?.spectatingPolicy == SpectatingPolicy.ENABLED

    /**
     * 查詢伺服器開放、房間畫面可以選的規則，來自最近一次開啟這張桌子的回覆。
     *
     * @param tableId 桌子 UUID。
     * @return 開放的規則模組 ID，依伺服器設定的順序。沒收到開啟回覆時為 null。
     */
    fun selectableRuleModuleIds(tableId: Uuid): List<String>? = interactions[tableId]?.selectableRuleModuleIds

    /**
     * 查詢指定桌子的等待室快照。
     *
     * @param tableId 桌子 UUID。
     */
    fun roomSnapshot(tableId: Uuid): RoomSnapshot? = observer.room(tableId)

    /**
     * 查詢指定桌子的對局快照。
     *
     * @param tableId 桌子 UUID。
     */
    fun gameSnapshot(tableId: Uuid): TableStateSnapshot? = observer.game(tableId)?.game

    /**
     * 目前持有對局快照的桌子，包含本人所坐與正在旁觀的桌子。
     *
     * @return 桌子識別碼。
     */
    fun gameTableIds(): Set<Uuid> = observer.gameVenueIds()

    /**
     * 取得指定桌子目前對局中由 AI 操控的玩家。沒有對局快照時為空集合。
     *
     * @param tableId 桌子 UUID。
     */
    fun gameAiPlayerIds(tableId: Uuid): Set<Uuid> = observer.game(tableId)?.aiPlayerIds.orEmpty().toSet()

    /**
     * 取得只向該桌參與者本人同步的目前手牌分析，與目前對局快照來自同一份視圖。
     *
     * @param tableId 桌子 UUID。
     */
    fun handReadinessAnalysis(tableId: Uuid): HandReadinessSnapshot? = observer.game(tableId)?.handReadiness

    /**
     * 取得旁觀的牌桌中各家聽的牌與會放銃的牌，與目前對局快照來自同一份視圖。在場的玩家與看不到各家手牌的旁觀者沒有這份資料。
     *
     * @param tableId 桌子 UUID。
     * @return 各家的分析。沒有時為 null。
     */
    fun spectatorHandAnalysis(tableId: Uuid): SpectatorHandAnalysis? = observer.game(tableId)?.spectatorHandAnalysis

    /**
     * 依邏輯牌識別碼查詢指定桌子目前快照中的可見性與牌面。牌所屬的場次不是快照的場次時，視為不在目前對局範圍內。
     *
     * @param tableId 桌子 UUID。
     * @param matchId 牌所屬的場次。未知時為 null。
     * @param tileId 邏輯牌識別碼。未知時為 null。
     * @return 快照中的牌。查不到時為 null。
     */
    fun findManagedTileSnapshot(tableId: Uuid, matchId: Uuid?, tileId: Uuid?): IdentifiedTileSnapshot? = observer.findTile(tableId, matchId, tileId)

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
     * 找出本地玩家目前真正身處（不是被動旁觀）的桌子 ID，見 [ClientObserverStateStore.findVenueWhereSeated]。
     *
     * @param localPlayerId 本地玩家 UUID。
     */
    fun findTableWhereSeated(localPlayerId: Uuid): Uuid? = observer.findVenueWhereSeated(localPlayerId)

    /**
     * 開始一輪新的同步：清掉所有桌子的視圖、開啟位置與待開啟，並讓它們的畫面失效。之後只接受這一輪的視圖。
     *
     * 輪次不大於目前輪次時不做任何事。
     *
     * @param newEpoch 新的同步輪次。
     * @return 清掉內容的桌子。輪次被拒絕時為 null。
     */
    fun beginEpoch(newEpoch: Long): Set<Uuid>? {
        val cleared = observer.beginEpoch(newEpoch) ?: return null
        val opened = interactions.keys - cleared
        opened.forEach(observer::remove)
        interactions.clear()
        return cleared + opened
    }

    /**
     * 以伺服器送來的一般視圖整份替換一張桌子的內容。不是目前同步輪次的視圖直接丟棄；場地移除不經這裡，見 [removeTable]。
     *
     * - 看不到：移除這張桌子的內容、開啟位置與待開啟，並讓畫面失效。
     * - 空桌、房間或對局：取代內容。開啟位置不受影響，只由開啟回覆建立。
     * - 沒有帶桌子內容：只確認同步輪次，桌子內容不變。
     *
     * @param payload 一張桌子的一般視圖。
     * @return 已套用時為 true。
     */
    fun apply(payload: ObserverViewPayloadDto): Boolean {
        require(payload.base != ObserverBaseDto.Removed) { "A removed venue is not an ordinary view update." }
        val epoch = payload.epoch ?: return false
        if (epoch != observer.currentEpoch) return false
        val tableId = parseCanonicalUuid(payload.venueId)
        val applied = observer.apply(tableId, epoch, payload.base?.toContent())
        if (applied && payload.base == ObserverBaseDto.Hidden) interactions.remove(tableId)
        return applied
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
        val hasContent = observer.content(tableId) != null
        interactions[tableId] = ClientTableInteraction(
            location = location,
            pendingOpen = !hasContent,
            selectableRuleModuleIds = payload.selectableRuleModuleIds,
        )
        return hasContent
    }

    /**
     * 取出一張桌子的待開啟：開啟回覆比內容先到、而現在已有內容時，清掉待開啟並回傳 true。
     *
     * @param tableId 桌子 UUID。
     * @return 現在應該開啟畫面時為 true。
     */
    fun takePendingOpen(tableId: Uuid): Boolean {
        val interaction = interactions[tableId] ?: return false
        if (!interaction.pendingOpen || observer.content(tableId) == null) return false
        interactions[tableId] = interaction.copy(pendingOpen = false)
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
        observer.remove(tableId)
        interactions.remove(tableId)
    }

    /** 清除離開伺服器後不再有效的 client-side 狀態。之後要等新的同步輪次才接受視圖。 */
    fun clear() {
        interactions.keys.filter { observer.content(it) == null }.forEach(observer::remove)
        observer.clear()
        interactions.clear()
    }

    /**
     * 收到的桌子基底轉成領域內容。
     *
     * @return 桌子內容。
     */
    private fun ObserverBaseDto.toContent(): ClientVenueContent = when (this) {
        ObserverBaseDto.Removed -> error("A removed venue is not an ordinary view update.")
        ObserverBaseDto.Hidden -> ClientVenueContent.Hidden
        ObserverBaseDto.Vacant -> ClientVenueContent.Vacant
        is ObserverBaseDto.Room -> ClientVenueContent.Room(snapshot.toDomain(networkRegistries))
        is ObserverBaseDto.Game -> ClientVenueContent.Game(
            view = ClientGameView(
                matchId = parseCanonicalUuid(matchId),
                openingGeneration = openingGeneration,
                config = config.toDomain(networkRegistries),
                game = snapshot.toDomain(networkRegistries),
                aiPlayerIds = aiPlayerIds.map(::parseCanonicalUuid).distinct(),
                handReadiness = handReadinessAnalysis?.toDomain(),
                spectatorHandAnalysis = spectatorHandAnalysis?.toDomain(),
            ),
        )
    }
}
