package com.doublemoon1119.mahjongcraft.extension.testing.v0

import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.extension.testing.registry.extensionTestRegistries
import com.doublemoon1119.mahjongcraft.extension.testing.registry.headlessFlowRegistries
import com.doublemoon1119.mahjongcraft.flow.common.error.ApplicationError
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.isDrawWindowOpenFor
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowSession
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.rule.MahjongRuleConfigDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.TableStateSnapshotDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDto
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.AuthoritativeComponentValidatorImpl
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.PolymorphicSerializer
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * 給擴充作者測試規則用的一張桌子：走正式的房間用例、開局、命令分派、AI 與自動推進、決策計時、回房與中止，不需要啟動遊戲。
 *
 * - 只登記 [create] 傳入的 extension 與規則中立的內建整合，不載入任何隨 MahjongCraft 發布的規則。
 * - 權威狀態只屬於這張桌子；保存與讀檔走正式的存檔格式。
 * - 時間是虛擬的，只在 [advanceTime] 時前進；歷史記錄的時間戳也跟著虛擬時間。
 * - 房間、玩家、場次、副露、反應視窗與規則選擇視窗的識別碼依建立順序固定，AI 決策在呼叫端的協程裡同步完成，沒有等待上限。
 * - 命令只做那一個命令，之後的 AI 與自動步驟要另外呼叫 [runAutomatic]。
 */
class ExtensionTestTable private constructor(
    private val registries: CoreExtensionRegistries,
    private val ids: IdSequence,
    private val matchSeed: MatchSeed,
    /** 場地識別碼：開局前是房間，開局後是對局。 */
    val venueId: Uuid,
    /** 房主，也就是第一個座位。 */
    val hostId: Uuid,
) {
    /** 無頭流程使用的 registry。 */
    private val flowRegistries: HeadlessFlowRegistries = registries.headlessFlowRegistries()

    /** 決策計時與歷史記錄共用的虛擬時間。 */
    private val clock = VirtualClock()

    /** 同步呼叫 AI 策略，沒有等待上限。 */
    private val decisionExecutor = AiDecisionExecutor(
        dispatcher = Dispatchers.Unconfined,
        capacity = 1,
        failurePolicy = ExtensionFailurePolicy.Default,
        timeout = Duration.INFINITE,
    )

    /** 正式的存檔格式。 */
    private val persistenceCodec = AuthoritativeStatePersistenceCodec(
        registries = registries.persistenceRegistries,
        componentValidator = AuthoritativeComponentValidatorImpl(registries.moduleRegistry, registries.componentRegistry),
        skippedHistoryEventReporter = { matchId, sequence, failure ->
            throw IllegalStateException("History event $sequence of match $matchId could not be converted", failure)
        },
    )

    /** 正式的網路格式。 */
    private val networkJson = NetworkJson(registries.networkRegistries)

    /** 目前的伺服器流程；讀檔後換成新的一份。 */
    private var session: HeadlessFlowSession = newSession(startsInitializing = false)

    /** 依目前的房間或對局列出的玩家，依座位順序排列。 */
    suspend fun playerIds(): List<Uuid> = game()?.tableState?.players?.map { it.id } ?: checkNotNull(session.roomRepository.getRoom(venueId)).playerIds

    /**
     * 房間目前的設定。
     *
     * @return 房間設定；開局後場地不是房間時為 null。
     */
    suspend fun roomConfig(): GameConfig? = session.roomRepository.getRoom(venueId)?.gameConfig

    /**
     * 房主更新房間設定，走正式的房間用例。改成另一條規則時，策略不適用新規則的 AI 改用新規則的預設策略。
     *
     * @param config 新的設定。
     * @return 房間實際套用的設定，或房間拒絕的原因，例如設定不適合目前的玩家人數。
     */
    suspend fun updateConfig(config: GameConfig): Outcome<GameConfig, ApplicationError> = when (val result = session.updateConfig(venueId, hostId, config)) {
        is Outcome.Success -> Outcome.Success(result.value.room.gameConfig)
        is Outcome.Error -> result
    }

    /**
     * 房主開局，走正式的開局用例。場次識別碼依建立順序固定，種子固定為建立時的種子。
     *
     * 尚未準備的真人先準備，如同玩家在房間按下準備；更新房間設定後也不必另外處理。
     *
     * @param seatOrder 指定座位順序；null 時依正式流程決定。
     * @return 成功或開局被拒絕的原因。
     */
    suspend fun start(seatOrder: List<Uuid>? = null): Outcome<Unit, ApplicationError> {
        val room = session.roomRepository.getRoom(venueId)
        if (room != null) {
            (room.playerIds - hostId - room.readyPlayerIds.toSet()).forEach { playerId ->
                checkSucceeded(session.toggleReady(venueId, playerId), "get ready")
            }
        }
        return session.startGame(
            roomId = venueId,
            operatorId = hostId,
            matchSeed = matchSeed,
            seatOrder = seatOrder,
            matchId = ids.next(),
        ).withoutValue()
    }

    /**
     * 目前的桌況。
     *
     * @return 桌況；場地是房間時為 null。
     */
    suspend fun tableState(): TableState? = game()?.tableState

    /**
     * 目前開著的規則選擇。
     *
     * @return 規則選擇；場地是房間或沒有開著的規則選擇時為 null。
     */
    suspend fun pendingRuleDecision(): PendingRuleDecision? = game()?.pendingRuleDecision

    /**
     * 目前的完整權威對局，給 MahjongCraft 自己的測試使用。擴充的測試使用 [tableState] 與 [pendingRuleDecision]。
     *
     * @return 對局；場地是房間時為 null。
     */
    @MahjongCraftPlatformApi
    suspend fun game(): Game? = session.gameRepository.getGame(venueId)

    /**
     * 觀察者依正式可見性規則看到的桌況，例如確認別家的暗牌不會被看見。
     *
     * @param observerId 觀察者，可以是玩家或旁觀者。
     * @return 觀察者看到的桌況；場地是房間時為 null。
     */
    suspend fun viewFor(observerId: Uuid): TableStateSnapshot? = game()?.let { session.visibilityPolicy.snapshotFor(it, observerId) }

    /**
     * 觀察者經過正式網路格式收到的桌況，例如確認只有擁有者看得到的規則資料不會送給其他玩家或旁觀者。
     *
     * @param observerId 觀察者，可以是玩家或旁觀者。
     * @return 送出再收回的桌況；場地是房間時為 null。
     */
    suspend fun networkViewFor(observerId: Uuid): TableStateSnapshot? = viewFor(observerId)?.let { view ->
        val encoded = networkJson.encodeToString(TableStateSnapshotDto.serializer(), view.toDto(registries.networkRegistries))
        networkJson.decodeFromString(TableStateSnapshotDto.serializer(), encoded).toDomain(registries.networkRegistries)
    }

    /**
     * 觀察者依正式可見性規則看到的規則選擇，例如確認尚未公開的選牌只有提交者自己看得到。
     *
     * @param observerId 觀察者，可以是玩家或旁觀者。
     * @return 觀察者看到的規則選擇；沒有對局或沒有開著的規則選擇時為 null。
     */
    suspend fun ruleDecisionViewFor(observerId: Uuid): RuleDecisionSnapshot? = game()?.let { session.visibilityPolicy.ruleDecisionSnapshotFor(it, observerId) }

    /**
     * 玩家目前的合法動作，走正式的查詢用例。
     *
     * @param playerId 玩家。
     * @return 合法動作，或查詢失敗的原因。
     */
    suspend fun legalActions(playerId: Uuid): Outcome<List<GameAction>, GameError> = session.getLegalActions(venueId, playerId)

    /**
     * 以玩家的身分執行一個動作，例如捨牌、自摸、回應別人的捨牌或擴充動作。動作依玩家目前的操作情境轉成命令後分派。
     *
     * 摸牌不是規則列出的動作，改用 [dispatch] 送出 [GameCommand.Draw]。
     *
     * @param playerId 玩家。
     * @param action 要執行的動作。
     * @param selectedTileIds 擴充動作需要的選牌。
     * @return 成功或失敗的原因。目前沒有輪到這位玩家時為 [GameError.NotPlayersTurn]；動作在這個情境無法轉成命令時為
     *   [GameError.IllegalAction]。
     */
    suspend fun perform(playerId: Uuid, action: GameAction, selectedTileIds: List<Uuid> = emptyList()): Outcome<Unit, GameError> {
        val game = game() ?: return Outcome.Error(GameError.GameNotFound(venueId))
        val context = session.actionContexts.resolveFor(game.tableState, playerId) ?: return Outcome.Error(GameError.NotPlayersTurn(playerId, venueId))
        val command = session.commandMapper.toCommand(context, action, selectedTileIds) ?: return Outcome.Error(GameError.IllegalAction(playerId, venueId, action))
        return dispatch(playerId, command)
    }

    /**
     * 以玩家的身分送出一個命令，例如摸牌或擴充命令，如同玩家自己操作。
     *
     * @param playerId 玩家。
     * @param command 命令。
     * @return 成功或失敗的原因。
     */
    suspend fun dispatch(playerId: Uuid, command: GameCommand): Outcome<Unit, GameError> = session.coordinator.dispatch(venueId, playerId, command).outcome

    /**
     * 直接改寫目前的桌況，例如換掉手牌來準備要測的局面。改寫後的組件仍經正式的驗證，不改流程階段與決策計時。
     *
     * @param transform 依目前桌況產生新的桌況。
     * @return 寫入後的桌況。
     * @throws IllegalStateException 場地目前沒有對局。
     */
    suspend fun prepareTable(transform: (TableState) -> TableState): TableState = checkNotNull(session.prepareTable(venueId, transform)) { "The venue has no game" }

    /**
     * 執行 AI 與自動步驟，直到輪到真人做決定或沒有事可做為止。
     *
     * 自動步驟包含局與局之間的銜接，以及終局後回到房間；對局結束後場地回到房間，[tableState] 變成 null。
     *
     * @param drawForHumans 輪到真人摸牌時是否由伺服器代摸，如同 Minecraft 的自動摸牌；false 時停在真人摸牌前。
     * @param maxSteps 最多執行的步驟數。
     * @return 實際執行的步驟數。
     * @throws IllegalStateException 超過 [maxSteps] 仍沒有停下。
     */
    suspend fun runAutomatic(drawForHumans: Boolean = true, maxSteps: Int = DEFAULT_MAX_STEPS): Int {
        repeat(maxSteps) { step ->
            val progressed = session.changesGame(venueId) {
                if (!session.step(venueId) && drawForHumans) drawForHuman()
            }
            if (!progressed) return step
        }
        error("Automatic steps did not settle within $maxSteps steps")
    }

    /**
     * 輪到真人摸牌時代他摸牌，判斷比照 Minecraft 的自動摸牌。牌山已空時摸牌不會被採用，但會接著寫入本局的流局結算。
     */
    private suspend fun drawForHuman() {
        val reading = session.coordinator.readGame(venueId) ?: return
        val game = reading.game
        if (game.isMatchOver || game.pendingTransition != null || game.pendingRuleDecision != null) return
        val current = game.tableState.currentPlayer
        if (game.isAi(current.id) || current.id in game.forcedAutoPlayPlayerIds || !game.tableState.isDrawWindowOpenFor(current.id)) return
        session.coordinator.dispatchOnBehalf(venueId, current.id, GameCommand.Draw, expected = reading)
    }

    /**
     * 讓虛擬時間前進，並處理因此逾時的決策。逾時的玩家轉為強制自動操作，之後由 [runAutomatic] 代打。
     *
     * @param duration 前進的時間。
     * @return 是否有決策因此逾時。
     */
    suspend fun advanceTime(duration: Duration): Boolean {
        require(!duration.isNegative()) { "Time cannot move backwards" }
        clock.elapsed += duration
        return session.decisionTimeouts.processExpiredDecisions(venueId)
    }

    /**
     * 直接以正式的回房用例回到房間，例如測試停在終局之後、還沒有執行 [runAutomatic] 時。
     *
     * @return 成功或失敗的原因，例如對局尚未結束。
     */
    suspend fun returnToRoom(): Outcome<Unit, ApplicationError> = session.returnToRoom(venueId).withoutValue()

    /**
     * 中止目前的對局並還原房間，走正式的中止用例。
     *
     * @param reasonId 中止原因識別碼。
     * @return 是否中止了對局。
     */
    suspend fun abort(reasonId: String = ABORT_REASON_ID): Boolean = session.abortGame.abortWhile(
        gameId = venueId,
        reasonId = reasonId,
        diagnostic = { "Aborted by the extension test table" },
        eligible = { true },
    )

    /**
     * 目前還在等待寫入牌譜的玩家動作，依發生順序排列，例如確認擴充動作有進入牌譜、讀檔後也讀得回來。
     *
     * @return 玩家動作。
     */
    suspend fun recordedActions(): List<GameAction> = historyFacts().filterIsInstance<HistoryFact.ActionAccepted>().map { it.action }

    /**
     * 目前還在等待寫入牌譜的歷史事實，依發生順序排列，給 MahjongCraft 自己的測試使用。擴充的測試使用 [recordedActions]。
     *
     * @return 歷史事實。
     */
    @MahjongCraftPlatformApi
    suspend fun historyFacts(): List<HistoryFact> = session.store.snapshot().historyRecordingState.pendingEvents.map { it.fact }

    /**
     * 以正式的存檔格式保存權威狀態，再像伺服器重新啟動一樣讀回來，之後的操作都在讀回的狀態上進行。
     *
     * @return 保存的存檔內容。
     */
    suspend fun saveAndReload(): String {
        val snapshot = session.store.snapshot()
        val encoded = persistenceCodec.encode(snapshot.rooms.values, snapshot.games.values, snapshot.historyRecordingState)
        val decoded = persistenceCodec.decode(encoded)
        session = newSession(startsInitializing = true)
        session.installLoadedState(AuthoritativeStateSnapshot(decoded.rooms, decoded.games, decoded.historyRecordingState))
        return encoded
    }

    /**
     * 規則在這份設定下需要的規則選擇預設時間，與房間設定畫面採用的值相同。
     *
     * @param ruleModuleId 規則模組 ID。
     * @param ruleConfig 規則設定。
     * @return 預設時間；規則在這份設定下不需要規則選擇，或沒有登記選擇流程時為 null。
     */
    fun defaultRuleDecision(ruleModuleId: String, ruleConfig: MahjongRuleConfig): RuleDecisionConfig? = registries.ruleDecisionResolverRegistry.findDefaultConfig(ruleModuleId, ruleConfig)

    /**
     * 以正式的網路格式送出再收回規則設定，例如確認設定畫面送來的設定能完整還原。收回的設定應與送出的相等。
     *
     * @param config 要送出的規則設定。
     * @return 收回的規則設定。
     */
    fun networkRoundTrip(config: MahjongRuleConfig): MahjongRuleConfig {
        val serializer = PolymorphicSerializer(MahjongRuleConfigDto::class)
        val encoded = networkJson.encodeToString(serializer, registries.networkRegistries.ruleConfig.toDto(config))
        return registries.networkRegistries.ruleConfig.toDomain(networkJson.decodeFromString(serializer, encoded))
    }

    /**
     * 建立一份新的伺服器流程與權威狀態。
     *
     * @param startsInitializing 是否從讀檔的初始化階段開始。
     * @return 新的伺服器流程。
     */
    private fun newSession(startsInitializing: Boolean): HeadlessFlowSession {
        val store = AuthoritativeStateStore(
            historyRecordingEnabled = true,
            historyClock = clock.history,
            maxPendingHistoryEvents = MAX_PENDING_HISTORY_EVENTS,
            tilePresentationResolver = HistoryTilePresentationResolverImpl(registries.moduleRegistry, registries.componentRegistry),
            enforcesVenueWriteProofs = true,
            startsInitializing = startsInitializing,
        )
        return HeadlessFlowSession(registries = flowRegistries, store = store, decisionExecutor = decisionExecutor, clock = clock.monotonic, ids = ids)
    }

    /**
     * 建立房間與座位。
     *
     * @param config 房間設定。
     * @param seats 座位；第一個是房主，必須是真人。
     */
    private suspend fun seat(config: GameConfig, seats: List<ExtensionTestSeat>) {
        checkSucceeded(session.createRoom(venueId, hostId, config, hostAiStrategyKey = null), "create the room")
        seats.drop(1).forEach { seat ->
            when (seat) {
                ExtensionTestSeat.Human -> checkSucceeded(session.joinRoom(venueId, ids.next()), "join the room")
                is ExtensionTestSeat.Ai -> checkSucceeded(session.addAiPlayer(venueId, hostId, seat.strategyKey), "add an AI player")
            }
        }
    }

    /** 建立測試桌。 */
    companion object {
        /** [runAutomatic] 預設的步驟上限。 */
        const val DEFAULT_MAX_STEPS: Int = 10_000

        /** [abort] 預設的中止原因。 */
        const val ABORT_REASON_ID: String = "mahjongcraft_testing:aborted"

        /** 保留的待寫歷史事件上限，足以保留整場測試對局。 */
        private const val MAX_PENDING_HISTORY_EVENTS = 100_000

        /**
         * 建立一張只登記 [extensions] 的測試桌，並依 [seats] 建好房間。
         *
         * @param extensions 要測試的 extension。
         * @param config 房間的初始設定。
         * @param seats 座位，依加入順序排列；第一個是房主，必須是真人。真人座位加入後立即準備。
         * @param seed 固定的對局種子與識別碼來源，同一個種子得到同樣的牌山與識別碼。
         * @return 已建好房間、尚未開局的測試桌。
         * @throws IllegalArgumentException 第一個座位不是真人。
         * @throws IllegalStateException 正式的房間用例拒絕建立房間或加入座位。
         */
        suspend fun create(
            extensions: List<MahjongExtension>,
            config: GameConfig,
            seats: List<ExtensionTestSeat>,
            seed: Int = 0,
        ): ExtensionTestTable {
            require(seats.firstOrNull() == ExtensionTestSeat.Human) { "The first seat is the host and must be human" }
            val ids = IdSequence(seed)
            val table = ExtensionTestTable(
                registries = extensionTestRegistries(extensions),
                ids = ids,
                matchSeed = matchSeedOf(seed),
                venueId = ids.next(),
                hostId = ids.next(),
            )
            table.seat(config, seats)
            return table
        }

        /**
         * 由整數種子產生固定的對局種子。
         *
         * @param seed 種子。
         * @return 對局種子。
         */
        private fun matchSeedOf(seed: Int): MatchSeed = MatchSeed.fromByteArray(
            bytes = ByteArray(MatchSeed.SIZE_BYTES) { index -> if (index < Int.SIZE_BYTES) (seed ushr (index * Byte.SIZE_BITS)).toByte() else 0 },
        )

        /**
         * 確認房間用例成功。
         *
         * @param outcome 用例結果。
         * @param step 失敗時訊息裡的步驟說明。
         */
        private fun checkSucceeded(outcome: Outcome<*, *>, step: String) {
            check(outcome is Outcome.Success) { "Failed to $step: $outcome" }
        }
    }
}

/**
 * 依建立順序產生固定的識別碼。
 *
 * @param seed 識別碼的前半段。
 */
private class IdSequence(seed: Int) : IdSource {
    /** 識別碼的前半段。 */
    private val high = ID_PREFIX or seed.toLong().and(SEED_MASK)

    /** 下一個識別碼的後半段。 */
    private var low = 0L

    override fun next(): Uuid = Uuid.fromLongs(high, ++low)

    private companion object {
        /** 前半段的固定開頭，讓測試識別碼一眼可認。 */
        const val ID_PREFIX = 0x7e57_0000_0000_0000L

        /** 種子佔用的位元。 */
        const val SEED_MASK = 0xFFFF_FFFFL
    }
}

/** 只在測試要求時前進的時間，供決策計時與歷史記錄共用。 */
private class VirtualClock {
    /** 從起點經過的時間。 */
    var elapsed: Duration = Duration.ZERO

    /** 決策計時使用的單調時鐘。 */
    val monotonic: MonotonicClock = object : MonotonicClock {
        override fun now(): Duration = elapsed
    }

    /** 歷史記錄時間戳使用的時鐘，從 Unix 紀元起算。 */
    val history: Clock = object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(0) + elapsed
    }
}

/**
 * 只保留成功與否，丟掉成功時的值。
 *
 * @receiver 用例結果。
 * @return 成功時為 [Unit]，失敗時保留原因。
 */
private fun <E : ApplicationError> Outcome<*, E>.withoutValue(): Outcome<Unit, E> = when (this) {
    is Outcome.Success -> Outcome.Success(Unit)
    is Outcome.Error -> this
}
