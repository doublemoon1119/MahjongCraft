package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.ShowcaseCardSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationEffectEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongPlayerInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRoundInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 在伺服器上記錄指定牌桌的對局與演出變化，讓自動測試以伺服器上的先後與遊戲時間判斷，不受客戶端輪詢的間隔影響。
 *
 * - 只記錄 [watch] 開始到 [stop] 之間的牌桌。每一筆紀錄都有遞增的序號，用來判斷先後；遊戲時間只用來比對期限。
 * - 每一刻開始與結束時各在伺服器執行緒取樣一次，記下取樣當下主世界的遊戲時間。一刻開始時遊戲時間還沒前進，
 *   所以兩刻之間在伺服器執行緒完成的變化，記下的是它發生時的遊戲時間。
 * - [mark] 在伺服器執行緒立刻取樣一次並回傳它的序號，測試以它區分某個動作之前與之後的紀錄。
 * - 牌：範圍內出現過的這張桌子的牌，之後依識別碼追蹤，不論是否還在範圍內。記下第一次取樣時的狀態與之後每一次改變；
 *   牌不在主世界時狀態為 null。
 * - 每次取樣的序號與遊戲時間都會記下，測試可以逐次判斷某段期間內每次取樣時的狀態。
 * - 局況顯示：範圍內這張桌子的玩家資訊與場況顯示，依識別碼記下是否隱形的改變；不在主世界時為 null。
 * - 演出實體：這張桌子的和牌慶祝、展示舞台、結算面板與流局舞台。正式生成通道每次要生成時就記下序號、遊戲時間、
 *   等待點是否關著、種類、預定結束時間與範圍內當下有哪些種類的局況顯示，同一刻內生成又移除的也記得到。
 *   生成通道回報那次生成交出的實體物件加入了世界時，那次生成標記為已加入。
 * - 取樣或開始追蹤時看到的演出實體物件，若不是某次生成加入的那一個，例如開始記錄之前就存在、從存檔載入或識別碼重複的另一個物件，
 *   它的紀錄標記為來源不明。生成進行中開始追蹤的正是那次生成的物件時，等生成回報結果再決定；回報沒有加入世界時標記為來源不明。
 *   生成通道不允許重入，每次生成依交出的實體物件對上自己的結果。沒有結果就結束的生成（例如加入世界時拋出例外），
 *   在同一個物件再次生成或下一次取樣時不算加入；那段期間它已開始追蹤時標記為來源不明。
 * - 對局：這張桌子的權威對局物件換掉時記下一筆，保留整份對局供測試比對。對局每次寫入都換成新的物件。
 *
 * @property authoritativeStore 讀取牌桌對局的權威狀態。
 * @property presentationGate 記下演出實體生成時牌桌的等待點是否關著。
 * @property spawnFault 在正式生成通道觀察演出實體的生成。
 */
internal class DebugTableTickRecorder(
    private val authoritativeStore: AuthoritativeStateStore,
    private val presentationGate: DebugTablePresentationGate,
    private val spawnFault: DebugEntitySpawnFault,
) {
    /** 正在記錄的牌桌。 */
    private val tables = mutableMapOf<Uuid, TableRecording>()

    /** 最後一筆紀錄的序號。 */
    private var sequence = 0L

    /**
     * 開始記錄一張牌桌，捨棄它之前的紀錄。
     *
     * @param tableId 牌桌。
     * @param center 主世界中找牌與演出實體的範圍中心。
     * @param radius 找牌與演出實體的水平與垂直範圍。
     */
    @Synchronized
    fun watch(tableId: Uuid, center: BlockPos, radius: Double) {
        tables[tableId] = TableRecording(AABB(center).inflate(radius))
        SPAWN_SOURCES.forEach { (source, kind) ->
            spawnFault.observe(tableId, source) { entity -> recordSpawnAttempt(tableId, kind, entity) }
            spawnFault.observeResults(tableId, source) { entity, spawned -> recordSpawnResult(tableId, entity, spawned) }
        }
    }

    /**
     * 停止記錄一張牌桌並捨棄它的紀錄。
     *
     * @param tableId 牌桌。
     */
    @Synchronized
    fun stop(tableId: Uuid) {
        SPAWN_SOURCES.keys.forEach { source -> spawnFault.stopObserving(tableId, source) }
        tables -= tableId
    }

    /**
     * 立刻取樣一張牌桌，標出這個時間點。在伺服器執行緒呼叫，和要區分前後的動作放在同一個伺服器工作中。
     *
     * @param server 伺服器。
     * @param tableId 牌桌。
     * @return 這次取樣的序號與遊戲時間。牌桌沒有在記錄時為 null。
     */
    @Synchronized
    fun mark(server: MinecraftServer, tableId: Uuid): DebugRecordingMark? {
        val table = tables[tableId] ?: return null
        val level = server.overworld()
        return recordTable(level, tableId, table, ++sequence, authoritativeStore.state.value.games[tableId])
    }

    /**
     * 讀取一張牌桌目前的紀錄。
     *
     * @param tableId 牌桌。
     * @return 呼叫當下的副本；沒有在記錄時為 null。
     */
    @Synchronized
    fun recording(tableId: Uuid): DebugTableTickRecording? = tables[tableId]?.let { table ->
        DebugTableTickRecording(
            lastSampleAt = table.lastSampleAt,
            samples = table.samples.toList(),
            tiles = table.tiles.mapValues { (_, samples) -> samples.toList() },
            overlays = table.overlays.mapValues { (_, overlay) -> DebugOverlayTrack(overlay.kind, overlay.samples.toList()) },
            entities = table.entities.values.toList(),
            games = table.games.toList(),
        )
    }

    /**
     * 登記每一刻開始與結束時的取樣，以及演出實體加入世界時的紀錄。
     *
     * @param events 伺服器事件。
     */
    fun registerTicking(events: ServerEvents) {
        events.onServerTickStart(::recordSample)
        events.onServerTickEnd(::recordSample)
        events.onEntityLoad(::recordLoad)
    }

    /**
     * 取樣所有正在記錄的牌桌。在伺服器執行緒呼叫。
     *
     * @param server 伺服器。
     */
    @Synchronized
    private fun recordSample(server: MinecraftServer) {
        if (tables.isEmpty()) return
        val level = server.overworld()
        val games = authoritativeStore.state.value.games
        tables.forEach { (tableId, table) -> recordTable(level, tableId, table, ++sequence, games[tableId]) }
    }

    /** 以同一個序號取樣一張牌桌的牌、局況顯示、演出實體與對局，回傳這次取樣。 */
    private fun recordTable(level: ServerLevel, tableId: Uuid, table: TableRecording, sample: Long, game: Game?): DebugRecordingMark {
        val gameTime = level.gameTime
        table.lastSampleAt = gameTime
        table.abandonUnfinishedSpawns()
        recordTiles(level, tableId, game?.matchId, table, sample, gameTime)
        recordOverlays(level, tableId, table, sample, gameTime)
        recordSightings(level, tableId, table, gameTime)
        if (table.games.isEmpty() || table.games.last().game !== game) table.games += DebugTableGameSample(sample, gameTime, game)
        return DebugRecordingMark(sequence = sample, gameTime = gameTime).also { table.samples += it }
    }

    /**
     * 找出範圍內這張桌子目前這一場新出現的牌，再依場次與邏輯牌識別碼記下每一張追蹤中的牌的狀態改變。
     */
    private fun recordTiles(level: ServerLevel, tableId: Uuid, matchId: Uuid?, table: TableRecording, sample: Long, gameTime: Long) {
        level.getEntitiesOfClass(MahjongTileEntity::class.java, table.area) { it.managedTableId == tableId && matchId != null && it.managedMatchId == matchId }.forEach { tile ->
            val tileId = tile.logicalTileId ?: return@forEach
            table.tiles.getOrPut(DebugTileKey(tile.managedMatchId ?: return@forEach, tileId)) { mutableListOf() }
        }
        table.tiles.forEach { (key, samples) ->
            val state = ManagedTileEntityIds.find(level, key.matchId, key.tileId)?.let { tile ->
                DebugTileState(invisible = tile.isInvisible, pose = tile.tilePose, position = tile.position(), queuedSteps = tile.queuedSteps())
            }
            if (samples.isEmpty() || samples.last().state != state) samples += DebugTileSample(sample, gameTime, state)
        }
    }

    /** 找出範圍內這張桌子新出現的局況顯示，再依識別碼記下每一個追蹤中的局況顯示是否隱形的改變。 */
    private fun recordOverlays(level: ServerLevel, tableId: Uuid, table: TableRecording, sample: Long, gameTime: Long) {
        level.getEntitiesOfClass(Entity::class.java, table.area) { overlayKindOf(it, tableId) != null }.forEach { overlay ->
            table.overlays.getOrPut(overlay.uuid.toKotlinUuid()) { OverlayRecording(checkNotNull(overlayKindOf(overlay, tableId))) }
        }
        table.overlays.forEach { (overlayId, overlay) ->
            val invisible = level.getEntity(overlayId.toJavaUuid())?.isInvisible
            val samples = overlay.samples
            if (samples.isEmpty() || samples.last().invisible != invisible) samples += DebugOverlaySample(sample, gameTime, invisible)
        }
    }

    /** 更新範圍內這張桌子的演出實體最後一次看到的時間與預定結束時間。 */
    private fun recordSightings(level: ServerLevel, tableId: Uuid, table: TableRecording, gameTime: Long) {
        level.getEntitiesOfClass(Entity::class.java, table.area) { presentationOf(it)?.tableId == tableId }.forEach { entity ->
            val presentation = checkNotNull(presentationOf(entity))
            val record = table.recordOf(entity, presentation)
            table.entities[entity.uuid.toKotlinUuid()] = record.copy(
                lastSeenAt = gameTime,
                endGameTime = presentation.endGameTime,
                unattributed = record.unattributed || entity !in table.insertedInstances,
            )
        }
    }

    /** 正式生成通道要生成這張桌子的演出實體，在加入世界之前於伺服器執行緒呼叫。 */
    @Synchronized
    private fun recordSpawnAttempt(tableId: Uuid, kind: DebugPresentationEntityKind, entity: Entity) {
        val table = tables[tableId] ?: return
        val endGameTime = presentationOf(entity)?.endGameTime ?: Long.MIN_VALUE
        val level = entity.level()
        val spawn = DebugPresentationEntitySpawn(
            sequence = ++sequence,
            gameTime = level.gameTime,
            whileHeld = presentationGate.isClosed(tableId),
            kind = kind,
            endGameTime = endGameTime,
            overlaysPresent = level.getEntitiesOfClass(Entity::class.java, table.area) { overlayKindOf(it, tableId) != null }
                .mapNotNull { overlayKindOf(it, tableId) }
                .toSet(),
            showcaseCards = (entity as? WinCelebrationShowcaseEntity)?.wings.orEmpty().flatMap { it.cards },
            inserted = false,
        )
        val id = entity.uuid.toKotlinUuid()
        val record = table.entities[id]
            ?: DebugPresentationEntityRecord(id = id, kind = kind, endGameTime = endGameTime, spawns = emptyList(), unattributed = false, lastSeenAt = null)
        table.entities[id] = record.copy(spawns = record.spawns + spawn)
        table.spawning.remove(entity)?.let { unfinished -> table.abandon(entity, unfinished) }
        table.spawning[entity] = SpawningEntity(sequence = spawn.sequence)
    }

    /** 正式生成通道回報這張桌子的演出實體生成結果，在伺服器執行緒呼叫。加入世界時，那次生成標記為已加入。 */
    @Synchronized
    private fun recordSpawnResult(tableId: Uuid, entity: Entity, spawned: Boolean) {
        val table = tables[tableId] ?: return
        val spawning = table.spawning.remove(entity) ?: return
        val id = entity.uuid.toKotlinUuid()
        val record = table.entities[id] ?: return
        table.entities[id] = if (spawned) {
            table.insertedInstances += entity
            record.copy(spawns = record.spawns.map { if (it.sequence == spawning.sequence) it.copy(inserted = true) else it })
        } else {
            record.copy(unattributed = record.unattributed || spawning.tracked)
        }
    }

    /**
     * 記下這張桌子的演出實體開始追蹤。在伺服器執行緒呼叫。
     * 正在生成的那個實體物件等生成回報結果；其他不是經由生成加入的物件標記為來源不明。
     *
     * @param entity 實體。
     * @param level 實體所在的世界。
     */
    @Synchronized
    @Suppress("UnusedParameter")
    private fun recordLoad(entity: Entity, level: ServerLevel) {
        val presentation = presentationOf(entity) ?: return
        val table = tables[presentation.tableId ?: return] ?: return
        val spawning = table.spawning[entity]
        if (spawning != null) {
            spawning.tracked = true
            return
        }
        val record = table.recordOf(entity, presentation)
        table.entities[entity.uuid.toKotlinUuid()] = record.copy(unattributed = record.unattributed || entity !in table.insertedInstances)
    }

    /** 捨棄還沒回報結果的生成，那些生成不算加入；生成期間已開始追蹤的實體物件標記為來源不明。 */
    private fun TableRecording.abandonUnfinishedSpawns() {
        spawning.forEach { (entity, attempt) -> abandon(entity, attempt) }
        spawning.clear()
    }

    /** 一次沒有結果就結束的生成不算加入；生成期間實體物件已開始追蹤時標記為來源不明。 */
    private fun TableRecording.abandon(entity: Entity, attempt: SpawningEntity) {
        if (!attempt.tracked) return
        val id = entity.uuid.toKotlinUuid()
        entities[id]?.let { record -> entities[id] = record.copy(unattributed = true) }
    }

    /** 這張桌子對這個實體已有的紀錄；沒有時是一筆沒有生成紀錄的新紀錄。 */
    private fun TableRecording.recordOf(entity: Entity, presentation: Presentation): DebugPresentationEntityRecord {
        val id = entity.uuid.toKotlinUuid()
        return entities[id] ?: DebugPresentationEntityRecord(
            id = id,
            kind = presentation.kind,
            endGameTime = presentation.endGameTime,
            spawns = emptyList(),
            unattributed = false,
            lastSeenAt = null,
        )
    }

    /** 實體若是這張桌子的局況顯示，取出它的種類。 */
    private fun overlayKindOf(entity: Entity, tableId: Uuid): DebugOverlayKind? = when {
        entity is MahjongPlayerInfoEntity && entity.managedTableId == tableId -> DebugOverlayKind.PLAYER_INFO
        entity is MahjongRoundInfoEntity && entity.managedTableId == tableId -> DebugOverlayKind.ROUND_INFO
        else -> null
    }

    /** 實體若是記錄的演出實體，取出它的種類、牌桌與預定結束時間。 */
    private fun presentationOf(entity: Entity): Presentation? = when (entity) {
        is WinCelebrationEffectEntity -> Presentation(DebugPresentationEntityKind.CELEBRATION, entity.managedTableId, entity.endGameTime)
        is WinCelebrationShowcaseEntity -> Presentation(DebugPresentationEntityKind.SHOWCASE, entity.managedTableId, entity.endGameTime)
        is WinSettlementPresentationEntity -> Presentation(DebugPresentationEntityKind.WIN_PANEL, entity.managedTableId, entity.endGameTime)
        is ExhaustiveDrawSettlementPresentationEntity -> Presentation(DebugPresentationEntityKind.DRAW_STAGE, entity.managedTableId, entity.endGameTime)
        else -> null
    }

    /**
     * 一個演出實體目前的種類、牌桌與預定結束時間。
     *
     * @property kind 種類。
     * @property tableId 所屬牌桌；還沒綁定時為 null。
     * @property endGameTime 預定結束時間。
     */
    private class Presentation(val kind: DebugPresentationEntityKind, val tableId: Uuid?, val endGameTime: Long)

    /**
     * 正式生成通道正在生成、還沒回報結果的一次生成。
     *
     * @property sequence 那次生成的序號。
     */
    private class SpawningEntity(val sequence: Long) {
        /** 生成進行中這個物件是否已開始追蹤。 */
        var tracked = false
    }

    /**
     * 一個追蹤中的局況顯示。
     *
     * @property kind 種類。
     */
    private class OverlayRecording(val kind: DebugOverlayKind) {
        /** 是否隱形的改變，依序號順序。 */
        val samples = mutableListOf<DebugOverlaySample>()
    }

    /**
     * 一張牌桌的紀錄。
     *
     * @property area 找新出現的牌與演出實體的範圍。
     */
    private class TableRecording(val area: AABB) {
        /** 最後一次取樣時的遊戲時間；還沒取樣過時為 null。 */
        var lastSampleAt: Long? = null

        /** 每次取樣的序號與遊戲時間，依先後排列。 */
        val samples = mutableListOf<DebugRecordingMark>()

        /** 正式生成通道正在生成、還沒回報結果的生成，依交出的實體物件比對；回報結果或下一次取樣時清掉。 */
        val spawning = IdentityHashMap<Entity, SpawningEntity>()

        /** 經由生成通道加入世界的演出實體物件，以物件本身比對。 */
        val insertedInstances: MutableSet<Entity> = Collections.newSetFromMap(IdentityHashMap())

        /** 各張追蹤中的牌的狀態改變，依序號順序。 */
        val tiles = mutableMapOf<DebugTileKey, MutableList<DebugTileSample>>()

        /** 各個追蹤中的局況顯示的種類與是否隱形的改變，依序號順序。 */
        val overlays = mutableMapOf<Uuid, OverlayRecording>()

        /** 記到的演出實體。 */
        val entities = linkedMapOf<Uuid, DebugPresentationEntityRecord>()

        /** 權威對局的改變，依序號順序。 */
        val games = mutableListOf<DebugTableGameSample>()
    }

    private companion object {
        /** 觀察的正式生成來源與它們生成的演出實體種類。 */
        val SPAWN_SOURCES: Map<String, DebugPresentationEntityKind> = mapOf(
            "win-celebration-effect" to DebugPresentationEntityKind.CELEBRATION,
            "win-celebration-showcase" to DebugPresentationEntityKind.SHOWCASE,
            "win-settlement" to DebugPresentationEntityKind.WIN_PANEL,
            "exhaustive-draw-settlement" to DebugPresentationEntityKind.DRAW_STAGE,
        )
    }
}

/**
 * [DebugTableTickRecorder.mark] 標出的時間點。
 *
 * @property sequence 這次取樣的序號。之前的紀錄序號較小，之後的較大。
 * @property gameTime 這次取樣時的遊戲時間。
 */
internal data class DebugRecordingMark(val sequence: Long, val gameTime: Long)

/**
 * [DebugTableTickRecorder] 一張牌桌的紀錄副本。
 *
 * @property lastSampleAt 最後一次取樣時的遊戲時間；還沒取樣過時為 null。
 * @property samples 每次取樣的序號與遊戲時間，依先後排列。
 * @property tiles 各張追蹤中的牌的狀態，以場次與邏輯牌識別碼為鍵：開始追蹤後第一次取樣與之後每一次改變，依序號順序。
 * @property overlays 各個追蹤中的局況顯示：種類，以及開始追蹤後第一次取樣與之後每一次改變的是否隱形，依序號順序。
 * @property entities 記到的演出實體，依第一次記到的順序。
 * @property games 權威對局：第一次取樣與之後每一次換掉，依序號順序。
 */
internal data class DebugTableTickRecording(
    val lastSampleAt: Long?,
    val samples: List<DebugRecordingMark>,
    val tiles: Map<DebugTileKey, List<DebugTileSample>>,
    val overlays: Map<Uuid, DebugOverlayTrack>,
    val entities: List<DebugPresentationEntityRecord>,
    val games: List<DebugTableGameSample>,
)

/**
 * 一張牌在某次取樣時的狀態。
 *
 * @property sequence 取樣的序號。
 * @property gameTime 取樣時的遊戲時間。
 * @property state 牌的狀態；牌不在主世界時為 null。
 */
internal data class DebugTileSample(val sequence: Long, val gameTime: Long, val state: DebugTileState?)

/** 記錄的局況顯示種類。 */
internal enum class DebugOverlayKind {
    /** 各家資訊。 */
    PLAYER_INFO,

    /** 場況顯示。 */
    ROUND_INFO,
}

/**
 * 一個局況顯示的紀錄。
 *
 * @property kind 種類。
 * @property samples 開始追蹤後第一次取樣與之後每一次改變的是否隱形，依序號順序。
 */
internal data class DebugOverlayTrack(val kind: DebugOverlayKind, val samples: List<DebugOverlaySample>)

/**
 * 一個局況顯示在某次取樣時是否隱形。
 *
 * @property sequence 取樣的序號。
 * @property gameTime 取樣時的遊戲時間。
 * @property invisible 是否隱形；不在主世界時為 null。
 */
internal data class DebugOverlaySample(val sequence: Long, val gameTime: Long, val invisible: Boolean?)

/**
 * 一張牌在伺服器上的狀態。
 *
 * @property invisible 是否隱形。
 * @property pose 姿態。
 * @property position 位置。
 * @property queuedSteps 佇列中還沒執行的動畫步驟。
 */
internal data class DebugTileState(val invisible: Boolean, val pose: MahjongTilePose, val position: Vec3, val queuedSteps: List<AnimationStep<*>>)

/** 記錄的演出實體種類。 */
internal enum class DebugPresentationEntityKind {
    /** 和牌慶祝特效。 */
    CELEBRATION,

    /** 和牌展示舞台。 */
    SHOWCASE,

    /** 和牌結算面板。 */
    WIN_PANEL,

    /** 流局結算舞台。 */
    DRAW_STAGE,
}

/**
 * 記到的一個演出實體。
 *
 * @property id 實體的識別碼。
 * @property kind 種類。
 * @property endGameTime 最後一次記到時的預定結束時間。
 * @property spawns 以這個識別碼經過正式生成通道的每一次生成，依先後排列；沒有經過時為空，例如開始記錄之前就已存在、從存檔載入的實體。
 * @property unattributed 是否看到過不是經由生成通道加入的同識別碼實體物件。
 * @property lastSeenAt 最後一次在取樣時看到它的遊戲時間；從沒在取樣時看到時為 null。
 */
internal data class DebugPresentationEntityRecord(
    val id: Uuid,
    val kind: DebugPresentationEntityKind,
    val endGameTime: Long,
    val spawns: List<DebugPresentationEntitySpawn>,
    val unattributed: Boolean,
    val lastSeenAt: Long?,
)

/**
 * 正式生成通道要生成一個演出實體的紀錄，在它加入世界之前記下。
 *
 * @property sequence 紀錄的序號。
 * @property gameTime 生成時所在世界的遊戲時間。
 * @property whileHeld 生成時牌桌的等待點是否關著。
 * @property kind 生成的種類。
 * @property endGameTime 生成時的預定結束時間。
 * @property overlaysPresent 生成時牌桌範圍內有的局況顯示種類。
 * @property showcaseCards 展示舞台生成時各贏家要飛起來的牌與起點，依編隊順序。其他種類的實體為空。
 * @property inserted 生成通道是否回報這次生成交出的實體物件加入了世界。被拒絕或世界拒絕加入時為 false。
 */
internal data class DebugPresentationEntitySpawn(
    val sequence: Long,
    val gameTime: Long,
    val whileHeld: Boolean,
    val kind: DebugPresentationEntityKind,
    val endGameTime: Long,
    val overlaysPresent: Set<DebugOverlayKind>,
    val showcaseCards: List<ShowcaseCardSnapshot>,
    val inserted: Boolean,
)

/**
 * 牌桌的權威對局在某次取樣時換掉後的樣子。
 *
 * @property sequence 取樣的序號。
 * @property gameTime 取樣時的遊戲時間。
 * @property game 權威對局；沒有對局時為 null。
 */
internal data class DebugTableGameSample(val sequence: Long, val gameTime: Long, val game: Game?)

/**
 * 錄影中一張牌的身分。
 *
 * @property matchId 牌所屬的場次。
 * @property tileId 邏輯牌識別碼。
 */
internal data class DebugTileKey(val matchId: Uuid, val tileId: Uuid)
