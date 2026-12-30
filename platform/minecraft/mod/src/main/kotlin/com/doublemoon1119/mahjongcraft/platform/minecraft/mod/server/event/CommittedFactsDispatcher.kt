package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsUpdatedEvent
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventProjectionReporter
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventPublicMarkerResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.event.GameEventDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.event.GameEventDeliveryReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.event.GameEventLocationSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.event.GameEventScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.event.GameEventSubscriptions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.event.v0.GameEventContexts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement.AchievementService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.MatchStatisticsService
import net.minecraft.server.MinecraftServer
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.Uuid

/**
 * 將權威提交交給事件佇列，解鎖後以同一公開批次判定內建通用成果並通知第三方。
 *
 * 事件佇列只攜帶投影後的公開批次，不保留原始事實或對局。
 *
 * @property store 提供權威交易提交與釋放通知的 store。
 * @property achievementService 處理原版成果判定的服務。
 * @property moduleRegistry 建立規則中立事件投影器所需的模組 registry。
 * @property locations 由記憶體位置索引提供事件產生當下的桌子位置。
 * @property reporter 回報事件交付失敗的診斷元件。
 * @property exclusions 由 debug 流程共用的場次排除名單。
 * @property failurePolicy 判斷第三方事件監聽者與事件投影丟出的失敗能否隔離。
 * @property markerResolvers 與 extension bootstrap 共用的規則公開標記 registry。
 * @property statistics 對局數據。包含排除名單中的對局，是否列入由它判斷。
 */
@OptIn(ExperimentalAtomicApi::class)
class CommittedFactsDispatcher(
    private val store: AuthoritativeStateStore,
    private val achievementService: AchievementService,
    private val moduleRegistry: MahjongModuleRegistry,
    private val locations: GameEventLocationSource,
    private val reporter: GameEventDeliveryReporter,
    private val exclusions: GameEventExclusions,
    private val failurePolicy: ExtensionFailurePolicy,
    private val markerResolvers: GameEventPublicMarkerResolverRegistry,
    private val statistics: MatchStatisticsService,
) {
    /** 記錄個別接收端失敗而不阻斷另一端的診斷 logger。 */
    private val logger = mahjongCraftLogger(CommittedFactsDispatcher::class)

    /** 目前有效 server session。舊 listener 即使稍後回呼也會被此身份檢查拒絕。 */
    private val activeSession = AtomicReference<Session?>(null)

    /** 保護 session 的發布、停止與撤除狀態。 */
    private val lifecycleLock = Any()

    /** 所屬存檔是否已經撤除。撤除後不再發布 session。只在持有 [lifecycleLock] 時讀寫。 */
    private var retired = false

    /**
     * 目前 session 是否還有已提交、尚未交付完的遊戲事件，見 [GameEventDelivery.hasUndeliveredEvents]。
     *
     * @return 還有沒交付完的事件時為 true。沒有 session 時為 false。
     */
    fun hasUndeliveredEvents(): Boolean = activeSession.load()?.delivery?.hasUndeliveredEvents() == true

    /**
     * 為指定伺服器啟動遊戲事件分派，事件交付排到伺服器主執行緒。重新啟動時先停止原本的 session；所屬存檔已撤除時不發布新 session。
     *
     * @param server 要接收事件交付工作的 Minecraft server。
     */
    fun startSession(server: MinecraftServer) {
        startSession(
            scheduler = ServerThreadGameEventScheduler(server),
            serverProvider = { server },
        )
    }

    /**
     * 供正式環境與 JVM 測試共用的啟動入口。測試可提供非 Minecraft 的排程器。
     *
     * @param scheduler 將交付工作排入主執行緒的排程器。
     * @param serverProvider 目前 session 對應的 server。省略時不安裝 server 情境轉換綁定。
     * @param subscriptions 本次橋接使用的訂閱點。正式環境使用全域端點，測試可提供獨立集合。
     */
    internal fun startSession(
        scheduler: GameEventScheduler,
        serverProvider: (() -> MinecraftServer)? = null,
        subscriptions: GameEventSubscriptions = GameEventSubscriptions.global(),
    ) {
        stopSession()
        val delivery = GameEventDelivery(
            projector = GameEventProjector(
                moduleRegistry = moduleRegistry,
                markerResolvers = markerResolvers,
                failurePolicy = failurePolicy,
                projectionReporter = object : GameEventProjectionReporter {
                    override fun markerFailed(ruleModuleId: String, matchId: Uuid, eventKind: String, winnerId: Uuid?, cause: Throwable) {
                        logger.warn(
                            "Public event markers failed rule={} matchId={} kind={} winnerId={}",
                            ruleModuleId,
                            matchId,
                            eventKind,
                            winnerId,
                            cause,
                        )
                    }
                },
            ),
            scheduler = scheduler,
            locations = locations,
            reporter = reporter,
            matchStarted = subscriptions.matchStarted,
            roundSettled = subscriptions.roundSettled,
            matchEnded = subscriptions.matchEnded,
            failurePolicy = failurePolicy,
            actionsPerformed = subscriptions.actionsPerformed,
            roundCompleted = subscriptions.roundCompleted,
            eventBatchCommitted = subscriptions.eventBatchCommitted,
            ruleResultsResolved = subscriptions.ruleResultsResolved,
            playerStatisticsUpdated = subscriptions.playerStatisticsUpdated,
        )
        val sessionId = delivery.startSession()
        lateinit var session: Session
        val listener = object : CommittedFactsListener {
            override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                if (activeSession.load() !== session) return
                isolated(facts, "Recording player statistics") { statistics.onCommitted(facts) }
                if (exclusions.contains(facts.matchId)) return
                isolated(facts, "Dispatching game events") {
                    delivery.onCommitted(
                        sessionId = sessionId,
                        sequence = sequence,
                        facts = facts,
                        onBatchDelivered = { batch ->
                            achievementService.consume(batch) { activeSession.load() === session }
                        },
                    )
                }
            }

            override fun onReleased(sequence: Long) {
                if (activeSession.load() !== session) return
                delivery.onReleased(sessionId, sequence)
            }
        }
        session = Session(sessionId, delivery)
        synchronized(lifecycleLock) {
            if (retired) {
                delivery.stopSession(sessionId)
                return
            }
            session.contextBinding = serverProvider?.let { provider ->
                GameEventContexts.install(provider) { context ->
                    activeSession.load() === session && delivery.belongsToSession(context, sessionId)
                }
            }
            activeSession.store(session)
            store.setCommittedFactsListener(listener)
        }
    }

    /**
     * 通知擴充一位玩家的對局數據更新。必須在伺服器主執行緒呼叫。沒有 session 時不通知。
     *
     * @param event 對局數據更新。
     */
    fun publishStatisticsUpdate(event: PlayerStatisticsUpdatedEvent) {
        activeSession.load()?.let { it.delivery.deliverStatisticsUpdate(it.sessionId, event) }
    }

    /**
     * 執行一個接收端，失敗時記錄並讓其他接收端繼續。接收端會呼叫規則擴充；不可隔離的失敗（例如嚴重錯誤）原樣往外傳。
     *
     * @param facts 接收端處理的事實。
     * @param action 記錄使用的動作名稱。
     * @param block 接收端。
     */
    private inline fun isolated(facts: CommittedGameFacts, action: String, block: () -> Unit) {
        try {
            block()
        } catch (cause: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(cause)) throw cause
            logger.warn("{} failed for match {} at venue {}", action, facts.matchId, facts.venueId, cause)
        }
    }

    /**
     * 停止目前 server session，解除 store 接收者並捨棄尚未交付的事件。
     *
     * - 舊事件的情境與排程工作不會轉交給下一個 server；已排入但尚未交付的批次失效。
     * - 只解除這個 session 自己安裝的事件情境綁定，之後別的 session 安裝的綁定不受影響。
     * - 可從任何執行緒呼叫，可重複呼叫。
     */
    fun stopSession() = synchronized(lifecycleLock) {
        val session = activeSession.exchange(null) ?: return@synchronized
        store.setCommittedFactsListener(CommittedFactsListener.NONE)
        session.delivery.stopSession(session.sessionId)
        session.contextBinding?.let(GameEventContexts::clear)
        exclusions.clear()
    }

    /**
     * 所屬存檔撤除時呼叫：停止目前的 session，之後的啟動也不再發布 session。與發布互斥，撤除後不會留下或覆蓋程序層的事件情境綁定。
     * 可從任何執行緒呼叫，可重複呼叫。
     */
    fun retire() {
        synchronized(lifecycleLock) { retired = true }
        stopSession()
    }

    /**
     * 一個 session 的交付上下文。
     *
     * @property sessionId 此 session 的唯一識別碼。
     * @property delivery 此 session 的事件交付器。
     */
    private class Session(
        val sessionId: Uuid,
        val delivery: GameEventDelivery,
    ) {
        /** 這個 session 安裝的事件情境綁定。測試入口沒有提供伺服器時為 null。 */
        @Volatile
        var contextBinding: GameEventContexts.Binding? = null
    }
}
