package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerDecisionTimer
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionDelivery
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionPrompt
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverViewUpdate
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.analysis.SpectatorHandAnalysisPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ActiveDecisionTimer
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerSampleSource
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerSamples
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.HandReadinessVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 測試用連線。每次建立都是不同的連線，比較只看物件身分。
 *
 * @property observerId 連線的玩家。
 */
internal class TestConnection(override val observerId: Uuid) : ObserverConnection

/** 可直接設定可見範圍、互動資格與連線的來源。可在查詢可見範圍時插入動作，模擬授權複查前的提交。 */
internal class FakeAudience : ObserverAudienceSource {
    /** 以場地索引的可見範圍內玩家。 */
    val tracking = mutableMapOf<Uuid, MutableSet<Uuid>>()

    /** 以場地索引的有互動資格玩家。 */
    val interacting = mutableMapOf<Uuid, MutableSet<Uuid>>()

    /** 以玩家索引的目前連線。 */
    val connections = mutableMapOf<Uuid, ObserverConnection>()

    /** 下一次 [isTracking] 被呼叫時執行一次的動作。 */
    var onNextIsTracking: (() -> Unit)? = null

    override fun trackingObserversById(): Map<Uuid, Set<Uuid>> = tracking.filterValues { it.isNotEmpty() }.mapValues { (_, ids) -> ids.toSet() }

    override fun isTracking(venueId: Uuid, observerId: Uuid): Boolean {
        onNextIsTracking?.let { action ->
            onNextIsTracking = null
            action()
        }
        return observerId in tracking[venueId].orEmpty()
    }

    override fun interactingObserversById(): Map<Uuid, Set<Uuid>> = interacting.filterValues { it.isNotEmpty() }.mapValues { (_, ids) -> ids.toSet() }

    override fun isInteracting(venueId: Uuid, observerId: Uuid): Boolean = observerId in interacting[venueId].orEmpty()

    override fun currentConnection(observerId: Uuid): ObserverConnection? = connections[observerId]

    /** 建立玩家的新連線並設為目前連線。 */
    fun connect(observerId: Uuid): TestConnection = TestConnection(observerId).also { connections[observerId] = it }

    /** 讓玩家進入或離開場地的可見範圍。 */
    fun track(venueId: Uuid, observerId: Uuid, isTracking: Boolean = true) {
        val ids = tracking.getOrPut(venueId) { mutableSetOf() }
        if (isTracking) ids += observerId else ids -= observerId
    }

    /** 給予或移除玩家在場地的互動資格。 */
    fun interact(venueId: Uuid, observerId: Uuid, isInteracting: Boolean = true) {
        val ids = interacting.getOrPut(venueId) { mutableSetOf() }
        if (isInteracting) ids += observerId else ids -= observerId
    }
}

/** 記錄送出內容的送出器。可指定送出成功與否，並在送出前插入動作。 */
internal class RecordingViewSender : ObserverViewSender {
    /**
     * 一次送出的視圖。
     *
     * @property connection 收件連線。
     * @property venueId 場地。
     * @property epoch 送出時的同步輪次。
     * @property update 送出的視圖與元件範圍。
     */
    data class Sent(val connection: ObserverConnection, val venueId: Uuid, val epoch: Long, val update: ObserverViewUpdate) {
        /** 送出的視圖。 */
        val view: ObserverView get() = update.view
    }

    /**
     * 一次送出的決策元件。
     *
     * @property connection 收件連線。
     * @property venueId 場地。
     * @property epoch 送出時的同步輪次。
     * @property decision 決策元件。
     * @property source 授權送出時取得的場地來源。
     */
    data class SentDecision(
        val connection: ObserverConnection,
        val venueId: Uuid,
        val epoch: Long,
        val decision: ObserverDecisionDelivery,
        val source: ObserverVenueSource,
    )

    /** 依順序記錄的同步輪次通知。 */
    val epochs = mutableListOf<Pair<ObserverConnection, Long>>()

    /** 依順序記錄的視圖。 */
    val sent = mutableListOf<Sent>()

    /** 依順序記錄的決策元件。 */
    val decisions = mutableListOf<SentDecision>()

    /** 依順序記錄的場地失效通知。 */
    val invalidations = mutableListOf<Pair<ObserverConnection, Uuid>>()

    /** 決定同步輪次通知是否送得出。 */
    var acceptEpoch: (ObserverConnection) -> Boolean = { true }

    /** 決定視圖是否送得出。 */
    var accept: (ObserverConnection, Uuid) -> Boolean = { _, _ -> true }

    /** 取得場地來源。回傳 null 表示場地已不存在。 */
    var sourceFor: (Uuid) -> ObserverVenueSource? = { TestVenueSource(it) }

    /** 決定決策元件是否送得出。 */
    var acceptDecision: (ObserverConnection, Uuid) -> Boolean = { _, _ -> true }

    /** 下一次 [sendDecision] 開始時執行一次的動作。 */
    var onNextDecision: (() -> Unit)? = null

    /** 下一次 [send] 開始時執行一次的動作。 */
    var onNextSend: (() -> Unit)? = null

    /** 下一次 [invalidateVenue] 記錄後執行一次、可掛起的動作。 */
    var onNextInvalidation: (suspend () -> Unit)? = null

    /** 平台最後確認是否放行失效通知。拒絕時不記錄任何收件者。 */
    var acceptInvalidation = true

    /** [invalidateVenue] 被呼叫的次數，包含被拒絕的呼叫。 */
    var invalidationCalls = 0

    /** 每次送決策元件都失敗的場地。 */
    val failingDecisionVenueIds = mutableSetOf<Uuid>()

    /** 每次交付都失敗的場地。 */
    val failingInvalidationVenueIds = mutableSetOf<Uuid>()

    override fun beginEpoch(connection: ObserverConnection, epoch: Long): Boolean {
        if (!acceptEpoch(connection)) return false
        epochs += connection to epoch
        return true
    }

    override fun send(connection: ObserverConnection, venueId: Uuid, epoch: Long, update: ObserverViewUpdate, source: Any?): Boolean {
        onNextSend?.let { action ->
            onNextSend = null
            action()
        }
        if (!accept(connection, venueId)) return false
        sent += Sent(connection, venueId, epoch, update)
        return true
    }

    override fun captureSource(venueId: Uuid): ObserverVenueSource? = sourceFor(venueId)

    override fun sendDecision(
        connection: ObserverConnection,
        venueId: Uuid,
        epoch: Long,
        decision: ObserverDecisionDelivery,
        source: ObserverVenueSource,
    ): Boolean {
        onNextDecision?.let { action ->
            onNextDecision = null
            action()
        }
        check(venueId !in failingDecisionVenueIds) { "decision for $venueId" }
        if (!acceptDecision(connection, venueId)) return false
        decisions += SentDecision(connection, venueId, epoch, decision, source)
        return true
    }

    override suspend fun invalidateVenue(connections: Set<ObserverConnection>, venueId: Uuid, requestId: Uuid): Boolean {
        invalidationCalls++
        check(venueId !in failingInvalidationVenueIds) { "invalidation of $venueId" }
        if (!acceptInvalidation) return false
        connections.forEach { invalidations += it to venueId }
        onNextInvalidation?.let { action ->
            onNextInvalidation = null
            action()
        }
        return true
    }

    /** 清除所有紀錄。 */
    fun clear() {
        epochs.clear()
        sent.clear()
        decisions.clear()
        invalidations.clear()
    }
}

/**
 * 計算投影次數、並可在投影中插入動作的投影器。
 *
 * @property delegate 實際投影。
 */
internal class CountingProjector(private val delegate: ObserverViewProjector) : ObserverViewProjector {
    /** 投影次數。 */
    var count = 0

    /** 下一次投影時執行一次的動作。 */
    var onNextProject: (() -> Unit)? = null

    override fun project(venue: Any?, gameRevision: Long?, observerId: Uuid, role: ObserverRole): ObserverView {
        count++
        onNextProject?.let { action ->
            onNextProject = null
            action()
        }
        return delegate.project(venue, gameRevision, observerId, role)
    }
}

/** 以內建規則建立的預設投影。降級時直接拋出，測試不應出現降級。 */
internal fun defaultProjector(): DefaultObserverViewProjector {
    val registry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
    val visibility = GameVisibilityPolicyImpl(registry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
    return DefaultObserverViewProjector(
        visibilityPolicy = visibility,
        handReadinessVisibilityPolicy = HandReadinessVisibilityPolicy(moduleRegistry = registry, visibilityPolicy = visibility),
        spectatorHandAnalysisPolicy = SpectatorHandAnalysisPolicy(
            moduleRegistry = registry,
            visibilityPolicy = visibility,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        moduleRegistry = registry,
        failurePolicy = ExtensionFailurePolicy.Default,
        failureListener = { _, _, failure -> throw AssertionError("Unexpected degraded projection", failure) },
    )
}

/**
 * 測試用場地來源。
 *
 * @property venueId 取得來源時的場地。
 */
internal data class TestVenueSource(val venueId: Uuid) : ObserverVenueSource

/** 測試用決策提示。 */
internal data object TestDecisionPrompt : ObserverDecisionPrompt

/** 可直接改寫樣本的計時器來源。 */
internal class TestTimerSource : DecisionTimerSampleSource {
    override val samples = MutableStateFlow(DecisionTimerSamples(clearGeneration = 0L, venues = emptyMap(), removedVersions = emptyMap(), absentVersion = 0L))
}

/**
 * 可直接推進的單調時間來源。
 *
 * @property now 目前回傳的時間。
 */
internal class TestMonotonicClock(var now: Duration = Duration.ZERO) : MonotonicClock {
    override fun now(): Duration = now
}

/** 以內建判定建立、提示固定為 [TestDecisionPrompt] 的決策投影。降級時直接拋出。 */
internal fun testDecisionProjector(): ObserverDecisionProjector = ObserverDecisionProjector(
    authorityResolver = GameDecisionAuthorityResolver(),
    promptProjector = { _, _, _ -> TestDecisionPrompt },
    failurePolicy = ExtensionFailurePolicy.Default,
    failureListener = { _, _, failure -> throw AssertionError("Unexpected degraded projection", failure) },
)

/**
 * 以測試替身組出的複製器。
 *
 * @param store 權威狀態。
 * @param projector 視圖投影。
 * @param audience 收件範圍。
 * @param sender 送出器。
 * @param timerSource 計時器樣本。
 * @param clock 計算剩餘時間的時間來源。
 * @return 受測的複製器。
 */
internal fun testReplicator(
    store: AuthoritativeStateStore,
    projector: ObserverViewProjector,
    audience: ObserverAudienceSource,
    sender: ObserverViewSender,
    timerSource: DecisionTimerSampleSource = TestTimerSource(),
    clock: MonotonicClock = TestMonotonicClock(),
): ObserverViewReplicator = ObserverViewReplicator(
    store = store,
    projector = projector,
    decisionProjector = testDecisionProjector(),
    timerSource = timerSource,
    clock = clock,
    audience = audience,
    sender = sender,
)

/**
 * 建立測試房間。
 *
 * @param id 場地。
 * @param hostId 房主。
 * @param members 房主以外的真人成員。
 * @param aiIds AI 成員。
 * @return 測試房間。
 */
internal fun testRoom(id: Uuid, hostId: Uuid, members: List<Uuid> = emptyList(), aiIds: List<Uuid> = emptyList()): Room = Room(
    id = id,
    hostId = hostId,
    gameConfig = GameConfig(RiichiRuleConfig()),
    playerIds = listOf(hostId) + members + aiIds,
    readyPlayerIds = aiIds,
    aiPlayerStrategyKeys = aiIds.associateWith { "mahjongcraft:random" },
)

/**
 * 建立兩人測試對局。
 *
 * @param id 場地。
 * @param hostId 東家的真人。
 * @param secondId 南家。
 * @param secondIsAi 南家是否為 AI。
 * @return 測試對局。
 */
internal fun testGame(id: Uuid, hostId: Uuid, secondId: Uuid = Uuid.random(), secondIsAi: Boolean = false): Game = Game(
    tableState = FakeRiichiTableStateFactory.create(
        id = id,
        players = listOf(
            FakeMahjongPlayerFactory.create(seatWind = Wind.EAST, id = hostId),
            FakeMahjongPlayerFactory.create(seatWind = Wind.SOUTH, id = secondId),
        ),
        config = RiichiRuleConfig(),
    ),
    flowConfig = GameConfig(RiichiRuleConfig()).flowConfig,
    hostId = hostId,
    aiPlayerStrategyKeys = if (secondIsAi) mapOf(secondId to "mahjongcraft:random") else emptyMap(),
)

/**
 * 建立東家已摸牌、正在計時等他出牌的測試對局。
 *
 * @param id 場地。
 * @param hostId 東家，也是要做決策的玩家。
 * @param secondId 南家。
 * @return 測試對局。
 */
internal fun timedGame(id: Uuid, hostId: Uuid, secondId: Uuid = Uuid.random()): Game = testGame(id, hostId, secondId).copy(
    tableState = FakeRiichiTableStateFactory.create(
        id = id,
        players = listOf(
            FakeMahjongPlayerFactory.create(seatWind = Wind.EAST, id = hostId, hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East)),
            FakeMahjongPlayerFactory.create(seatWind = Wind.SOUTH, id = secondId),
        ),
        config = RiichiRuleConfig(),
    ),
)

/**
 * 建立對局目前計時等 [playerId] 做的決策的計時器。
 *
 * @param game 對局。
 * @param playerId 做決策的玩家。
 * @param loadGeneration 計時器所屬的載入代數。
 * @param startedAt 開始計時的時間。
 * @return 計時器。
 */
internal fun activeTimer(game: Game, playerId: Uuid, loadGeneration: Long, startedAt: Duration = Duration.ZERO): ActiveDecisionTimer = ActiveDecisionTimer(
    decision = checkNotNull(GameDecisionAuthorityResolver().resolve(game)[playerId]) { "The player has no timed decision" },
    timer = PlayerDecisionTimer(playerId = playerId, startedAt = startedAt, baseDuration = 10.seconds, reserveAtStart = 20.seconds),
    loadGeneration = loadGeneration,
)

/** 以房間取代場地目前的內容。`null` 時場地變成空的。 */
internal suspend fun AuthoritativeStateStore.putRoom(id: Uuid, room: Room?) = update { state ->
    AuthoritativeStateUpdate(
        state = state.copy(rooms = if (room == null) state.rooms - id else state.rooms + (id to room), games = state.games - id),
        result = Unit,
    )
}

/** 以對局取代場地目前的內容。 */
internal suspend fun AuthoritativeStateStore.putGame(game: Game) = update { state ->
    AuthoritativeStateUpdate(
        state = state.copy(rooms = state.rooms - game.id, games = state.games + (game.id to game)),
        result = Unit,
    )
}

/**
 * 在不可掛起的回呼中同步提交，模擬其他執行緒的權威提交。
 *
 * @param action 提交的工作。
 */
internal expect fun AuthoritativeStateStore.commitBlocking(action: suspend AuthoritativeStateStore.() -> Unit)

/**
 * 建立測試用互動回覆。
 *
 * @param supersedesPending 是否取代同一連線同一場地尚未完成的同類回覆。
 * @param isStillWanted 是否仍需要回覆。
 * @param send 送出回覆。
 * @return 互動回覆。
 */
internal fun testReply(
    supersedesPending: Boolean = false,
    isStillWanted: (AuthoritativeStateSnapshot) -> Boolean = { true },
    send: (ObserverConnection, Uuid, AuthoritativeStateSnapshot) -> ObserverInteractionReply.Result,
): ObserverInteractionReply = object : ObserverInteractionReply {
    override val supersedesPending: Boolean = supersedesPending

    override fun isStillWanted(sample: AuthoritativeStateSnapshot): Boolean = isStillWanted(sample)

    override fun send(connection: ObserverConnection, venueId: Uuid, sample: AuthoritativeStateSnapshot): ObserverInteractionReply.Result = send(connection, venueId, sample)
}
