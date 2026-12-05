package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.HandReadinessVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.runBlocking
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
     * @property view 視圖。
     */
    data class Sent(val connection: ObserverConnection, val venueId: Uuid, val epoch: Long, val view: ObserverView)

    /** 依順序記錄的同步輪次通知。 */
    val epochs = mutableListOf<Pair<ObserverConnection, Long>>()

    /** 依順序記錄的視圖。 */
    val sent = mutableListOf<Sent>()

    /** 依順序記錄的場地失效通知。 */
    val invalidations = mutableListOf<Pair<ObserverConnection, Uuid>>()

    /** 決定同步輪次通知是否送得出。 */
    var acceptEpoch: (ObserverConnection) -> Boolean = { true }

    /** 決定視圖是否送得出。 */
    var accept: (ObserverConnection, Uuid) -> Boolean = { _, _ -> true }

    /** 下一次 [send] 開始時執行一次的動作。 */
    var onNextSend: (() -> Unit)? = null

    /** 下一次 [invalidateVenue] 記錄後執行一次、可掛起的動作。 */
    var onNextInvalidation: (suspend () -> Unit)? = null

    /** 平台最後確認是否放行失效通知。拒絕時不記錄任何收件者。 */
    var acceptInvalidation = true

    /** [invalidateVenue] 被呼叫的次數，包含被拒絕的呼叫。 */
    var invalidationCalls = 0

    override fun beginEpoch(connection: ObserverConnection, epoch: Long): Boolean {
        if (!acceptEpoch(connection)) return false
        epochs += connection to epoch
        return true
    }

    override fun send(connection: ObserverConnection, venueId: Uuid, epoch: Long, view: ObserverView, source: Any?): Boolean {
        onNextSend?.let { action ->
            onNextSend = null
            action()
        }
        if (!accept(connection, venueId)) return false
        sent += Sent(connection, venueId, epoch, view)
        return true
    }

    override suspend fun invalidateVenue(connections: Set<ObserverConnection>, venueId: Uuid, requestId: Uuid): Boolean {
        invalidationCalls++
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
    val registry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }
    val visibility = GameVisibilityPolicyImpl(registry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
    return DefaultObserverViewProjector(
        visibilityPolicy = visibility,
        handReadinessVisibilityPolicy = HandReadinessVisibilityPolicy(moduleRegistry = registry, visibilityPolicy = visibility),
        failurePolicy = ExtensionFailurePolicy.Default,
        failureListener = { _, _, failure -> throw AssertionError("Unexpected degraded projection", failure) },
    )
}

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
    tableState = FakeTableStateFactory.create(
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

/** 在不可掛起的回呼中同步提交，模擬其他執行緒的權威提交。 */
internal fun AuthoritativeStateStore.commitBlocking(action: suspend AuthoritativeStateStore.() -> Unit) = runBlocking { action() }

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
