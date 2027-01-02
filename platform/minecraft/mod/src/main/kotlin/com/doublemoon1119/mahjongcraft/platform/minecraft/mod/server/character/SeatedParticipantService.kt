@file:OptIn(ExperimentalAtomicApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character

import com.doublemoon1119.mahjongcraft.ai.AiStrategyAvailability
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewRequester
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomRosterChangePolicy
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.JoinExternalRoomParticipantUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.LeaveRoomUseCase
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatState
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterParticipantCapture
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.MahjongRoomAccess
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.MahjongRooms
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.RoomMembership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.RoomParticipant
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.RoomVacancy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.dimensionId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.TrackingPlayers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.RoomStartSeating
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.SeatingSession
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.SeatingSessionFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.VehicleSeatEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.serverWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.RoomDiscoveryBudget
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.SeatedParticipantObservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.SeatedParticipantSources
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.SeatedParticipantStartPreflight
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.SeatedParticipantPresence
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.SeatAssignmentResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.DimensionChunkKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.MahjongTableSpace
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableInteractionReach
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.entity.EntityTypeTest
import net.minecraft.world.phys.AABB
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.floor
import kotlin.math.min
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 將已入座的登記實體收斂為房間成員，並提供不載入區塊的授權空席查詢。
 *
 * @property persistence 同一提交的房間與外觀資料。
 * @property participants 已凍結的實體辨識能力。
 * @property characters 已登記角色描述。
 * @property capabilities 已登記世界角色能力。
 * @property strategies 可使用的策略。
 * @property modules 判斷房間設定屬於哪條規則，提供者的策略必須適用才能入房。
 * @property sessions 共用固定席位與 provider 驗證。
 * @property locations 已載入桌子的位置索引。
 * @property bindings 已由遊戲接管的實體，避免重複認領。
 * @property rosterPolicy 房間名冊的額外限制。
 * @property join 權威外部成員加入交易。
 * @property observerViews 角色外觀改變時要求重送場地視圖。
 * @property leave 權威退出操作。
 * @property scope 目前 session 的協程。
 * @property dispatchers 權威操作所在調度器。
 * @property failurePolicy 擴充例外隔離規則。
 */
internal class SeatedParticipantService(
    private val persistence: AuthoritativeStatePersistence,
    private val participants: RoomParticipantRegistry,
    private val characters: AiCharacterRegistry,
    private val capabilities: AiCharacterCapabilityRegistry,
    private val strategies: MahjongAiStrategyRegistry,
    private val modules: MahjongModuleRegistry,
    private val sessions: SeatingSessionFactory,
    private val locations: TableLocationRegistry,
    private val bindings: AiCharacterBindings,
    private val rosterPolicy: RoomRosterChangePolicy,
    private val join: JoinExternalRoomParticipantUseCase,
    private val observerViews: ObserverViewRequester,
    private val leave: LeaveRoomUseCase,
    private val scope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
    private val failurePolicy: ExtensionFailurePolicy,
) : MahjongRoomAccess {
    /** 不含私人牌局資訊的擴充診斷。 */
    private val logger = mahjongCraftLogger(SeatedParticipantService::class)

    /** 目前接收工作的 session。 */
    @Volatile
    private var server: MinecraftServer? = null

    /** 每次只允許一份收斂工作。 */
    private val activeScan = AtomicReference<Any?>(null)

    /** 保護空席查詢的安裝、解除與撤除狀態。 */
    private val roomQueryLock = Any()

    /** 這個服務安裝的空席查詢登記。沒有安裝時為 null。只在持有 [roomQueryLock] 時讀寫。 */
    private var roomQuery: MahjongRooms.Registration? = null

    /** 所屬存檔是否已經撤除。撤除後不再安裝查詢。只在持有 [roomQueryLock] 時讀寫。 */
    private var retired = false

    /** 停止 session 時取消仍在等待權威交易的掃描。 */
    private var scanJob: Job? = null

    /** 已確認離開的來源與原房間生命週期，卸載不建立此記錄。 */
    private val departures = mutableMapOf<RoomParticipantIdentity, Uuid>()

    /** 分散不同房間的掃描起點。 */
    private var cursor = 0

    /** 同一 session 的有界主體與全域查詢額度，不快取授權或結果。 */
    private val queryBudget = RoomDiscoveryBudget(QUERY_INTERVAL, QUERIES_PER_TICK, MAX_QUERY_SUBJECTS)

    /** 防止擴充回呼重入查詢。 */
    private var querying = false

    /** 已回報的能力錯誤。每個能力僅留一份摘要。 */
    private val reported = mutableMapOf<String, String>()

    /**
     * 追蹤改變時沿既有授權廣播刷新參照，不另外建立桌子查詢通道。
     *
     * @param entity 追蹤狀態剛變動的角色。
     */
    private fun refreshTrackedPreview(entity: Entity) {
        val current = server ?: return
        if (entity.level().server !== current) return
        val state = persistence.characterSnapshot() ?: return
        val identity = RoomParticipantIdentity(SeatedParticipantSources.WORLD_ENTITY, entity.uuid.toKotlinUuid())
        val tableId = state.claimedParticipants[identity] ?: bindings.coordinator.keyFor(entity.uuid.toKotlinUuid())?.tableId ?: return
        observerViews.requestRefresh(tableId)
    }

    /**
     * 登記固定頻率的有界收斂，不等待所有房間。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.onStartTracking { entity, _ -> refreshTrackedPreview(entity) }
        events.onStopTracking { entity, _ -> refreshTrackedPreview(entity) }
        // 只把確認離開者記在記憶體，下一次掃描才結算；停止期間也收。
        events.withEntryKind(WorldEntryKind.CLEANUP).onEntityUnload { entity, world ->
            if (server !== world.server || !ParticipantRemovalPolicy.isConfirmedDeparture(entity.removalReason)) return@onEntityUnload
            val state = persistence.characterSnapshot() ?: return@onEntityUnload
            val identity = RoomParticipantIdentity(SeatedParticipantSources.WORLD_ENTITY, entity.uuid.toKotlinUuid())
            val tableId = state.claimedParticipants[identity] ?: return@onEntityUnload
            val waiting = state.authoritative.rooms[tableId] ?: return@onEntityUnload
            departures[identity] = waiting.admission.instanceId
        }
        events.onServerTickEnd { current ->
            if (server !== current || activeScan.load() != null || current.tickCount % SCAN_INTERVAL != 0) return@onServerTickEnd
            val state = persistence.characterSnapshot() ?: return@onServerTickEnd
            departures.entries.removeAll { (identity, instance) ->
                val tableId = state.claimedParticipants[identity]
                state.authoritative.rooms[tableId]?.admission?.instanceId != instance
            }
            val rooms = state.authoritative.rooms.values.toList()
            if (rooms.isEmpty()) return@onServerTickEnd
            val scan = Any()
            if (!activeScan.compareAndSet(null, scan)) return@onServerTickEnd
            val batch = List(min(ROOMS_PER_SCAN, rooms.size)) { rooms[(cursor + it) % rooms.size] }
            if (rooms.isNotEmpty()) cursor = (cursor + batch.size) % rooms.size
            val job = scope.launch(dispatchers.main, start = CoroutineStart.LAZY) {
                batch.forEach { room ->
                    if (server === current && activeScan.load() === scan) {
                        try {
                            refreshExcludedNames(room, current)
                            reconcile(room, current)
                        } catch (cause: Throwable) {
                            if (cause is CancellationException || !failurePolicy.isIsolatable(cause)) throw cause
                            logger.error("Seated participant reconciliation failed roomId={}", room.id, cause)
                        }
                    }
                }
            }
            scanJob = job
            job.invokeOnCompletion { activeScan.compareAndSet(scan, null) }
            job.start()
        }
    }

    /**
     * 開始本次 session 的唯讀查詢。
     *
     * @param current 已還原權威資料的伺服器。
     */
    fun startSession(current: MinecraftServer) {
        stopSession()
        server = current
        synchronized(roomQueryLock) {
            if (!retired) roomQuery = MahjongRooms.install(this)
        }
    }

    /** 停止接收工作並清除前一世界的查詢與診斷，不移動實體。 */
    fun stopSession() {
        revokeRoomQuery()
        server = null
        scanJob?.cancel()
        scanJob = null
        activeScan.store(null)
        cursor = 0
        departures.clear()
        queryBudget.reset()
        querying = false
        reported.clear()
    }

    /** 解除這個服務安裝的空席查詢，之後別的服務安裝的查詢不受影響。可從任何執行緒呼叫，可重複呼叫。 */
    private fun revokeRoomQuery() = synchronized(roomQueryLock) {
        roomQuery?.let(MahjongRooms::uninstall)
        roomQuery = null
    }

    /**
     * 所屬存檔撤除時呼叫：解除安裝的空席查詢，之後的 [startSession] 也不再安裝。與安裝互斥，撤除後不會留下或覆蓋程序層的查詢。
     * 可從任何執行緒呼叫，可重複呼叫。
     */
    fun retire() = synchronized(roomQueryLock) {
        retired = true
        revokeRoomQuery()
    }

    /**
     * 查詢此實體當下可加入的附近席位，沒有結果時不揭露其他房間。
     *
     * @param entity 呼叫端提供、仍由伺服器驗證的實體。
     * @param maximumDistance 呼叫端要求的距離，不超過 [MahjongRooms.MAX_SEARCH_DISTANCE]。
     * @return 由近到遠排列、有界的當下提示，不是預約。
     */
    override fun findVacancies(entity: Entity, maximumDistance: Double): List<RoomVacancy> {
        val current = server ?: return emptyList()
        check(current.isSameThread) { "Room discovery requires the server thread" }
        val world = entity.level() as? ServerLevel ?: return emptyList()
        if (world.server !== current || !validEntity(entity, world) || querying || !maximumDistance.isFinite() || maximumDistance < 0) return emptyList()
        val state = persistence.characterSnapshot() ?: return emptyList()
        if (state.characters == null) return emptyList()
        val id = entity.uuid.toKotlinUuid()
        val identity = RoomParticipantIdentity(SeatedParticipantSources.WORLD_ENTITY, id)
        if (isClaimed(identity)) return emptyList()
        val tick = current.tickCount.toLong()
        if (!queryBudget.acquire(id, tick)) return emptyList()
        querying = true
        return try {
            val range = min(maximumDistance, MahjongRooms.MAX_SEARCH_DISTANCE)
            // 桌子以中心方塊所在的區塊登記，範圍要多算半張桌子。
            val reach = range + MahjongTableSpace.HALF_WIDTH + 1
            val chunksX = (floor(entity.x - reach).toInt() shr 4)..(floor(entity.x + reach).toInt() shr 4)
            val chunksZ = (floor(entity.z - reach).toInt() shr 4)..(floor(entity.z + reach).toInt() shr 4)
            val entries = chunksX.asSequence().flatMap { x -> chunksZ.asSequence().map { z -> DimensionChunkKey(world.dimensionId, x, z) } }
                .flatMap { locations.getByChunk(it, TABLES_PER_QUERY).asSequence() }
                .filter { entry -> entry.tableId in state.authoritative.rooms && world.chunkSource.hasChunk(entry.location.chunkX, entry.location.chunkZ) }
                .map { entry -> entry to distanceTo(entity, entry.location) }
                .filter { (_, distance) -> distance <= range }
                .sortedBy { (_, distance) -> distance }
                .take(TABLES_PER_QUERY)
            // 先把所有桌子的席位由近到遠排好，再逐一檢查家具，夠了就停。
            entries.flatMap { (entry, _) ->
                val room = state.authoritative.rooms[entry.tableId]?.takeIf { canAdmit(entity, identity, it) } ?: return@flatMap emptySequence()
                val seating = sessions.prepareTable(room.id) ?: return@flatMap emptySequence()
                seating.requests.asSequence().mapIndexed { index, request -> SeatCandidate(room, seating, index, request) }
            }.sortedBy { (_, _, _, request) -> entity.distanceToSqr(request.seat.x, request.seat.y, request.seat.z) }.mapNotNull { (room, seating, index, request) ->
                val geometry = seating.coordinator.previewSeat(world, entity, request) ?: return@mapNotNull null
                RoomVacancy.create(
                    tableId = room.id,
                    roomInstanceId = room.admission.instanceId,
                    seatIndex = index,
                    geometry = geometry,
                    seat = request,
                    hasFurniture = true,
                )
            }.take(RESULTS_PER_QUERY).toList()
        } finally {
            querying = false
        }
    }

    /**
     * 等人的房間目前是否接受這個實體加入。
     *
     * @param entity 還沒有參加任何房間或對局的實體。
     * @param identity 實體的來源身分。
     * @param room 等人的房間。
     * @return 有空位、沒有被排除，而且符合資格時為 true。
     */
    private fun canAdmit(entity: Entity, identity: RoomParticipantIdentity, room: Room): Boolean = !room.isFull &&
        identity !in room.admission.excludedParticipants &&
        describe(entity, room.hostId, admittingTo = room) is ParticipantCheck.Eligible &&
        rosterPolicy.allows(room, room.copy(playerIds = room.playerIds + identity.subjectId))

    /**
     * 實體目前能不能使用這個席位。席位可能是之前查到的，期間房間可能已經換掉、開局或排除了它。
     *
     * @param entity 要坐下的實體。
     * @param seat 席位。
     * @return 對局中是它自己的席位，或等人的房間有它或接受它加入時為 true。
     */
    private fun canUse(entity: Entity, seat: SeatRequest): Boolean {
        val state = persistence.characterSnapshot() ?: return false
        val identity = RoomParticipantIdentity(SeatedParticipantSources.WORLD_ENTITY, entity.uuid.toKotlinUuid())
        val room = state.authoritative.rooms[seat.tableId]
        val claimed = state.claimedParticipants[identity] ?: return room != null && canAdmit(entity, identity, room)
        return claimed == seat.tableId && (room != null || findMembership(entity)?.seat?.seat == seat.seat)
    }

    /**
     * 實體到桌子範圍最近一點的距離。
     *
     * @param entity 實體。
     * @param location 桌子的位置。
     * @return 距離，單位為格。
     */
    private fun distanceTo(entity: Entity, location: TableLocation): Double = TableInteractionReach.distance(
        x = entity.x,
        y = entity.y,
        z = entity.z,
        tableX = location.x,
        tableY = location.y,
        tableZ = location.z,
    )

    /**
     * 從權威名冊查詢實體參加的房間或對局。對局中依目前名冊算出它的席位。
     *
     * @param entity 要查詢的實體。
     * @return 參加狀態。沒有參加時為 null。
     */
    override fun findMembership(entity: Entity): RoomMembership? {
        val current = server ?: return null
        check(current.isSameThread) { "Membership lookup requires the server thread" }
        if (entity.level().server !== current) return null
        val state = persistence.characterSnapshot() ?: return null
        val identity = RoomParticipantIdentity(SeatedParticipantSources.WORLD_ENTITY, entity.uuid.toKotlinUuid())
        val tableId = state.claimedParticipants[identity] ?: return null
        val game = state.authoritative.games[tableId]
        val playerId = game?.roomAdmission?.memberIdentities?.entries?.firstOrNull { it.value == identity }?.key
        val roster = game?.tableState?.players?.map { it.id }.orEmpty()
        val seat = if (playerId in roster) sessions.prepare(tableId, roster)?.requests?.get(roster.indexOf(playerId)) else null
        return RoomMembership.create(tableId, seat)
    }

    /**
     * 確認實體目前能使用這個席位、就在桌子旁邊，而且家具可以坐之後才坐下，不改為站立或傳送。
     *
     * @param entity 要坐下的實體。
     * @param seat 席位。
     * @return 坐下後，或原本就坐在這個席位時為 true。
     */
    override fun trySit(entity: Entity, seat: SeatRequest): Boolean {
        val current = server ?: return false
        check(current.isSameThread) { "Seating requires the server thread" }
        val world = entity.level() as? ServerLevel ?: return false
        if (entity is ServerPlayer || !entity.isAlive || world.server !== current || world.getEntity(entity.uuid) !== entity || !canUse(entity, seat)) return false
        val seating = sessions.prepareTable(seat.tableId) ?: return false
        if (seating.world !== world || distanceTo(entity, seating.location) > TableInteractionReach.SURVIVAL) return false
        // 三人局的席位是四側中的三側，位置與等待席位相同。
        val request = seating.requests.firstOrNull { it.dimensionId == seat.dimensionId && it.seat == seat.seat } ?: return false
        return when (seating.coordinator.inspectSeat(world, entity, request).state) {
            SeatState.SEATED -> true
            SeatState.AVAILABLE -> seating.coordinator.assign(world, entity, request, allowStanding = false) == SeatAssignmentResult.SEATED
            else -> false
        }
    }

    /**
     * 更新房主已能看見的排除實體名稱。未載入、未追蹤或授權失效時保留最後名稱。
     *
     * @param room 本輪仍有效的房間。
     * @param current 目前伺服器 session。
     */
    private suspend fun refreshExcludedNames(room: Room, current: MinecraftServer) {
        val host = current.playerList.getPlayer(room.hostId.toJavaUuid()) ?: return
        val location = locations.get(room.id)?.location ?: return
        if (host.serverWorld.dimensionId != location.dimensionId) return
        for ((identity, member) in room.admission.excludedParticipants) {
            if (server !== current || identity.sourceId != SeatedParticipantSources.WORLD_ENTITY) continue
            val entity = host.serverWorld.getEntity(identity.subjectId.toJavaUuid()) ?: continue
            if (!entity.isAlive || host !in TrackingPlayers.of(entity)) continue
            val eligible = describe(entity, room.hostId) as? ParticipantCheck.Eligible ?: continue
            val envelope = persistence.characterSnapshot() ?: return
            val previous = envelope.characters?.participant(member) ?: continue
            val appearance = previous.copy(displayName = captureAppearance(entity, eligible.participant.character).displayName)
            if (appearance == previous) continue
            val capture = AiCharacterParticipantCapture(room.admission.instanceId, member, identity, appearance)
            if (persistence.refreshParticipant(room, envelope.sessionId, capture)) observerViews.requestRefresh(room.id)
        }
    }

    /**
     * 複核已綁定成員，再從可形成合法布局的固定席位加入新成員。
     *
     * @param expected 這輪掃描起點的房間。
     * @param current 發起掃描的 session。
     */
    private suspend fun reconcile(expected: Room, current: MinecraftServer) {
        val envelope = persistence.characterSnapshot() ?: return
        if (envelope.characters == null || envelope.authoritative.rooms[expected.id] != expected) return
        for ((playerId, identity) in expected.admission.memberIdentities) {
            if (departures[identity] == expected.admission.instanceId) {
                if (server === current) leave(expected.id, playerId, expectedRoom = expected)
                if (departures[identity] == expected.admission.instanceId) departures.remove(identity)
                return
            }
        }
        val tableSeats = sessions.prepareTable(expected.id) ?: return
        for ((playerId, identity) in expected.admission.memberIdentities) {
            if (identity.sourceId != SeatedParticipantSources.WORLD_ENTITY) continue
            val entity = tableSeats.world.getEntity(identity.subjectId.toJavaUuid())
            if (entity == null || !entity.isAlive) {
                if (server === current) leave(expected.id, playerId, expectedRoom = expected)
                return
            }
            if (bindings.coordinator.keyFor(entity.uuid.toKotlinUuid()) != null) continue
            val checks = tableSeats.requests.map { tableSeats.coordinator.inspectSeat(tableSeats.world, entity, it).state }
            val participant = describe(entity, expected.hostId)
            if (participant == ParticipantCheck.Unavailable || SeatedParticipantPresence.resolve(checks) == SeatedParticipantPresence.UNKNOWN) continue
            if (SeatedParticipantPresence.resolve(checks) == SeatedParticipantPresence.PRESENT && participant is ParticipantCheck.Eligible) {
                val appearance = captureAppearance(entity, participant.participant.character)
                val capture = AiCharacterParticipantCapture(expected.admission.instanceId, playerId, identity, appearance)
                val envelope = persistence.characterSnapshot() ?: return
                val changed = envelope.characters?.participant(playerId) != appearance
                if (persistence.refreshParticipant(expected, envelope.sessionId, capture) && changed) observerViews.requestRefresh(expected.id)
            } else {
                if (server === current && persistence.characterSnapshot()?.authoritative?.rooms?.get(expected.id) == expected) leave(expected.id, playerId, expectedRoom = expected)
                return
            }
        }
        if (expected.isFull || expected.playerIds.size !in 1..3) return
        val aiId = Uuid.random()
        val order = expected.playerIds + aiId
        if (!rosterPolicy.allows(expected, expected.copy(playerIds = order))) return
        val seating = sessions.prepareTable(expected.id) ?: return
        for (request in seating.requests) {
            val position = request.seat
            val candidates = mutableListOf<Entity>()
            seating.world.getEntities(
                EntityTypeTest.forClass(Entity::class.java),
                AABB(position.x - 1.0, position.y - 2.0, position.z - 1.0, position.x + 1.0, position.y + 2.0, position.z + 1.0),
                { true },
                candidates,
                CANDIDATES_PER_SEAT + 1,
            )
            if (candidates.size > CANDIDATES_PER_SEAT) continue
            val eligible = candidates.mapNotNull { entity ->
                if (!entity.isPassenger || !validEntity(entity, seating.world) || seating.coordinator.inspectSeat(seating.world, entity, request).state != SeatState.SEATED) return@mapNotNull null
                val identity = RoomParticipantIdentity(SeatedParticipantSources.WORLD_ENTITY, entity.uuid.toKotlinUuid())
                if (identity in expected.admission.excludedParticipants || isClaimed(identity)) return@mapNotNull null
                val participant = (describe(entity, expected.hostId, admittingTo = expected) as? ParticipantCheck.Eligible)?.participant ?: return@mapNotNull null
                Triple(entity, identity, participant)
            }
            if (eligible.size != 1) continue
            val (entity, identity, participant) = eligible.single()
            if (server !== current ||
                persistence.characterSnapshot()?.authoritative?.rooms?.get(expected.id) != expected ||
                !entity.isPassenger ||
                seating.coordinator.inspectSeat(seating.world, entity, request).state != SeatState.SEATED
            ) {
                return
            }
            currentCoroutineContext().ensureActive()
            val appearance = captureAppearance(entity, participant.character)
            val capture = AiCharacterParticipantCapture(expected.admission.instanceId, aiId, identity, appearance)
            persistence.withParticipant(
                capture = capture,
                validate = {
                    server === current &&
                        validEntity(entity, seating.world) &&
                        entity.isPassenger &&
                        seating.coordinator.inspectSeat(seating.world, entity, request).state == SeatState.SEATED &&
                        (describe(entity, expected.hostId, admittingTo = expected) as? ParticipantCheck.Eligible)?.participant?.let {
                            it.strategyKey == participant.strategyKey && captureAppearance(entity, it.character) == appearance
                        } == true
                },
                rejected = { Outcome.Error(RoomError.RoomLayoutConflict(expected.id)) },
            ) { join(expected, aiId, identity, participant.strategyKey, order) }
            return
        }
    }

    /**
     * 按規則已決定的正式名冊準備本次入座。
     *
     * - 不重新擲骰或重排。
     * - 先清除上一場留下的角色，避免擋住新席位。
     *
     * @param room 仍在等待的原房間。
     * @param playerIds 本次規則產生的正式座位順序。
     * @return 可安排並在失敗時恢復的入座操作。資格或席位不可確認時為 null。
     */
    fun startSeating(room: Room, playerIds: List<Uuid>): RoomStartSeating? {
        val current = server ?: return null
        if (playerIds.size != room.playerIds.size || playerIds.toSet() != room.playerIds.toSet() || prepareStart(room) == null) return null
        bindings.releaseStale()
        val table = sessions.prepareTable(room.id) ?: return null
        val seating = sessions.prepare(room.id, playerIds) ?: return null
        val riders = playerIds.map { player ->
            val identity = room.admission.memberIdentities[player]
            if (identity?.sourceId == SeatedParticipantSources.WORLD_ENTITY) {
                table.world.getEntity(identity.subjectId.toJavaUuid())
            } else if (player in room.aiPlayerIds) {
                null
            } else {
                current.playerList.getPlayer(player.toJavaUuid())
            }
        }
        if (playerIds.indices.any { playerIds[it] !in room.aiPlayerIds && riders[it] == null }) return null
        val borrowed = playerIds.indices.filter { room.admission.memberIdentities[playerIds[it]]?.sourceId == SeatedParticipantSources.WORLD_ENTITY }.mapNotNull { riders[it] }.toSet()
        if (borrowed.size != room.admission.memberIdentities.size) return null
        return RoomStartSeating(
            riders = riders,
            session = seating,
            table = table,
        )
    }

    /**
     * 提交前核對借用角色已位於正式席位，並重新確認來源、外觀及安全狀態。
     *
     * @param room 本次預檢的等待房間。
     * @param playerIds 已計算且不再重排的正式名冊。
     * @param captures 入座前已擷取的來源與外觀。
     * @return 全部角色在正式席位乘坐或安全站立時為 true。
     */
    fun startSeatsMatch(
        room: Room,
        playerIds: List<Uuid>,
        captures: List<AiCharacterParticipantCapture>,
    ): Boolean {
        val seating = sessions.prepare(room.id, playerIds) ?: return false
        if (captures.size != room.admission.memberIdentities.size) return false
        return captures.all { capture ->
            val identity = room.admission.memberIdentities[capture.playerId]
            val index = playerIds.indexOf(capture.playerId)
            val entity = seating.world.getEntity(capture.identity.subjectId.toJavaUuid())
            if (identity != capture.identity || index < 0 || entity == null || !validEntity(entity, seating.world)) return@all false
            val eligible = describe(entity, room.hostId) as? ParticipantCheck.Eligible ?: return@all false
            if (captureAppearance(entity, eligible.participant.character) != capture.appearance) return@all false
            val geometry = seating.coordinator.preview(seating.world, entity, seating.requests[index]) ?: return@all false
            VehicleSeatEnvironment().positioned(seating.world, entity, geometry)
        }
    }

    /**
     * 開局前複核外部成員仍在同一個有效席位，未知資料保守拒絕。
     *
     * @param room 即將開局的完整房間。
     * @return 全部已綁定實體可確認時回傳當下描述。無法確認時為 null。
     */
    fun prepareStart(room: Room): List<AiCharacterParticipantCapture>? {
        val current = server ?: return rejectStart(room, "session_unavailable")
        check(current.isSameThread) { "Participant preflight requires the server thread" }
        if (room.admission.memberIdentities.isEmpty()) return emptyList()
        if (persistence.characterSnapshot()?.characters == null) return rejectStart(room, "character_data_unavailable")
        val seating = sessions.prepareTable(room.id) ?: return rejectStart(room, "seating_session_unavailable")
        val observations = linkedMapOf<Uuid, SeatedParticipantObservation>()
        for ((player, identity) in room.admission.memberIdentities) {
            if (identity.sourceId != SeatedParticipantSources.WORLD_ENTITY) return rejectStart(room, "unsupported_source", player)
            val entity = seating.world.getEntity(identity.subjectId.toJavaUuid()) ?: return rejectStart(room, "entity_not_loaded", player)
            val index = room.playerIds.indexOf(player)
            if (index < 0) return rejectStart(room, "member_not_in_roster", player)
            if (!validEntity(entity, seating.world)) return rejectStart(room, "entity_unavailable_or_bound", player)
            if (!entity.isPassenger) return rejectStart(room, "entity_not_riding", player)
            val seatStates = seating.requests.map { seating.coordinator.inspectSeat(seating.world, entity, it).state }
            if (SeatedParticipantPresence.resolve(seatStates) != SeatedParticipantPresence.PRESENT) return rejectStart(room, "not_in_table_seat", player)
            val seatState = SeatState.SEATED
            val participant = when (val check = describe(entity, room.hostId)) {
                is ParticipantCheck.Eligible -> check.participant
                ParticipantCheck.Ineligible -> return rejectStart(room, "provider_ineligible", player)
                ParticipantCheck.Unavailable -> return rejectStart(room, "provider_unavailable", player)
            }
            observations[player] = SeatedParticipantObservation(identity, seatState, captureAppearance(entity, participant.character))
        }
        return SeatedParticipantStartPreflight.capture(room, observations) ?: rejectStart(room, "identity_verification_failed")
    }

    /**
     * 只在有人要求開局時記錄拒絕原因，不因定期掃描持續輸出相同警告。
     *
     * @param room 即將開局的房間。
     * @param reason 未通過的檢查。
     * @param player 涉及的原成員編號。整個房間不可用時為 null。
     * @return 開局複核失敗的結果。
     */
    private fun rejectStart(
        room: Room,
        reason: String,
        player: Uuid? = null,
    ): List<AiCharacterParticipantCapture>? {
        logger.warn(
            "Seated participant start rejected tableId={} memberId={} reason={}",
            room.id,
            player,
            reason,
        )
        return null
    }

    /**
     * 只擷取實體的普通自訂名稱。類型名稱由角色翻譯鍵交給客戶端解析。
     *
     * @param entity 已驗證的世界實體。
     * @param character 提供者的公開角色描述。
     * @return 不含綁定身分的公開外觀。
     */
    private fun captureAppearance(entity: Entity, character: AiCharacterDefinition): AiCharacterSnapshot = AiCharacterSnapshot(
        characterId = character.id,
        definition = character,
        displayName = (entity.customName ?: entity.name.takeUnless { it.contents is TranslatableContents })
            ?.takeUnless { it.contents is TranslatableContents }?.string?.take(128)?.takeIf(String::isNotBlank),
    )

    /**
     * 依登記順序辨識並驗證實體與房主的工作授權。失敗不嘗試另一個能力掩蓋。
     *
     * @param entity 當下實體。
     * @param hostId 房主。
     * @param admittingTo 準備讓實體加入的房間，提供者的策略必須適用它的規則。實體已是成員時為 null：
     *   房間換規則後，成員改用房間指派的策略，提供者原本的策略不再影響資格。
     * @return 已確認資格、不合格或無法確認三種結果。
     */
    private fun describe(entity: Entity, hostId: Uuid, admittingTo: Room? = null): ParticipantCheck {
        for (definition in participants.definitions()) {
            try {
                val description = definition.provider.describe(entity) ?: continue
                if (!definition.provider.canJoin(entity, hostId)) return ParticipantCheck.Ineligible
                if (characters.find(description.character.id) == null ||
                    capabilities.find(description.character.worldCapabilityId ?: return ParticipantCheck.Ineligible) == null ||
                    !strategies.acceptsParticipant(description.strategyKey, admittingTo?.let { modules.getModule(it.gameConfig.ruleConfig).id })
                ) {
                    return ParticipantCheck.Ineligible
                }
                return ParticipantCheck.Eligible(description)
            } catch (cause: Throwable) {
                if (!failurePolicy.isIsolatableInSynchronousCall(cause)) throw cause
                val signature = "${cause::class.qualifiedName}:${cause.message}"
                if (reported.put(definition.id, signature) != signature) logger.warn("Room participant callback failed providerId={} entityId={}", definition.id, entity.uuid, cause)
                return ParticipantCheck.Unavailable
            }
        }
        return ParticipantCheck.Ineligible
    }

    /**
     * 確認候選是目前世界裡已載入、未被接管的非玩家實體。
     *
     * @param entity 候選。
     * @param world 要求的世界。
     * @return 有效時為 true。
     */
    private fun validEntity(entity: Entity, world: ServerLevel): Boolean = entity !is ServerPlayer &&
        entity.isAlive &&
        entity.level() === world &&
        world.getEntity(entity.uuid) === entity &&
        world.chunkSource.hasChunk(entity.blockX shr 4, entity.blockZ shr 4) &&
        bindings.coordinator.keyFor(entity.uuid.toKotlinUuid()) == null

    /**
     * 從同一權威封套檢查來源唯一性。
     *
     * @param identity 經驗證的穩定來源。
     * @return 已在任一房間或對局時為 true。
     */
    private fun isClaimed(identity: RoomParticipantIdentity): Boolean {
        val state = persistence.characterSnapshot() ?: return true
        return identity in state.claimedParticipants
    }

    /**
     * 還沒檢查家具的席位。
     *
     * @property room 等人的房間。
     * @property seating 桌子的席位。
     * @property index 席位索引。
     * @property request 席位。
     */
    private data class SeatCandidate(val room: Room, val seating: SeatingSession, val index: Int, val request: SeatRequest)

    /** 明確區分不合格與無法確認，提供者失敗不被當作離座。 */
    private sealed interface ParticipantCheck {
        /**
         * 已確認可參加。
         *
         * @property participant 經驗證描述。
         */
        data class Eligible(val participant: RoomParticipant) : ParticipantCheck

        /** 明確不支援或未獲授權。 */
        data object Ineligible : ParticipantCheck

        /** 提供者暫時失敗，不能據此移除已存在成員。 */
        data object Unavailable : ParticipantCheck
    }

    /** 有界掃描與查詢的初始上限。 */
    private companion object {
        /** 每秒補查一次。 */
        const val SCAN_INTERVAL: Int = 20

        /** 一輪只收斂八個房間。 */
        const val ROOMS_PER_SCAN: Int = 8

        /** 每席最多驗證十六個候選，更多時保守略過。 */
        const val CANDIDATES_PER_SEAT: Int = 16

        /** 一次查詢最多讀取的附近桌子。 */
        const val TABLES_PER_QUERY: Int = 32

        /** 一次查詢最多回傳的席位。 */
        const val RESULTS_PER_QUERY: Int = 8

        /** 每隻實體最多每秒查詢一次。 */
        const val QUERY_INTERVAL: Long = 20L

        /** 全服一個 tick 最多執行的查詢數。 */
        const val QUERIES_PER_TICK: Int = 16

        /** 限流記錄容量。 */
        const val MAX_QUERY_SUBJECTS: Int = 4096
    }
}

/**
 * 判斷參與者提供者的策略是否允許實體參與房間。
 *
 * @param strategyKey 提供者要求的策略。
 * @param admittingRuleModuleId 準備加入的房間使用的規則。實體已是成員時為 null，只要求策略有登記。
 * @receiver 已登記的策略。
 * @return 可以參與時為 true。
 */
internal fun MahjongAiStrategyRegistry.acceptsParticipant(strategyKey: String, admittingRuleModuleId: String?): Boolean = if (admittingRuleModuleId == null) {
    strategyKey in getAllStrategyKeys()
} else {
    availabilityOf(strategyKey, admittingRuleModuleId) == AiStrategyAvailability.AVAILABLE
}
