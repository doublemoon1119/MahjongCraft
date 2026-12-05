package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GameEventPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.random.RoundRandomnessSource
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.service.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateBusyException
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.component.internal.initializeRuleComponents
import com.doublemoon1119.mahjongcraft.logic.config.dealBatchSizes
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.internal.GameInitializer
import com.doublemoon1119.mahjongcraft.logic.tile.component.internal.publicFaceUpWallTileIds
import kotlin.uuid.Uuid

/**
 * 開始遊戲的實例化用例。
 *
 * 把一個已準備完成的房間轉換為進行中的對局：
 *
 * - 驗證房間狀態、初始化桌況。
 * - 在 [AuthoritativeStateStore] 的單次交易內把識別碼從 Room 移到 Game，並在同一筆交易開啟規則的局前選擇視窗：
 *   新局一提交就帶著局前流程，自動推進不會在局前流程之前行動。
 * - 交易之前預備開局呈現，同步快照、廣播開局事件並排入開局呈現後才釋放。
 *
 * @property authoritativeStateStore Room 與 Game 共用的權威狀態儲存。
 * @property moduleRegistry 麻將規則模組註冊中心，用於依房間配置解析對應的規則模組。
 * @property snapshotSynchronizer 對局快照同步服務。
 * @property handSortPreferenceStore 查詢玩家是否啟用自動整理手牌，見該類別 KDoc。
 * @property eventPublisher 對局通知服務。
 * @property presentationPublisher 對局 in-process 呈現觸發器。
 * @property componentRegistry 正式開局與換局使用的組件建立及保留規格。
 * @property resolverRegistry 取得規則提供的局前選擇流程。
 * @property roundRandomnessSource 第一局的亂數來源。
 */
class StartGameUseCase(
    private val authoritativeStateStore: AuthoritativeStateStore,
    private val moduleRegistry: MahjongModuleRegistry,
    private val snapshotSynchronizer: GameSnapshotSynchronizer,
    private val handSortPreferenceStore: HandSortPreferenceStore,
    private val eventPublisher: GameEventPublisher,
    private val presentationPublisher: GamePresentationPublisher,
    private val componentRegistry: ComponentRegistry,
    private val resolverRegistry: RuleDecisionResolverRegistry,
    private val roundRandomnessSource: RoundRandomnessSource = RoundRandomnessSource.SEEDED,
) {
    /**
     * 執行開始遊戲邏輯。
     *
     * @param roomId 欲開始的房間 Uuid（開局後將同時作為對局的 Uuid）。
     * @param operatorId 發起開局請求的玩家 Uuid，須為房主。
     * @param expectedRoom 接入端預檢的房間。有提供時，拒絕預檢後的任何房間變更。
     * @param requireImmediateCommit 有外部預檢時只允許立即取得交易鎖，忙碌則拒絕本次開局。
     * @param preparedStart 預先建立的正式排位。只可用在原本的房間，提交時再次確認房間未變。
     * @param matchSeed 指定這場對局的種子，供重現對局使用：
     *   - null 時以安全亂數產生。
     *   - 有 [preparedStart] 時種子已決定，不可再指定。
     * @param seatOrder 指定開場的座位順序，例如除錯時固定某位玩家的座位：
     *   - null 時依種子隨機排座。
     *   - 必須剛好包含房間的每位玩家各一次，否則拒絕開局。
     *   - 有 [preparedStart] 時座位已決定，不可再指定。
     * @return 開局結果，成功時包含對局 Uuid（等同 [roomId]），失敗時為 [RoomError]；開局時規則違反契約為
     *   [RoomError.StartRejectedByRule]，沒有開局。提交通知丟出的嚴重錯誤在快照同步、
     *   開局事件與發牌呈現完成後才丟出，見 [deferringCommitFailures]。
     */
    suspend operator fun invoke(
        roomId: Uuid,
        operatorId: Uuid,
        expectedRoom: Room? = null,
        requireImmediateCommit: Boolean = false,
        preparedStart: PreparedGameStart? = null,
        matchSeed: MatchSeed? = null,
        seatOrder: List<Uuid>? = null,
    ): Outcome<Uuid, RoomError> = deferringCommitFailures {
        start(
            roomId = roomId,
            operatorId = operatorId,
            expectedRoom = expectedRoom,
            requireImmediateCommit = requireImmediateCommit,
            preparedStart = preparedStart,
            matchSeed = matchSeed,
            seatOrder = seatOrder,
        )
    }

    /**
     * 提交開局並完成開局後的同步、事件與呈現。參數與結果見 [invoke]。
     *
     * @param roomId 欲開始的房間 Uuid。
     * @param operatorId 發起開局請求的玩家 Uuid。
     * @param expectedRoom 接入端預檢的房間。
     * @param requireImmediateCommit 是否只允許立即取得交易鎖。
     * @param preparedStart 預先建立的正式排位。
     * @param matchSeed 指定這場對局的種子。
     * @param seatOrder 指定開場的座位順序。
     * @return 開局結果。
     */
    private suspend fun start(
        roomId: Uuid,
        operatorId: Uuid,
        expectedRoom: Room?,
        requireImmediateCommit: Boolean,
        preparedStart: PreparedGameStart?,
        matchSeed: MatchSeed?,
        seatOrder: List<Uuid>?,
    ): Outcome<Uuid, RoomError> {
        // 新局一提交就可能被讀到；在提交之前預備呈現，開局呈現排入後才釋放，期間平台視這張牌桌為呈現忙碌。
        // 預備要標明這一場，所以先決定場次 ID；同一次載入內場次 ID 不重用，交易內建立的對局沿用它。
        val matchId = Uuid.random()
        val reservation = presentationPublisher.reserveOpening(roomId, matchId)
        try {
            return startReserved(roomId, matchId, operatorId, expectedRoom, requireImmediateCommit, preparedStart, matchSeed, seatOrder)
        } finally {
            reservation.release()
        }
    }

    /**
     * 已預備開局呈現時提交開局並完成同步、事件與呈現。參數與結果見 [invoke]。
     *
     * @param roomId 欲開始的房間 Uuid。
     * @param matchId 預備時決定的場次 ID，交易內建立的對局使用它。
     * @param operatorId 發起開局請求的玩家 Uuid。
     * @param expectedRoom 接入端預檢的房間。
     * @param requireImmediateCommit 是否只允許立即取得交易鎖。
     * @param preparedStart 預先建立的正式排位。
     * @param matchSeed 指定這場對局的種子。
     * @param seatOrder 指定開場的座位順序。
     * @return 開局結果。
     */
    private suspend fun startReserved(
        roomId: Uuid,
        matchId: Uuid,
        operatorId: Uuid,
        expectedRoom: Room?,
        requireImmediateCommit: Boolean,
        preparedStart: PreparedGameStart?,
        matchSeed: MatchSeed?,
        seatOrder: List<Uuid>?,
    ): Outcome<Uuid, RoomError> {
        require(preparedStart == null || matchSeed == null) { "A prepared start already decided its match seed" }
        require(preparedStart == null || seatOrder == null) { "A prepared start already decided its seat order" }
        // 1. 驗證房間狀態、初始化桌況、移除 Room、新增 Game 並開啟局前選擇視窗都在同一次 store 交易內完成。
        val outcome = try {
            authoritativeStateStore.update(waitForLock = !requireImmediateCommit) { state ->
                val room = state.rooms[roomId]
                when {
                    room == null -> AuthoritativeStateUpdate(state, Outcome.Error(RoomError.RoomNotFound(roomId)))
                    expectedRoom != null && room != expectedRoom -> AuthoritativeStateUpdate(state, Outcome.Error(RoomError.RoomLayoutConflict(roomId)))
                    preparedStart != null && preparedStart.room != room -> AuthoritativeStateUpdate(state, Outcome.Error(RoomError.RoomLayoutConflict(roomId)))
                    room.hostId != operatorId -> AuthoritativeStateUpdate(state, Outcome.Error(RoomError.NotHost(operatorId)))
                    !room.isPlayerCountValid -> AuthoritativeStateUpdate(state, Outcome.Error(RoomError.RoomPlayerCountInvalid(roomId)))
                    !room.canStart -> AuthoritativeStateUpdate(state, Outcome.Error(RoomError.RoomNotReadyToStart(roomId)))
                    !room.accepts(seatOrder) -> AuthoritativeStateUpdate(state, Outcome.Error(RoomError.RoomLayoutConflict(roomId)))
                    else -> {
                        val prepared = preparedStart ?: initialize(room, matchSeed ?: MatchSeed.generate(), seatOrder)
                        val organizedResult = prepared.initializationResult
                        val organizedState = organizedResult.tableState
                        val created = Game(
                            tableState = organizedState,
                            flowConfig = room.gameConfig.flowConfig,
                            matchId = matchId,
                            hostId = room.hostId,
                            roomPlayerIds = room.playerIds,
                            roomAdmission = room.admission,
                            aiPlayerStrategyKeys = room.aiPlayerStrategyKeys,
                            matchSeed = prepared.matchSeed,
                        )
                        // 規則違反契約時例外離開交易，房間保持原狀。
                        val opened = RuleDecisionWindows.open(created, RuleDecisionTiming.ROUND_START, moduleRegistry.getModule(organizedState.config), resolverRegistry)
                        AuthoritativeStateUpdate(
                            state = state.copy(
                                rooms = state.rooms - roomId,
                                games = state.games + (roomId to opened.game),
                            ),
                            result = Outcome.Success(prepared),
                            historyDraftsByVenueId = mapOf(
                                pair = roomId to listOf(
                                    element = HistoryEventDraft(
                                        actorPlayerId = null,
                                        fact = HistoryFact.MatchStarted(organizedState, room.gameConfig.flowConfig, room.aiPlayerStrategyKeys),
                                    ),
                                ) + organizedState.openingDiceRolls.map { roll ->
                                    HistoryEventDraft(roll.playerId, HistoryFact.DiceRolled(roll))
                                } + opened.historyDrafts,
                            ),
                        )
                    }
                }
            }
        } catch (_: AuthoritativeStateBusyException) {
            return Outcome.Error(RoomError.RoomLayoutConflict(roomId))
        } catch (violation: RuleContractViolationException) {
            return Outcome.Error(RoomError.StartRejectedByRule(roomId, violation.reasonId))
        }

        if (outcome is Outcome.Error) return outcome
        val startOutcome = (outcome as Outcome.Success).value
        val initializationResult = startOutcome.initializationResult
        val tableState = initializationResult.tableState

        // 2. 為每位玩家同步一份對局快照
        tableState.players.forEach { player ->
            snapshotSynchronizer.sync(roomId, player.id)
        }

        // 3. 廣播「對局已開始」事件
        val seatedPlayerIds = tableState.players.map { it.id }
        eventPublisher.publishToAllObservers(roomId, seatedPlayerIds, operatorId, GameAction.GameStarted)

        // 4. 觸發平台呈現層：規則不支援開門流程時皆為 null，直接跳過。牌牆先建、骰子後擲——真實麻將
        // 是先砌好牌牆才擲骰決定開門位置，呈現層依賴這個固定呼叫順序（先牌牆、後擲骰），這裡不能對調。
        val dealerSeatIndex = tableState.dealerIndex
        initializationResult.initialPhysicalWallLayout?.let { layout ->
            val reservedWallTileIds = tableState.reservedWallTiles.map { tile -> tile.id }.toSet()
            val openingDiceCounts = tableState.openingDiceRolls.map { it.dice.values.size }
            val revealedTileIds = moduleRegistry.getModule(tableState.config).publicFaceUpWallTileIds(tableState, componentRegistry)
            presentationPublisher.publishWallStructure(
                gameId = roomId,
                matchId = matchId,
                assemblyStructure = requireNotNull(initializationResult.wallStructure),
                layout = layout,
                dealerSeatIndex = dealerSeatIndex,
                reservedWallTileIds = reservedWallTileIds,
                openingDiceCounts = openingDiceCounts,
                revealedTileIds = revealedTileIds,
            )
        }
        if (tableState.openingDiceRolls.isNotEmpty()) {
            presentationPublisher.publishOpeningRolls(
                gameId = roomId,
                matchId = matchId,
                rolls = tableState.openingDiceRolls,
            )
            tableState.openingDiceRolls.forEach { roll ->
                eventPublisher.publishToAllObservers(roomId, seatedPlayerIds, roll.playerId, GameAction.DiceRolled(roll))
            }
        }
        // tableState 的立牌已是整理後的最終牌序，與發牌順序 startOutcome.dealOrderHandTileIdsBySeatIndex 分開。
        presentationPublisher.publishInitialDeal(
            gameId = roomId,
            matchId = matchId,
            tableState = tableState,
            handTileIdsBySeatIndex = startOutcome.dealOrderHandTileIdsBySeatIndex,
            dealBatchSizes = tableState.config.dealBatchSizes(),
            openingDiceCounts = tableState.openingDiceRolls.map { it.dice.values.size },
        )
        presentationPublisher.publishGameStarted(roomId, matchId, tableState.players.map { it.id })

        return Outcome.Success(roomId)
    }

    /**
     * 先計算正式排位與初始桌況，不寫入狀態或發布通知。
     *
     * @param room 經權限與準備狀態檢查的房間。
     * @param matchSeed 這場對局的種子。開場使用第 0 局的亂數。
     * @param seatOrder 已確認符合房間成員的指定座位順序。null 時依種子隨機排座。
     * @return 可供接入端安排入座後提交的同一份開局資料。
     */
    private fun initialize(
        room: Room,
        matchSeed: MatchSeed,
        seatOrder: List<Uuid>?,
    ): PreparedGameStart {
        val module = moduleRegistry.getModule(room.gameConfig.ruleConfig)
        val randomness = roundRandomnessSource.roundRandomness(matchSeed, roundOrdinal = 0)
        val initializationResult = GameInitializer.initialize(
            id = room.id,
            playerIds = room.playerIds,
            module = module,
            randomness = randomness,
            seatOrder = seatOrder,
        ).initializeRuleComponents(
            ruleModuleId = module.id,
            registry = componentRegistry,
            random = randomness.components,
        )
        val dealtState = initializationResult.tableState
        // 發牌順序（哪張牌在哪一批發出），只提供給呈現使用，不是實際寫回權威狀態
        // 的手牌順序——實際寫回的是下面整理過的 organizedState，讓後續所有讀取 Hand.tiles
        // 的地方（例如摸牌後的重新呈現）自然維持排序，不需要每個呼叫點各自重新整理一次，
        // 見 HandSortPreferenceStore KDoc。
        val dealOrderHandTileIdsBySeatIndex = dealtState.players.withIndex().associate { (seatIndex, player) ->
            seatIndex to player.hand.tiles.map { tile -> tile.id }
        }
        val organizedPlayers = dealtState.players.map { player ->
            if (handSortPreferenceStore.isEnabled(player.id)) {
                player.copy(hand = player.hand.organize(module.tileOrder))
            } else {
                player
            }
        }
        val organizedState = dealtState.copy(players = organizedPlayers)
        val organizedResult = initializationResult.copy(tableState = organizedState)
        return PreparedGameStart(
            room = room,
            initializationResult = organizedResult,
            dealOrderHandTileIdsBySeatIndex = dealOrderHandTileIdsBySeatIndex,
            matchSeed = matchSeed,
        )
    }

    /**
     * 預先驗證房主與房間條件，再產生本次正式排位。不提交，也不發布任何副作用。
     *
     * @param room 目前預檢的完整房間。
     * @param operatorId 提出開局的操作者。
     * @param matchSeed 這場對局的種子，預設以安全亂數產生。
     * @param seatOrder 指定開場的座位順序，null 時依種子隨機排座。不符合房間成員時拒絕開局。
     * @return 已驗證的預備開局資料，或既有房間拒絕原因。
     */
    fun prepare(
        room: Room,
        operatorId: Uuid,
        matchSeed: MatchSeed = MatchSeed.generate(),
        seatOrder: List<Uuid>? = null,
    ): Outcome<PreparedGameStart, RoomError> = when {
        room.hostId != operatorId -> Outcome.Error(RoomError.NotHost(operatorId))
        !room.isPlayerCountValid -> Outcome.Error(RoomError.RoomPlayerCountInvalid(room.id))
        !room.canStart -> Outcome.Error(RoomError.RoomNotReadyToStart(room.id))
        !room.accepts(seatOrder) -> Outcome.Error(RoomError.RoomLayoutConflict(room.id))
        else -> Outcome.Success(initialize(room, matchSeed, seatOrder))
    }

    /**
     * 指定的座位順序是否剛好包含房間的每位玩家各一次。
     *
     * @param seatOrder 指定的座位順序。null 表示隨機排座，一律接受。
     * @return 可以用來開局時為 true。
     */
    private fun Room.accepts(seatOrder: List<Uuid>?): Boolean = seatOrder == null || (seatOrder.size == playerIds.size && seatOrder.toSet() == playerIds.toSet())
}
