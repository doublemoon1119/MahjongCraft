package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPosition
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.platform.BuiltInTileComponentViews
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderEntryPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderResetPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderSample
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderTimelines
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandRearrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandRowLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.LocalHandRelease
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.ObservedHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.PrivateHandLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TileDisplayInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.HandDeparturePath
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileDisplayMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileGroupMembership
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileMotionAnimationSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.remainingRowSlide
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileDisplayTransform
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileFaceProjection
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.hitProgress
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.laidFaceUp
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.liftedAlongFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.projectedFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.pulledOut
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.raisedAlongFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.tilted
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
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

    /** 本人立著的手牌往後傾斜的角度，每幀讀取一次。傾斜只改變本人看到的樣子。 */
    var ownHandTilt: () -> Float = { 0.0f }

    /** 本人立著的手牌整排移動多少，每幀讀取一次，傳入手牌在桌上還要一起滑多遠才停好。只改變本人看到的樣子。 */
    var ownHandOffset: (DiceAnimationVector) -> DiceAnimationVector = { DiceAnimationVector.ZERO }

    /** 傾斜與移動時，哪些牌跟著本人的手牌。摸牌與出牌時逐漸加入與離開。 */
    private val handMembership = TileGroupMembership()

    /** 剛摸到、還沒落在手牌旁邊的牌。 */
    private val landingIds = mutableSetOf<Uuid>()

    /** 滑鼠模式旁觀時要傾斜並移到鏡頭前面的手牌屬於哪張牌桌的誰。沒有時為 null，每幀讀取一次。 */
    var watchedHand: () -> Pair<Uuid, Uuid>? = { null }

    /** 旁觀時要攤開平放的手牌。沒有時為 null，每幀讀取一次。只改變本人看到的樣子。 */
    var laidHands: () -> TableHands? = { null }

    /** 要把透明牌的牌面投影到桌面上的手牌。沒有時為 null，每幀讀取一次。 */
    var projectedHands: () -> ProjectedHands? = { null }

    /** 本幀投影到桌面上的牌面。 */
    var projectedFaces: List<ProjectedFace> = emptyList()
        private set

    /** 攤開平放的牌，以牌實體 UUID 為鍵。放倒與立起時逐漸轉動。 */
    private val laidMembership = TileGroupMembership()

    /** 本人自己拖曳出來的手牌順序。 */
    val rearrangement = HandRearrangement()

    /** 上一幀前進 [rearrangement] 的世界時間。 */
    private var rearrangedAt: Double? = null

    /** 本幀本人的整排立牌在哪裡。沒有立牌時為 null。 */
    var ownRow: HandRowLine? = null
        private set

    /** 上一幀傾斜與移動的手牌屬於誰。 */
    private var posedPlayer: Uuid? = null

    /** 本人升起的手牌與高度，0 為原位，1 為完全升起，每幀讀取一次。只改變本人看到的樣子。 */
    var ownRaisedTiles: () -> Map<Uuid, Float> = { emptyMap() }

    /** 本幀升起的牌離原位多遠，以牌實體 UUID 為鍵。 */
    private var raisedOffsets: Map<Uuid, DiceAnimationVector> = emptyMap()

    /** 本人每張立牌最後一次在手牌中的位置，鳴出的牌從這裡離開。 */
    private val handPositions = mutableMapOf<Uuid, DiceAnimationVector>()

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
                        player to sample.order.copy(standing = rearrangement.arrange(sample.order.standing))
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
        raisedOffsets = emptyMap()
        layHands(tilesByTable, next, time)
        projectedFaces = projectFaces(tilesByTable, next, time)
        posedHand(nextSeatedFrame, time)?.let { posed -> poseHand(posed, tilesByTable[posed.tableId].orEmpty(), next) }
        ownRow = null
        nextSeatedFrame?.let { seated -> moveRearrangedTiles(seated, tilesByTable[seated.tableId].orEmpty(), next) }
        frame = next
        seatedFrame = nextSeatedFrame
    }

    /**
     * 一張牌桌上幾家的手牌。
     *
     * @property tableId 牌桌。
     * @property playerIds 手牌的主人。
     */
    data class TableHands(val tableId: Uuid, val playerIds: Set<Uuid>)

    /**
     * 讓 [laidHands] 的立牌在原地翻成牌面朝上，方向與和牌時攤開的手牌相同。
     *
     * 摸到的牌出現時就是平放的。打出或鳴出的牌，以及不再攤開的手牌，漸漸回到共享呈現。
     *
     * @param tilesByTable 各桌的牌。
     * @param transforms 本幀的顯示位置，直接更新。
     * @param time 世界時間，包含部分 tick。
     */
    private fun layHands(tilesByTable: Map<Uuid?, List<MahjongTileEntity>>, transforms: MutableMap<Uuid, TileDisplayTransform>, time: Double) {
        val laid = laidHands()
        val handIds = laid?.let { hands ->
            stateStore.gameSnapshot(hands.tableId)?.players?.filter { it.id in hands.playerIds }
                ?.flatMap { player -> player.hand.standingTiles.map { it.id } + listOfNotNull(player.hand.lastDrawn?.id) }
        }.orEmpty().toSet()
        val standing = if (laid == null || handIds.isEmpty()) {
            emptyList()
        } else {
            tilesByTable[laid.tableId].orEmpty().filter { it.tilePose == MahjongTilePose.STANDING && stateStore.snapshotTileId(it) in handIds }
        }
        laidMembership.update(
            inside = standing.mapTo(mutableSetOf()) { it.uuid.toKotlinUuid() },
            time = time,
            unseen = standing.filter { it.isInvisible }.mapTo(mutableSetOf()) { it.uuid.toKotlinUuid() },
        )
        if (laidMembership.tileIds.isEmpty()) return
        tilesByTable.values.forEach { tiles ->
            tiles.forEach tile@{ tile ->
                val id = tile.uuid.toKotlinUuid()
                val weight = laidMembership.weightOf(id)
                if (weight == 0.0) return@tile
                val shown = transforms[id] ?: tile.takeIf { !it.isInvisible }?.displayInput()?.sample(time) ?: return@tile
                transforms[id] = shown.laidFaceUp(weight)
            }
        }
    }

    /**
     * 要把透明牌的牌面投影到桌面上的手牌。
     *
     * @property tableId 牌桌。
     * @property playerIds 手牌的主人。
     * @property tabletopY 桌面的高度。
     */
    data class ProjectedHands(val tableId: Uuid, val playerIds: Set<Uuid>, val tabletopY: Double)

    /**
     * 投影到桌面上的一張牌面。
     *
     * @property tableId 所在的牌桌，決定牌組外觀。
     * @property tileId 牌的識別碼。
     * @property face 牌面。
     * @property size 牌的大小。
     * @property projection 投影的位置與濃淡。
     */
    data class ProjectedFace(val tableId: Uuid, val tileId: Uuid, val face: TileFaceView, val size: MahjongTileSize, val projection: TileFaceProjection)

    /**
     * 計算 [projectedHands] 中每張透明牌投影在桌面上的牌面。位置跟著手牌在桌上的樣子，不受手牌移到鏡頭前面影響。攤開平放的手牌已經看得到牌面，不投影。
     *
     * @param tilesByTable 各桌的牌。
     * @param transforms 本幀的顯示位置。
     * @param time 世界時間，包含部分 tick。
     * @return 看得到的投影。
     */
    private fun projectFaces(tilesByTable: Map<Uuid?, List<MahjongTileEntity>>, transforms: Map<Uuid, TileDisplayTransform>, time: Double): List<ProjectedFace> {
        val hands = projectedHands() ?: return emptyList()
        val players = stateStore.gameSnapshot(hands.tableId)?.players?.filter { it.id in hands.playerIds }.orEmpty()
        val tilesById = tilesByTable[hands.tableId].orEmpty()
            .filter { it.tilePose == MahjongTilePose.STANDING }
            .mapNotNull { tile -> stateStore.snapshotTileId(tile)?.let { it to tile } }
            .toMap()
        return players.flatMap { player ->
            val hand = (player.hand.standingTiles + listOfNotNull(player.hand.lastDrawn)).distinctBy { it.id }
            hand.mapNotNull { identified ->
                val face = identified.face?.takeIf { it.views[BuiltInTileComponentViews.TRANSPARENT] != null } ?: return@mapNotNull null
                val tile = tilesById[identified.id]?.takeIf { !it.isInvisible } ?: return@mapNotNull null
                val shown = transforms[tile.uuid.toKotlinUuid()] ?: tile.displayInput().sample(time)
                val projection = shown.projectedFace(size = tile.tileSize, tableY = hands.tabletopY)
                ProjectedFace(
                    tableId = hands.tableId,
                    tileId = identified.id,
                    face = face,
                    size = tile.tileSize,
                    projection = projection,
                ).takeIf { projection.opacity > 0.0f }
            }
        }
    }

    /**
     * 記下本人整排立牌的位置，並移動拖曳中與正在讓位的牌。拿起的牌往牌面的方向移出來，不會穿過其他牌。
     *
     * @param seated 本幀擺放本人手牌依據的資料。
     * @param tiles 桌上的牌。
     * @param transforms 本幀的顯示位置，直接更新。
     */
    private fun moveRearrangedTiles(seated: SeatedHandFrame, tiles: List<MahjongTileEntity>, transforms: MutableMap<Uuid, TileDisplayTransform>) {
        val elapsed = rearrangedAt?.let { (seated.worldTime - it).coerceAtLeast(0.0) } ?: 0.0
        rearrangedAt = seated.worldTime
        rearrangement.advance((elapsed * MILLISECONDS_PER_TICK).milliseconds)
        val tilesById = tiles.mapNotNull { tile -> tile.snapshotTileId(seated.matchId)?.let { it to tile } }.toMap()
        val order = rearrangement.arranged
        val (index, first) = order.withIndex().firstNotNullOfOrNull { (index, id) -> id?.let(tilesById::get)?.takeIf { transforms.containsKey(it.uuid.toKotlinUuid()) }?.let { index to it } } ?: return
        val shown = transforms.getValue(first.uuid.toKotlinUuid())
        val yaw = Math.toRadians(shown.yawDegrees.toDouble())
        val pitch = first.tileSize.width + first.tileSize.padding
        val step = DiceAnimationVector(x = cos(yaw) * pitch, y = 0.0, z = sin(yaw) * pitch)
        ownRow = HandRowLine(
            start = DiceAnimationVector(x = shown.position.x - step.x * index, y = shown.position.y, z = shown.position.z - step.z * index),
            step = step,
        )
        rearrangement.movingIds.forEach { tileId ->
            val tile = tilesById[tileId] ?: return@forEach
            val id = tile.uuid.toKotlinUuid()
            val current = transforms[id] ?: return@forEach
            val shift = rearrangement.shiftOf(tileId)
            transforms[id] = current.copy(
                position = DiceAnimationVector(x = current.position.x + step.x * shift, y = current.position.y, z = current.position.z + step.z * shift),
            ).pulledOut(distance = rearrangement.liftOf(tileId) * tile.tileSize.depth * PULLED_OUT_RATIO)
        }
    }

    /**
     * 要傾斜並移動的手牌。
     *
     * @property tableId 牌桌。
     * @property matchId 場次。
     * @property player 手牌的主人。
     * @property worldTime 世界時間，包含部分 tick。
     */
    private data class PosedHand(val tableId: Uuid, val matchId: Uuid, val player: MahjongPlayerSnapshot, val worldTime: Double)

    /**
     * 這一幀要傾斜並移動誰的手牌：正在旁觀的那一家，否則為本人。
     *
     * @param seated 本幀擺放本人手牌依據的資料。本人沒有對局時為 null。
     * @param time 世界時間，包含部分 tick。
     * @return 手牌。沒有時為 null。
     */
    private fun posedHand(seated: SeatedHandFrame?, time: Double): PosedHand? {
        val posed = watchedHand()?.let { (tableId, playerId) ->
            val matchId = stateStore.matchId(tableId) ?: return@let null
            val player = stateStore.gameSnapshot(tableId)?.players?.firstOrNull { it.id == playerId } ?: return@let null
            PosedHand(tableId, matchId, player, time)
        } ?: seated?.let { PosedHand(it.tableId, it.matchId, it.player, it.worldTime) }
        if (posed?.player?.id != posedPlayer) {
            posedPlayer = posed?.player?.id
            clearPose()
        }
        return posed
    }

    /** 清除傾斜與移動手牌時的暫存。 */
    private fun clearPose() {
        handMembership.clear()
        landingIds.clear()
        handPositions.clear()
    }

    /**
     * 讓本人或正在旁觀的那一家立著的手牌往後傾斜並整排移動，本人選中的牌沿著牌面升起，與旁邊的牌保持在同一個平面。
     *
     * 攤開、打出或鳴出的牌從當下的樣子漸漸回到共享呈現。摸到的牌出現時已經在手牌旁邊的位置上方，短短地落下。
     * 理牌與落下時沿著往後傾斜的牌面移動，不會往鏡頭靠近。
     *
     * @param posed 要傾斜並移動的手牌。
     * @param tiles 桌上的牌。
     * @param transforms 本幀的顯示位置，直接更新。
     */
    private fun poseHand(posed: PosedHand, tiles: List<MahjongTileEntity>, transforms: MutableMap<Uuid, TileDisplayTransform>) {
        val tilt = ownHandTilt()
        val raised = ownRaisedTiles()
        val hand = posed.player.hand
        val tilesById = tiles.mapNotNull { tile -> tile.snapshotTileId(posed.matchId)?.let { it to tile } }.toMap()
        val standingTiles = hand.standingTiles.filterNot { it.id == hand.lastDrawn?.id }.mapNotNull { tilesById[it.id] }
        val offset = ownHandOffset(slideOf(standingTiles, transforms))
        if (tilt == 0.0f && raised.isEmpty() && offset == DiceAnimationVector.ZERO) {
            clearPose()
            return
        }
        val offsets = mutableMapOf<Uuid, DiceAnimationVector>()
        val handIds = (hand.standingTiles.map { it.id } + listOfNotNull(hand.lastDrawn?.id)).toSet()
        val ownLayout = slots[SlotKey(posed.tableId, posed.matchId, posed.player.id)]?.layout
        val standingIds = tilesById.filter { (tileId, tile) ->
            (tileId in handIds || ownLayout?.arranges(tileId) == true) && tile.tilePose == MahjongTilePose.STANDING
        }.keys
        val unseenIds = standingIds.filter { tilesById.getValue(it).isInvisible }.toSet()
        handMembership.update(standingIds, posed.worldTime, unseenIds)
        landingIds += unseenIds
        landingIds.retainAll(standingIds)
        // 越過其他牌的牌會先移到半空中，最低的才是手牌停好的高度。
        val restingY = standingIds.minOfOrNull { tilesById.getValue(it).y }
        handPositions.keys.retainAll(handMembership.tileIds)
        val laidIds = posed.player.laidTileIds()
        handMembership.tileIds.forEach { tileId ->
            val tile = tilesById[tileId] ?: return@forEach
            val id = tile.uuid.toKotlinUuid()
            val shown = transforms[id] ?: tile.takeIf { !it.isInvisible }?.displayInput()?.sample(posed.worldTime) ?: return@forEach
            if (tileId in standingIds) handPositions[tileId] = shown.position
            if (tileId !in unseenIds && restingY != null && shown.position.y - restingY < RESTING_TOLERANCE) landingIds -= tileId
            val departedTicks = if (tileId in standingIds || tileId !in laidIds) null else handMembership.departedTicks(tileId)
            // 鳴出的牌升起時仍留在手牌原本的位置，往副露移動時才離開。
            val weight = if (departedTicks == null) handMembership.weightOf(tileId) else handMembership.departureWeightOf(tileId) * (1 - HandDeparturePath.travel(departedTicks))
            val moving = when {
                departedTicks != null -> departing(shown, handPositions[tileId], departedTicks, tilt, tile.tileSize)
                restingY == null -> shown
                else -> shown.landing(tileId, restingY).liftedAlongFace(restingY = restingY, degrees = tilt.toDouble(), weight = weight)
            }
            val tilted = moving.tilted((tilt * weight).toFloat()).let {
                val position = DiceAnimationVector(
                    x = it.position.x + offset.x * weight,
                    y = it.position.y + offset.y * weight,
                    z = it.position.z + offset.z * weight,
                )
                it.copy(position = position)
            }
            val height = raised[tileId]?.let { it * tile.tileSize.height * RAISED_RATIO }
            val lifted = if (height == null) tilted else tilted.raisedAlongFace(tilted.poseDegrees.toDouble(), height)
            if (height != null) {
                val (from, to) = tilted.position to lifted.position
                offsets[id] = DiceAnimationVector(to.x - from.x, to.y - from.y, to.z - from.z)
            }
            transforms[id] = lifted
        }
        raisedOffsets = offsets
    }

    /**
     * 摸到的牌落下時離手牌多高。手牌移到鏡頭前面時，沿用桌上的高度會從很遠的地方落下。
     *
     * @receiver 共用的路徑在這一刻的位置。
     * @param tileId 牌的識別碼。
     * @param restingY 手牌停好時的高度。
     * @return 這一刻的位置。不是正在落下的牌時不變。
     */
    private fun TileDisplayTransform.landing(tileId: Uuid, restingY: Double): TileDisplayTransform = if (tileId in landingIds) copy(position = position.copy(y = restingY + (position.y - restingY) * LANDING_HEIGHT_RATIO)) else this

    /**
     * 本人的立牌在桌上還要一起滑多遠才停好，見 [remainingRowSlide]。
     *
     * @param tiles 本人的立牌，不含剛摸到的牌。
     * @param transforms 本幀的顯示位置。
     * @return 這一刻離停好的位置多遠。沒有一起移動時為零。
     */
    private fun slideOf(tiles: List<MahjongTileEntity>, transforms: Map<Uuid, TileDisplayTransform>): DiceAnimationVector {
        val shown = tiles.map { transforms[it.uuid.toKotlinUuid()] ?: return DiceAnimationVector.ZERO }
        val yaw = Math.toRadians(shown.firstOrNull()?.yawDegrees?.toDouble() ?: return DiceAnimationVector.ZERO)
        val distance = remainingRowSlide(
            displayed = shown.map { it.position.x * cos(yaw) + it.position.z * sin(yaw) },
            settled = tiles.map { it.x * cos(yaw) + it.z * sin(yaw) },
        )
        return DiceAnimationVector(x = cos(yaw) * distance, y = 0.0, z = sin(yaw) * distance)
    }

    /**
     * 鳴出的牌先升到手牌上方再移到副露，見 [HandDeparturePath]。
     *
     * @param shown 共用的路徑在這一刻的位置。
     * @param start 離開手牌之前的位置。不知道時為 null。
     * @param ticks 離開手牌多久。
     * @param tilt 手牌往後傾斜的角度。
     * @param size 牌的大小。
     * @return 這一刻的位置。
     */
    private fun departing(shown: TileDisplayTransform, start: DiceAnimationVector?, ticks: Double, tilt: Float, size: MahjongTileSize): TileDisplayTransform {
        val from = start ?: return shown
        val travel = HandDeparturePath.travel(ticks)
        val position = DiceAnimationVector(
            x = from.x + (shown.position.x - from.x) * travel,
            y = from.y + (shown.position.y - from.y) * travel,
            z = from.z + (shown.position.z - from.z) * travel,
        )
        return shown.copy(position = position).raisedAlongFace(tilt.toDouble(), HandDeparturePath.lift(ticks) * HandDeparturePath.LIFT_RATIO * size.height)
    }

    /** 已經鳴出或移出手牌的牌。 */
    private fun MahjongPlayerSnapshot.laidTileIds(): Set<Uuid> = (hand.melds.flatMap { it.tiles } + setAsideTiles).map { it.id }.toSet()

    /**
     * 一家鳴出或移出手牌的牌是否還有正要離開手牌的。這時還不知道副露會佔多少位置。
     *
     * @param tableId 桌子。
     * @param playerId 玩家。
     * @return 有牌還立著時為 true。
     */
    fun awaitsLaidTiles(tableId: Uuid, playerId: Uuid): Boolean {
        val laidIds = stateStore.gameSnapshot(tableId)?.players?.firstOrNull { it.id == playerId }?.laidTileIds()?.takeIf { it.isNotEmpty() } ?: return false
        val level = Minecraft.getInstance().level ?: return false
        return level.entitiesForRendering()
            .filterIsInstance<MahjongTileEntity>()
            .any { it.managedTableId == tableId && it.tilePose == MahjongTilePose.STANDING && stateStore.snapshotTileId(it) in laidIds }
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
     * 一家的手牌全部排在桌上時佔的大小。寬度以含鳴牌與摸牌的張數計算，摸牌與出牌前後不變。
     *
     * @param tableId 桌子。
     * @param playerId 玩家。
     * @return 手牌佔的大小。不在這張桌子的對局中時為 null。
     */
    fun handSize(tableId: Uuid, playerId: Uuid): HandSize? {
        val snapshot = stateStore.gameSnapshot(tableId) ?: return null
        val hand = snapshot.players.firstOrNull { it.id == playerId }?.hand ?: return null
        val size = tileSize(snapshot.config)
        val standing = hand.standingTiles.map { it.id }.filterNot { it == hand.lastDrawn?.id }.size
        return HandSize.of(standing = standing, melds = hand.melds.size, size = size)
    }

    /**
     * 本人的手牌全部排在桌上時佔的大小。
     *
     * @property width 整排的寬度。
     * @property standingReach 從立牌的中間到最右邊那張立牌右側的距離，不含摸牌的位置。
     * @property drawnReach 從立牌的中間到摸牌位置左側的距離。
     * @property rightReach 從立牌的中間到右端的距離。摸牌的位置一律預留，不論目前有沒有摸到的牌。
     * @property tileSize 一張牌的大小。
     */
    data class HandSize(
        val width: Double,
        val standingReach: Double,
        val drawnReach: Double,
        val rightReach: Double,
        val tileSize: MahjongTileSize,
    ) {
        /** 計算的入口。 */
        companion object {
            /** 一組鳴牌佔手牌的張數。 */
            private const val TILES_PER_MELD: Int = 3

            /** 摸牌位與手牌之間的空隙是幾張牌寬。 */
            private const val DRAWN_GAP_COLUMNS: Double = 0.5

            /**
             * 依張數計算手牌佔的大小。
             *
             * @param standing 立牌的張數，不含剛摸到的牌。
             * @param melds 副露的組數。
             * @param size 一張牌的大小。
             * @return 手牌佔的大小。
             */
            fun of(standing: Int, melds: Int, size: MahjongTileSize): HandSize {
                // 鳴牌後還沒出牌時多一張，以三張一組換算後不受影響。
                val columns = (standing / TILES_PER_MELD + melds) * TILES_PER_MELD + 2 + DRAWN_GAP_COLUMNS
                val pitch = size.width + size.padding
                return HandSize(
                    width = columns * pitch,
                    standingReach = (standing * pitch - size.padding) / 2,
                    drawnReach = standing * pitch / 2 + DRAWN_GAP_COLUMNS * size.width + size.padding / 2,
                    rightReach = (standing / 2.0 + DRAWN_GAP_COLUMNS + 1) * pitch,
                    tileSize = size,
                )
            }
        }
    }

    /**
     * 一家平放在桌上的副露與移出手牌的牌，例如花牌。還沒放平的不包含在內。
     *
     * @param tableId 桌子。
     * @param playerId 玩家。
     * @return 每張牌的世界範圍。
     */
    fun laidTileBoxes(tableId: Uuid, playerId: Uuid): List<AABB> {
        val player = stateStore.gameSnapshot(tableId)?.players?.firstOrNull { it.id == playerId } ?: return emptyList()
        val laidIds = player.laidTileIds()
        val level = Minecraft.getInstance().level ?: return emptyList()
        return level.entitiesForRendering()
            .filterIsInstance<MahjongTileEntity>()
            .filter { it.managedTableId == tableId && it.tilePose != MahjongTilePose.STANDING && stateStore.snapshotTileId(it) in laidIds }
            .map { it.boundingBox }
    }

    /**
     * 一家的立牌在桌上排好的位置，不含剛摸到的牌。
     *
     * @param tableId 桌子。
     * @param playerId 玩家。
     * @return 每張牌的世界 X 與 Z 座標。有任何一張找不到時為空清單。
     */
    fun standingPositions(tableId: Uuid, playerId: Uuid): List<Pair<Double, Double>> {
        val hand = stateStore.gameSnapshot(tableId)?.players?.firstOrNull { it.id == playerId }?.hand ?: return emptyList()
        val standingIds = hand.standingTiles.map { it.id }.toSet() - setOfNotNull(hand.lastDrawn?.id)
        val level = Minecraft.getInstance().level ?: return emptyList()
        val positions = level.entitiesForRendering()
            .filterIsInstance<MahjongTileEntity>()
            .filter { it.managedTableId == tableId && stateStore.snapshotTileId(it) in standingIds }
            .map { it.x to it.z }
        return positions.takeIf { it.size == standingIds.size }.orEmpty()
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
     * 一條線從 [start] 到 [end] 最先在哪裡碰到牌。本機排列的牌使用貼著牌的範圍，傾斜而相鄰的牌不會互相遮住。
     * 升起的牌連同原位一起算，游標停在牌的下緣時不會因為牌升起而落空。
     *
     * @param entity 要選取的牌張。
     * @param start 線的起點。
     * @param end 線的終點。
     * @return 碰到的位置。沒有碰到時為 null。
     */
    fun hitPoint(entity: MahjongTileEntity, start: Vec3, end: Vec3): Vec3? {
        val transform = display(entity) ?: return entity.boundingBox.clip(start, end).orElse(null)
        val raised = raisedOffsets[entity.uuid.toKotlinUuid()]
        return listOfNotNull(DiceAnimationVector.ZERO, raised).mapNotNull { offset ->
            transform.hitProgress(
                size = entity.tileSize,
                start = DiceAnimationVector(start.x + offset.x, start.y + offset.y, start.z + offset.z),
                end = DiceAnimationVector(end.x + offset.x, end.y + offset.y, end.z + offset.z),
            )
        }.minOrNull()?.let { start.lerp(end, it) }
    }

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
        raisedOffsets = emptyMap()
        posedPlayer = null
        clearPose()
        laidMembership.clear()
        projectedFaces = emptyList()
        rearrangement.clear()
        rearrangedAt = null
        ownRow = null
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

    private companion object {
        /** 選中的牌完全升起時，沿著牌面離原位多少個牌高。 */
        const val RAISED_RATIO: Double = 0.3

        /** 摸到的牌落下時，離手牌的高度是桌上共用高度的幾倍，約為 0.8 個牌高。 */
        const val LANDING_HEIGHT_RATIO: Double = 0.3

        /** 離手牌停好的高度小於這個距離時，視為已經落下。 */
        const val RESTING_TOLERANCE: Double = 1e-4

        /** 拖曳的手牌往牌面的方向移出幾個牌厚，不會碰到同一排的牌。 */
        const val PULLED_OUT_RATIO: Double = 1.15

        /** 一個 tick 的毫秒數。 */
        const val MILLISECONDS_PER_TICK: Double = 50.0
    }
}
