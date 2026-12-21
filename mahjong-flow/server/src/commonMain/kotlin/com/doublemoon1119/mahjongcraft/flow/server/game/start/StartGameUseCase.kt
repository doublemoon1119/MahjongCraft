package com.doublemoon1119.mahjongcraft.flow.server.game.start

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.OpeningWallStructure
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.random.RoundRandomnessSource
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkGameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.contractCall
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionWindows
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateBusyException
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.initializeRuleComponents
import com.doublemoon1119.mahjongcraft.logic.config.dealBatchSizes
import com.doublemoon1119.mahjongcraft.logic.module.internal.requireValidAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializationResult
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.platform.publicFaceUpWallTileIds
import kotlin.uuid.Uuid

/**
 * 開始遊戲的實例化用例。
 *
 * 把一個已準備完成的房間轉換為進行中的對局：
 *
 * - 驗證房間狀態、初始化桌況。
 * - 在 [AuthoritativeStateStore] 的單次交易內把識別碼從 Room 移到 Game，並在同一筆交易開啟規則的局前選擇視窗：
 *   新局一提交就帶著局前流程，自動推進不會在局前流程之前行動。
 * - 交易之前預備開局呈現，排入開局呈現後才釋放。
 * - 開局呈現（入座、牌牆、骰子、發牌）在交易採用時的釋放回呼中依序排入，仍持有場地寫入；一般的排入失敗只回報，
 *   不改變已提交的開局；不可隔離的錯誤在收尾後丟出，見 [deferringCommitFailures]。
 *
 * @property authoritativeStateStore Room 與 Game 共用的權威狀態儲存。
 * @property moduleRegistry 麻將規則模組註冊中心，用於依房間配置解析對應的規則模組。
 * @property handSortPreferenceStore 查詢玩家是否啟用自動整理手牌，見該類別 KDoc。
 * @property presentationPublisher 對局 in-process 呈現觸發器。
 * @property componentRegistry 正式開局與換局使用的組件建立及保留規格。
 * @property resolverRegistry 取得規則提供的局前選擇流程。
 * @property failurePolicy 判斷開局時規則或擴充的失敗能否轉成開局被規則拒絕。
 * @property roundRandomnessSource 第一局的亂數來源。
 * @property ids 規則選擇視窗識別碼的來源。
 */
class StartGameUseCase(
    private val authoritativeStateStore: AuthoritativeStateStore,
    private val moduleRegistry: MahjongModuleRegistry,
    private val handSortPreferenceStore: HandSortPreferenceStore,
    private val presentationPublisher: GamePresentationPublisher,
    private val componentRegistry: ComponentRegistry,
    private val resolverRegistry: RuleDecisionResolverRegistry,
    private val failurePolicy: ExtensionFailurePolicy,
    private val roundRandomnessSource: RoundRandomnessSource = RoundRandomnessSource.SEEDED,
    private val ids: IdSource = IdSource.RANDOM,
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
     * @param matchId 這一場的場次識別碼，開局呈現的預備與建立的對局都使用它。預設以亂數產生；呼叫端要在開局之前知道是哪一場時
     *   自己產生後傳入，例如開發工具。同一次載入內不可重用。
     * @param initialAutomaticControls 新的一場一開始就為真人玩家啟用的自動操作，例如開發工具要從第一個決策起自動打牌：
     *   - 與建立對局在同一筆交易寫入，開局被採用就代表這些控制已提交；
     *   - 每位玩家必須是房間裡的真人，控制識別碼必須屬於規則支援的清單，集合不可為空；
     *   - 非空時必須提供 [expectedRoom]，交易內以它確認成員。
     * @param onAdopted 開局被採用時，以對局與這一場的場次呼叫，例如登記這一場的推進。在仍持有場地寫入時、開局呈現排入之後同步呼叫
     *   （排入時丟出例外也呼叫），所以立即開始的推進看到的已是排入呈現的開局，也不會因呼叫端之後被取消而遺漏；開局被拒時不呼叫。
     * @return 開局結果，成功時包含對局 Uuid（等同 [roomId]），失敗時為 [RoomError]；開局時規則違反契約為
     *   [RoomError.StartRejectedByRule]，沒有開局。提交通知丟出的嚴重錯誤在座位與發牌呈現
     *   排入後才丟出，見 [deferringCommitFailures]。
     */
    suspend operator fun invoke(
        roomId: Uuid,
        operatorId: Uuid,
        expectedRoom: Room? = null,
        requireImmediateCommit: Boolean = false,
        preparedStart: PreparedGameStart? = null,
        matchSeed: MatchSeed? = null,
        seatOrder: List<Uuid>? = null,
        matchId: Uuid = Uuid.random(),
        initialAutomaticControls: Map<Uuid, Set<String>> = emptyMap(),
        onAdopted: (gameId: Uuid, matchId: Uuid) -> Unit = { _, _ -> },
    ): Outcome<Uuid, RoomError> = deferringCommitFailures {
        start(
            roomId = roomId,
            operatorId = operatorId,
            expectedRoom = expectedRoom,
            requireImmediateCommit = requireImmediateCommit,
            preparedStart = preparedStart,
            matchSeed = matchSeed,
            seatOrder = seatOrder,
            matchId = matchId,
            initialAutomaticControls = initialAutomaticControls,
            onAdopted = onAdopted,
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
     * @param matchId 這一場的場次識別碼。
     * @param initialAutomaticControls 一開始就啟用的自動操作。
     * @param onAdopted 開局被採用時呼叫。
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
        matchId: Uuid,
        initialAutomaticControls: Map<Uuid, Set<String>>,
        onAdopted: (gameId: Uuid, matchId: Uuid) -> Unit,
    ): Outcome<Uuid, RoomError> {
        // 新局一提交就可能被讀到；在提交之前預備呈現，開局呈現排入後才釋放，期間平台視這張牌桌為呈現忙碌。
        // 預備要標明這一場，所以場次 ID 在提交之前就決定；交易內建立的對局沿用它。
        val reservation = presentationPublisher.reserveOpening(roomId, matchId)
        try {
            return startReserved(
                roomId = roomId,
                matchId = matchId,
                operatorId = operatorId,
                expectedRoom = expectedRoom,
                requireImmediateCommit = requireImmediateCommit,
                preparedStart = preparedStart,
                matchSeed = matchSeed,
                seatOrder = seatOrder,
                initialAutomaticControls = initialAutomaticControls,
                onAdopted = onAdopted,
            )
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
     * @param initialAutomaticControls 一開始就啟用的自動操作。
     * @param onAdopted 開局被採用時呼叫。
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
        initialAutomaticControls: Map<Uuid, Set<String>>,
        onAdopted: (gameId: Uuid, matchId: Uuid) -> Unit,
    ): Outcome<Uuid, RoomError> {
        require(initialAutomaticControls.isEmpty() || expectedRoom != null) { "Initial automatic controls need the expected room" }
        require(preparedStart == null || matchSeed == null) { "A prepared start already decided its match seed" }
        require(preparedStart == null || seatOrder == null) { "A prepared start already decided its seat order" }
        // 1. 驗證房間狀態、初始化桌況、移除 Room、新增 Game 並開啟局前選擇視窗都在同一次 store 交易內完成。
        val outcome = try {
            authoritativeStateStore.writeVenueFor(roomId, immediate = requireImmediateCommit) { proof ->
                authoritativeStateStore.update(waitForLock = !requireImmediateCommit, held = proof) { state ->
                    // 在遊戲推進的守門下開局時，同樣要在准許遊戲推進時寫入。
                    checkGameplayAdmission()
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
                            // 手牌依提交當下的偏好整理：準備之後才改的偏好也生效。發牌順序與座位維持準備時的。
                            val organizedResult = organizeHands(prepared.initializationResult)
                            val organizedState = organizedResult.tableState
                            // 規則違反契約時例外離開交易，房間保持原狀。
                            val module = moduleRegistry.getModule(organizedState.config)
                            room.checkInitialAutomaticControls(initialAutomaticControls, module.getSupportedAutomaticControlIds())
                            val created = Game(
                                tableState = organizedState,
                                flowConfig = room.gameConfig.flowConfig,
                                matchId = matchId,
                                hostId = room.hostId,
                                roomPlayerIds = room.playerIds,
                                roomAdmission = room.admission,
                                aiPlayerStrategyKeys = room.aiPlayerStrategyKeys,
                                matchSeed = prepared.matchSeed,
                                // 存入複本：呼叫端之後改動自己的集合不影響已提交的對局。
                                enabledAutomaticControlIdsByPlayerId = initialAutomaticControls.mapValues { (_, ids) -> ids.toSet() },
                            )
                            val opened = RuleDecisionWindows.open(created, RuleDecisionTiming.ROUND_START, module, resolverRegistry, ids)
                            // 開局就公開的牌牆牌在交易內算好；查詢會呼叫擴充，失敗時開局被規則拒絕。
                            val publicFaceUpWallTileIds = if (organizedResult.initialPhysicalWallLayout == null) {
                                emptySet()
                            } else {
                                failurePolicy.contractCall(GameAbortReasonIds.RULE_EXECUTION_FAILED, { "Opening public wall tiles failed" }) {
                                    module.publicFaceUpWallTileIds(organizedState, componentRegistry).toSet()
                                }
                            }
                            val committed = CommittedStart(
                                start = prepared,
                                initializationResult = organizedResult,
                                openingGeneration = opened.game.openingGeneration,
                                publicFaceUpWallTileIds = publicFaceUpWallTileIds,
                            )
                            AuthoritativeStateUpdate(
                                state = state.copy(
                                    rooms = state.rooms - roomId,
                                    games = state.games + (roomId to opened.game),
                                ),
                                result = Outcome.Success(committed),
                                afterReleased = { _ ->
                                    {
                                        try {
                                            publishOpening(roomId, matchId, committed)
                                        } finally {
                                            onAdopted(roomId, matchId)
                                        }
                                    }
                                },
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
            }
        } catch (_: AuthoritativeStateBusyException) {
            return Outcome.Error(RoomError.RoomLayoutConflict(roomId))
        } catch (violation: RuleContractViolationException) {
            return Outcome.Error(RoomError.StartRejectedByRule(roomId, violation.reasonId))
        }

        if (outcome is Outcome.Error) return outcome
        return Outcome.Success(roomId)
    }

    /**
     * 依序排入開局呈現：入座、牌牆、骰子、發牌。在開局交易採用時的釋放回呼中執行，仍持有場地寫入，
     * 同場地之後的寫入排在整個開局呈現之後。
     *
     * @param roomId 開局的場地。
     * @param matchId 這一場的場次。
     * @param committed 交易內決定的開局資料。
     */
    private fun publishOpening(roomId: Uuid, matchId: Uuid, committed: CommittedStart) {
        val (startOutcome, initializationResult, openingGeneration, publicFaceUpWallTileIds) = committed
        val tableState = initializationResult.tableState

        // 先讓玩家入座，再建牌牆、擲骰、發牌。牌牆先建、骰子後擲——真實麻將
        // 是先砌好牌牆才擲骰決定開門位置，呈現層依賴這個固定呼叫順序，這裡不能對調。
        // 規則不砌實體牌牆時牌牆為 null，仍發布牌牆步驟，讓平台在入座之後清除既有的牌張呈現。
        presentationPublisher.publishGameStarted(roomId, matchId, openingGeneration, tableState.roundSerial, tableState.players.map { it.id })
        val wall = initializationResult.initialPhysicalWallLayout?.let { layout ->
            OpeningWallStructure(assemblyStructure = requireNotNull(initializationResult.wallStructure), layout = layout)
        }
        presentationPublisher.publishWallStructure(
            gameId = roomId,
            matchId = matchId,
            openingGeneration = openingGeneration,
            roundSerial = tableState.roundSerial,
            wall = wall,
            dealerSeatIndex = tableState.dealerIndex,
            reservedWallTileIds = if (wall == null) emptySet() else tableState.reservedWallTiles.map { tile -> tile.id }.toSet(),
            openingDiceCounts = tableState.openingDiceRolls.map { it.dice.values.size },
            revealedTileIds = publicFaceUpWallTileIds,
        )
        if (tableState.openingDiceRolls.isNotEmpty()) {
            presentationPublisher.publishOpeningRolls(
                gameId = roomId,
                matchId = matchId,
                openingGeneration = openingGeneration,
                roundSerial = tableState.roundSerial,
                rolls = tableState.openingDiceRolls,
            )
        }
        // tableState 的立牌已是整理後的最終牌序，與發牌順序 startOutcome.dealOrderHandTileIdsBySeatIndex 分開。
        presentationPublisher.publishInitialDeal(
            gameId = roomId,
            matchId = matchId,
            openingGeneration = openingGeneration,
            tableState = tableState,
            handTileIdsBySeatIndex = startOutcome.dealOrderHandTileIdsBySeatIndex,
            dealBatchSizes = tableState.config.dealBatchSizes(),
            openingDiceCounts = tableState.openingDiceRolls.map { it.dice.values.size },
        )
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
        // 發牌順序（哪張牌在哪一批發出），只提供給呈現使用，不是實際寫回權威狀態的手牌順序。
        // 實際寫回的是提交時依偏好整理過的桌況（見 organizeHands）。
        val dealOrderHandTileIdsBySeatIndex = dealtState.players.withIndex().associate { (seatIndex, player) ->
            seatIndex to player.hand.tiles.map { tile -> tile.id }
        }
        return PreparedGameStart(
            room = room,
            initializationResult = initializationResult,
            dealOrderHandTileIdsBySeatIndex = dealOrderHandTileIdsBySeatIndex,
            matchSeed = matchSeed,
        )
    }

    /**
     * 依玩家目前的偏好整理開局手牌。只在持有場地寫入的開局交易內呼叫，讓同桌較早的偏好更新已生效、較晚的還沒生效。
     *
     * - 寫回權威狀態的是整理後的手牌，讓後續所有讀取 Hand.tiles 的地方（例如摸牌後的重新呈現）自然維持排序，
     *   不需要每個呼叫點各自重新整理一次，見 HandSortPreferenceStore KDoc。
     * - 沒有啟用自動整理的玩家維持發牌順序。
     *
     * @param dealt 發牌後、整理之前的開局桌況。
     * @return 手牌依偏好整理後的開局桌況。
     */
    private fun organizeHands(dealt: GameInitializationResult): GameInitializationResult {
        if (dealt.tableState.players.none { handSortPreferenceStore.isEnabled(it.id) }) return dealt
        val tileOrder = moduleRegistry.getModule(dealt.tableState.config).tileOrder
        val organizedPlayers = dealt.tableState.players.map { player ->
            if (handSortPreferenceStore.isEnabled(player.id)) player.copy(hand = player.hand.organize(tileOrder)) else player
        }
        return dealt.copy(tableState = dealt.tableState.copy(players = organizedPlayers))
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

    /**
     * 確認開局一開始就啟用的自動操作屬於這個房間的真人，而且都是規則支援的控制。
     *
     * @param controls 各玩家一開始就啟用的控制。
     * @param supported 規則支援的控制識別碼。
     * @throws IllegalArgumentException 玩家不是房間裡的真人、集合為空，或有不支援的控制。
     */
    private fun Room.checkInitialAutomaticControls(controls: Map<Uuid, Set<String>>, supported: Set<String>) {
        if (controls.isEmpty()) return
        requireValidAutomaticControlIds(supported)
        controls.forEach { (playerId, controlIds) ->
            require(playerId in playerIds && !isAi(playerId)) { "Initial automatic controls need a human member of the room: $playerId" }
            require(controlIds.isNotEmpty() && controlIds.all { it in supported }) { "Unsupported initial automatic controls for $playerId: $controlIds" }
        }
    }

    /**
     * 開局交易提交的結果。
     *
     * @property start 提交的開局資料，提供發牌順序。
     * @property initializationResult 依提交當下理牌偏好整理後的開局結果，即對局採用的桌況。
     * @property openingGeneration 提交的對局的開局世代。
     * @property publicFaceUpWallTileIds 牌牆建立當下就公開且正面朝上的牌。沒有實體牌牆時為空集合。
     */
    private data class CommittedStart(
        val start: PreparedGameStart,
        val initializationResult: GameInitializationResult,
        val openingGeneration: Long,
        val publicFaceUpWallTileIds: Set<Uuid>,
    )
}
