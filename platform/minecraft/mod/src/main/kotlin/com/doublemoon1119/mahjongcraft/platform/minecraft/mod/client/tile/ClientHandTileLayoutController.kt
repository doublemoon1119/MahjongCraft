package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPosition
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderEntryPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderResetPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderSample
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderTimelines
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.LocalHandRelease
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.ObservedHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.PrivateHandLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TileDisplayInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileDisplayMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileMotionAnimationSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileDisplayTransform
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.phys.AABB
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 在每幀開始時讀取原生牌張資料，為渲染與命中建立同一份本機手牌布局。
 *
 * - 本人的手牌排列取自伺服器送來的時間軸，與共享呈現的牌張動作同時生效，選用規則見 [HandOrderTimelines.seatedOrder]。
 * - 快照的手牌是交易結束時的結果，只在沒有可用的時間軸時使用。
 * - 時間軸只在接受新的同步輪次或連線結束時清除，桌子看不到或被移除時保留。
 * - 別人的手牌有看得到牌面的立牌時，看得到的牌排在左邊並依規則牌序排列，見 [ObservedHandOrder]。
 * - 本人所坐的桌子與旁觀的桌子都適用。
 *
 * @property stateStore 已按本人視角裁切的對局快照。
 * @property moduleRegistry 取得各桌規則牌序。
 * @property tileLayoutProfiles 取得各桌規則的牌大小，排列的牌距與越過其他牌的高度跟著它。
 * @property probes 開發工具觀察擺放與排列紀錄的探針，見 [HandTileRenderProbe]。
 */
class ClientHandTileLayoutController(
    private val stateStore: ClientMahjongStateStore,
    private val moduleRegistry: MahjongModuleRegistry,
    private val tileLayoutProfiles: TableTileLayoutProfileRegistry,
    private val probes: HandTileRenderProbes,
) {
    /** 每一家由本機排列的手牌各自的連續布局，以桌子與玩家索引。 */
    private val slots = mutableMapOf<SlotKey, Slot>()

    /** 本幀絕對顯示位置，以牌實體 UUID 為鍵。讀取時不再重新計算或改變過渡。 */
    private var frame: Map<Uuid, TileDisplayTransform> = emptyMap()

    /** 本幀擺放本人手牌依據的資料。本幀沒有擺放本人手牌時為 null。 */
    private var seatedFrame: SeatedHandFrame? = null

    /** 最近建立布局的世界實例，避免不同連線共用同一個時間值。 */
    private var world: ClientLevel? = null

    /** 記錄收到跳號的手牌排列項目。 */
    private val logger = mahjongCraftLogger(ClientHandTileLayoutController::class)

    /** 各桌的本人手牌排列時間軸。跨回合保留，由伺服器在發牌開始時送出空排列來結束上一局。 */
    private val timelines = HandOrderTimelines()

    /** 最近一次解析牌序的規則設定與結果，同一桌的設定在對局中不變。 */
    private val tileOrders = mutableMapOf<MahjongRuleConfig, Comparator<Tile>?>()

    /** 擺放幀號，每次 [beginFrame] 加一。供開發工具判斷資料屬於哪一幀，見 [HandTileRenderProbe]。 */
    var layoutFrame: Long = 0
        private set

    /** 本幀是否有需要替換原版位置的牌張。 */
    val hasOverrides: Boolean get() = frame.isNotEmpty()

    /**
     * 由 GameRenderer 的幀起點呼叫一次，之後所有呈現讀取相同結果。
     *
     * @param client 目前客戶端。
     * @param tickDelta 本幀部分 tick。
     */
    fun beginFrame(client: Minecraft, tickDelta: Float) {
        layoutFrame++
        buildFrame(client, tickDelta)
        if (probes.active) probes.layoutSampled(layoutFrame, seatedFrame)
    }

    /**
     * 建立這一幀的布局，見 [beginFrame]。
     *
     * @param client 目前客戶端。
     * @param tickDelta 本幀部分 tick。
     */
    private fun buildFrame(client: Minecraft, tickDelta: Float) {
        val currentWorld = client.level ?: return clear()
        val localId = client.player?.uuid?.toKotlinUuid() ?: return clear()
        if (world !== currentWorld) {
            clear()
            world = currentWorld
        }
        val time = currentWorld.gameTime.toDouble() + tickDelta
        val seatedTableId = stateStore.findTableWhereSeated(localId)
        val tilesByTable = currentWorld.entitiesForRendering().asSequence().filterIsInstance<MahjongTileEntity>()
            .filter { !it.isRemoved }
            .groupBy { it.managedTableId }
        val active = mutableSetOf<SlotKey>()
        val next = mutableMapOf<Uuid, TileDisplayTransform>()
        var nextSeatedFrame: SeatedHandFrame? = null
        stateStore.gameTableIds().forEach { tableId ->
            val snapshot = stateStore.gameSnapshot(tableId) ?: return@forEach
            val matchId = stateStore.matchId(tableId)
            val tilesBySnapshotId = tilesByTable[tableId].orEmpty().mapNotNull { tile -> tile.snapshotTileId(matchId)?.let { it to tile } }.toMap()
            val inputs = tilesBySnapshotId.mapValues { (_, tile) -> tile.displayInput() }
            val faceUpIds = snapshot.tilePoseStates.filter { it.pose == TilePose.FACE_UP }.mapTo(mutableSetOf()) { it.tileId }
            val own = if (tableId == seatedTableId) {
                snapshot.players.firstOrNull { it.id == localId }?.let { player ->
                    seatedSample(tableId, player, time)?.let { sample ->
                        nextSeatedFrame = stateStore.matchId(tableId)?.let { matchId ->
                            stateStore.openingGeneration(tableId)?.let { openingGeneration ->
                                SeatedHandFrame(
                                    tableId = tableId,
                                    sample = sample,
                                    player = player,
                                    matchId = matchId,
                                    openingGeneration = openingGeneration,
                                    worldTime = time,
                                    handMoving = false,
                                )
                            }
                        }
                        player to sample.order
                    }
                }
            } else {
                null
            }
            val tileOrder = tileOrder(snapshot.config)
            val targets = inputs.mapValues { it.value.target }
            val observed = if (tileOrder == null) {
                emptyList()
            } else {
                snapshot.players.filterNot { it.id == own?.first?.id }
                    .mapNotNull { player -> ObservedHandOrder.arrange(player.hand, tileOrder, targets)?.let { player to it } }
            }
            val arranged = listOfNotNull(own) + observed
            arranged.forEach { (player, order) ->
                val key = SlotKey(tableId, matchId, player.id)
                active += key
                val layout = slot(key, snapshot).layout
                next += layout.update(
                    time = time,
                    standingOrder = order.standing,
                    drawnId = order.drawnId,
                    inputs = inputs,
                    releaseHand = LocalHandRelease.isReleased(
                        handIds = (player.hand.standingTiles.map { it.id } + listOfNotNull(player.hand.lastDrawn?.id)).toSet(),
                        faceUpIds = faceUpIds,
                    ),
                    releaseTileIds = faceUpIds,
                    unsortedIds = order.unsortedIds,
                    releaseOnMoveIds = LocalHandRelease.releaseOnMoveIds(
                        ownerId = player.id,
                        handIds = (order.standing.filterNotNull() + listOfNotNull(order.drawnId)).toSet(),
                        finishedPlayerIds = snapshot.finishedPlayerIds,
                        publicEvidenceIds = snapshot.publicEvidenceTileIds,
                    ),
                ).mapNotNull { (tileId, transform) -> tilesBySnapshotId[tileId]?.let { tile -> tile.uuid.toKotlinUuid() to transform } }
                if (player.id == own?.first?.id) nextSeatedFrame = nextSeatedFrame?.copy(handMoving = layout.isMoving())
            }
        }
        slots.keys.retainAll(active)
        frame = next
        seatedFrame = nextSeatedFrame
    }

    /**
     * 本人手牌的排列與來源，見 [HandOrderTimelines.sample]。沒有可用的時間軸（例如剛重新連線）時用快照的權威手牌。
     *
     * @param tableId 本人所坐的桌子。
     * @param player 本人的玩家快照。
     * @param time 世界時間，包含部分 tick。
     * @return 排列與來源。桌子還沒有對局的場次時為 null。
     */
    private fun seatedSample(tableId: Uuid, player: MahjongPlayerSnapshot, time: Double): HandOrderSample? {
        val matchId = stateStore.matchId(tableId) ?: return null
        val openingGeneration = stateStore.openingGeneration(tableId) ?: return null
        return timelines.sample(tableId, matchId, openingGeneration, time) {
            PrivateHandOrder(
                standing = player.hand.standingTiles.map { it.id }.filterNot { it == player.hand.lastDrawn?.id },
                drawnId = player.hand.lastDrawn?.id,
                unsortedIds = emptyList(),
            )
        }
    }

    /**
     * 供自動測試讀取本人在一張桌子採用的手牌排列與來源，選用規則與擺放相同。
     *
     * @param tableId 桌子。
     * @param localId 本人。
     * @param time 世界時間，包含部分 tick。
     * @return 排列與來源。本人不在這張桌子的對局快照中，或桌子還沒有對局的場次時為 null。
     */
    @MahjongCraftPlatformApi
    fun seatedHandOrderSample(tableId: Uuid, localId: Uuid, time: Double): HandOrderSample? {
        val player = stateStore.gameSnapshot(tableId)?.players?.firstOrNull { it.id == localId } ?: return null
        return seatedSample(tableId, player, time)
    }

    /**
     * 供自動測試讀取本幀擺放本人手牌依據的資料。
     *
     * @param tableId 桌子。
     * @return 本幀擺放本人在這張桌子的手牌依據的資料。本幀沒有擺放本人在這張桌子的手牌時為 null。
     */
    @MahjongCraftPlatformApi
    fun seatedHandFrame(tableId: Uuid): SeatedHandFrame? = seatedFrame?.takeIf { it.tableId == tableId }

    /**
     * 供自動測試確認一張桌子目前保留哪些開局的手牌排列時間軸，包含只收到開頭、還沒有項目的時間軸。
     *
     * @param tableId 桌子。
     * @param matchId 場次。
     * @return 保留的時間軸的開局世代。
     */
    @MahjongCraftPlatformApi
    fun handOrderTimelineGenerations(tableId: Uuid, matchId: Uuid): Set<Long> = timelines.openingGenerations(tableId, matchId)

    /**
     * 供自動測試確認伺服器送出的手牌排列項目是否都已收到，見 [HandOrderTimelines.nextSequence]。
     *
     * @param tableId 桌子。
     * @param logId 伺服器的排列紀錄。
     * @return 下一個待收序號。沒有保存這份紀錄時為 null。
     */
    @MahjongCraftPlatformApi
    fun handOrderNextSequence(tableId: Uuid, logId: Uuid): Long? = timelines.nextSequence(tableId, logId)

    /**
     * 取得這一家的布局。換回合（包含連莊）時清除上一輪的暫存。
     *
     * @param key 桌子與玩家。
     * @param snapshot 桌況快照。
     * @return 這一家的布局。
     */
    private fun slot(key: SlotKey, snapshot: TableStateSnapshot): Slot {
        val round = Round(snapshot.roundNumber, snapshot.roundPosition, snapshot.comboCount)
        val existing = slots[key]
        if (existing != null && existing.round == round) return existing
        existing?.layout?.clear()
        return Slot(round, PrivateHandLayout(tileSize(snapshot.config))).also { slots[key] = it }
    }

    /**
     * 解析該桌規則的牌大小。規則無法解析時使用標準大小。
     *
     * @param config 該桌規則設定。
     * @return 桌上的牌大小。
     */
    private fun tileSize(config: MahjongRuleConfig): MahjongTileSize = runCatching {
        tileLayoutProfiles.profileFor(moduleRegistry.getModule(config).id).tileSize
    }.getOrDefault(MahjongTileSize.BASE)

    /**
     * 解析該桌規則的牌序。未註冊的規則不排列。
     *
     * @param config 該桌規則設定。
     * @return 規則牌序，或無法解析時為 null。
     */
    private fun tileOrder(config: MahjongRuleConfig): Comparator<Tile>? = tileOrders.getOrPut(config) {
        runCatching { moduleRegistry.getModule(config).tileOrder }.getOrNull()
    }

    /**
     * 讀取原生牌張的共享位置與動作。
     *
     * @receiver 原生牌張。
     * @return 布局使用的牌張資料。
     */
    private fun MahjongTileEntity.displayInput(): TileDisplayInput = TileDisplayInput(
        target = TileDisplayTransform(
            position = DiceAnimationVector(x, y, z),
            yawDegrees = yRot,
            poseDegrees = tilePose.rotationDegrees,
        ),
        motion = takeIf { it.animating && it.animationDurationTicks > 0 }?.let {
            TileDisplayMotion(
                startedAt = it.animationStartGameTime,
                spec = TileMotionAnimationSpec(
                    durationTicks = it.animationDurationTicks,
                    arcHeight = it.animationArcHeight,
                    startPoseRotationDegrees = it.animationStartPoseRotationDegrees,
                    endPoseRotationDegrees = it.animationEndPoseRotationDegrees,
                    easeRotation = it.animationEaseRotation,
                    liftCarryLower = it.animationLiftCarryLower,
                    leanDegrees = it.animationLeanDegrees,
                    slide = it.animationSlide,
                ),
                startOffset = it.animationStartOffset,
                startYawOffset = it.animationStartYawOffsetDegrees,
            )
        },
        visible = !isInvisible,
    )

    /**
     * 讀取本幀已計算的顯示結果。沒有接管時由原版共享動畫繪製。
     *
     * @param entity 要繪製或選取的牌張。
     * @return 本幀絕對位置與姿態。不是本機排列的牌時為 null。
     */
    fun display(entity: MahjongTileEntity): TileDisplayTransform? = if (entity.level() === world) frame[entity.uuid.toKotlinUuid()] else null

    /**
     * 依本人看見的位置與翻轉角建立包圍盒。未接管的牌保留原生結果。
     *
     * @param entity 要進行視線選取或裁切的牌張。
     * @return 本幀顯示位置的保守包圍盒。
     */
    fun adjustedBox(entity: MahjongTileEntity): AABB {
        val transform = display(entity) ?: return entity.boundingBox
        val angle = Math.toRadians(transform.poseDegrees.toDouble())
        val size = entity.tileSize
        val height = abs(cos(angle)) * size.height + abs(sin(angle)) * size.depth
        // 沿用原生的正方形底面包圍方式，旋轉時仍包住整張牌。
        val width = max(
            a = size.width,
            b = abs(sin(angle)) * size.height + abs(cos(angle)) * size.depth,
        )
        val position = transform.position
        return AABB(
            position.x - width / 2,
            position.y,
            position.z - width / 2,
            position.x + width / 2,
            position.y + height,
            position.z + width / 2,
        )
    }

    /**
     * 開始接收伺服器送來的一份本人手牌排列紀錄。不是目前同步輪次的封包丟棄。
     *
     * @param payload 線路資料。
     */
    fun receive(payload: HandOrderResetPayloadDto) {
        if (payload.epoch != stateStore.currentEpoch) return
        val venueId = parseCanonicalUuid(payload.venueId)
        val matchId = parseCanonicalUuid(payload.matchId)
        val applied = timelines.reset(
            venueId = venueId,
            matchId = matchId,
            openingGeneration = payload.openingGeneration,
            logId = parseCanonicalUuid(payload.logId),
            firstSequence = payload.firstSequence,
            backfill = payload.backfill,
        )
        if (applied && probes.active) probes.handOrderResetApplied(layoutFrame, venueId, matchId, payload.openingGeneration)
    }

    /**
     * 收下伺服器送來的本人手牌排列項目。不是目前同步輪次的封包丟棄。
     *
     * @param payload 線路資料。
     */
    fun receive(payload: HandOrderEntryPayloadDto) {
        if (payload.epoch != stateStore.currentEpoch) return
        val result = timelines.entry(
            venueId = parseCanonicalUuid(payload.venueId),
            logId = parseCanonicalUuid(payload.logId),
            sequence = payload.sequence,
            entry = PrivateHandOrderEntry(
                effectiveAt = payload.effectiveGameTime,
                order = PrivateHandOrder(
                    standing = payload.standingTileIds.map { id -> id?.let(::parseCanonicalUuid) },
                    drawnId = payload.drawnTileId?.let(::parseCanonicalUuid),
                    unsortedIds = payload.unsortedTileIds.map(::parseCanonicalUuid),
                ),
            ),
        )
        if (result == HandOrderTimelines.EntryResult.SKIPPED) {
            logger.debug("Received a hand order entry out of sequence: venueId={} sequence={}", payload.venueId, payload.sequence)
        }
    }

    /** 接受新的同步輪次時清除所有桌子的時間軸。之後的時間軸由伺服器重新送出。 */
    fun beginEpoch() {
        timelines.clear()
    }

    /** 連線開始或結束時清除所有桌子的時間軸與目前布局。 */
    fun clearSession() {
        timelines.clear()
        tileOrders.clear()
        clear()
    }

    /** 清除世界與所有布局的過渡，不保留上一輪的牌位。時間軸保留，本人排列仍依它生效。 */
    fun clear() {
        slots.values.forEach { it.layout.clear() }
        slots.clear()
        frame = emptyMap()
        seatedFrame = null
        world = null
    }

    /**
     * 一家手牌布局的身分。
     *
     * @property tableId 桌子。
     * @property matchId 布局所屬的場次。換場時建立新的布局，不沿用舊場同一個牌識別碼的位置。
     * @property playerId 手牌的主人。
     */
    private data class SlotKey(val tableId: Uuid, val matchId: Uuid?, val playerId: Uuid)

    /**
     * 一家手牌的布局與它所屬的回合。
     *
     * @property round 建立布局時的回合。
     * @property layout 連續布局計算器。
     */
    private class Slot(val round: Round, val layout: PrivateHandLayout)

    /**
     * 回合身分，包含連莊時會變動的本場數。
     *
     * @property roundNumber 回合序號。
     * @property roundPosition 規則的回合位置。
     * @property comboCount 本場數，辨識同局連莊。
     */
    private data class Round(
        val roundNumber: Int,
        val roundPosition: MatchRoundPosition,
        val comboCount: Int,
    )
}
