package com.doublemoon1119.mahjongcraft.format.persistence.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ConcludedWinBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.InterruptedDecisionBase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResultPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MeldPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundPlayerActivity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionWinOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementWinnerPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WonTileMove
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceEnvelopeDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.game.InterruptedDecisionBasePersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.game.PendingGameTransitionPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceDto
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** 驗證 Room 與 Game 同批保存的伺服器權威狀態。 */
class AuthoritativeStatePersistenceDtoTest {

    /** 內建規則配置的 persistence registry。 */
    private val ruleConfigRegistry = bundledPersistenceRegistries().ruleConfigs

    /** 內建牌河的 persistence registry。 */
    private val discardPileRegistry = bundledPersistenceRegistries().discardPiles

    /** 內建流局原因的 persistence registry。 */
    private val exhaustiveDrawReasonRegistry = bundledPersistenceRegistries().exhaustiveDrawReasons

    /** 內建擴充動作的 persistence registry。 */
    private val extensionGameActionRegistry = bundledPersistenceRegistries().extensionGameActions

    /** 驗證多個 Room 與 Game 能在同一 envelope 中完整編解碼。 */
    @Test
    fun `mixed rooms and games round-trip in one envelope`() {
        val rooms = listOf(createRoom(), createRoom())
        val games = listOf(createGame(), createGame())
        val expected = createState(rooms, games)

        val envelope = expected.toEnvelope()
        val encoded = persistenceJson.encodeToString(PersistenceEnvelopeDto.serializer(), envelope)
        val decodedEnvelope = persistenceJson.decodeFromString(
            deserializer = PersistenceEnvelopeDto.serializer(),
            string = encoded,
        )
        val restored = decodedEnvelope.decodeCurrentAuthoritativeState()

        assertEquals(expected, restored)
        assertEquals(rooms.associateBy(Room::id), restored.toRooms(ruleConfigRegistry))
        assertEquals(games.map(TableState::id).toSet(), restored.toGames().keys)
    }

    /** 驗證 Room 轉成 Game 後，相同場地 ID 只存在於 Game 集合。 */
    @Test
    fun `room to game transition leaves only game state`() {
        val venueId = Uuid.random()
        val state = createState(emptyList(), listOf(createGame(venueId)))

        assertTrue(state.rooms.isEmpty())
        assertEquals(setOf(venueId.toString()), state.games.keys)
    }

    /** 驗證輸入集合中的重複 Room ID 不會被 map 轉換靜默覆蓋。 */
    @Test
    fun `duplicate room IDs are rejected before indexing`() {
        val room = createRoom()

        assertFailsWith<IllegalArgumentException> { createState(listOf(room, room.copy()), emptyList()) }
    }

    /** 驗證輸入集合中的重複 Game ID 不會被 map 轉換靜默覆蓋。 */
    @Test
    fun `duplicate game IDs are rejected before indexing`() {
        val game = createGame()

        assertFailsWith<IllegalArgumentException> { createState(emptyList(), listOf(game, game.copy())) }
    }

    /** 驗證索引 key 與 Room DTO 內部 ID 不一致時拒絕資料。 */
    @Test
    fun `mismatched room index is rejected`() {
        val roomDto = createState(listOf(createRoom()), emptyList()).rooms.values.single()

        assertFailsWith<IllegalArgumentException> {
            AuthoritativeStatePersistenceDto(
                rooms = mapOf(Uuid.random().toString() to roomDto),
                games = emptyMap(),
                gameFlowConfigs = emptyMap(),
                gameRuntimeStates = emptyMap(),
                historyRecordingState = HistoryRecordingPersistenceDto.EMPTY,
            )
        }
    }

    /** 驗證索引 key 與 Game DTO 內部 ID 不一致時拒絕資料。 */
    @Test
    fun `mismatched game index is rejected`() {
        val state = createState(emptyList(), listOf(createGame()))
        val gameDto = state.games.values.single()

        assertFailsWith<IllegalArgumentException> {
            AuthoritativeStatePersistenceDto(
                rooms = emptyMap(),
                games = mapOf(Uuid.random().toString() to gameDto),
                gameFlowConfigs = state.gameFlowConfigs,
                gameRuntimeStates = state.gameRuntimeStates,
                historyRecordingState = HistoryRecordingPersistenceDto.EMPTY,
            )
        }
    }

    /** 驗證相同場地 ID 不可同時存在於 Room 與 Game。 */
    @Test
    fun `same venue ID cannot be both room and game`() {
        val venueId = Uuid.random()
        val roomDto = createState(listOf(createRoom(venueId)), emptyList()).rooms.getValue(venueId.toString())
        val gameState = createState(emptyList(), listOf(createGame(venueId)))
        val gameDto = gameState.games.getValue(venueId.toString())

        assertFailsWith<IllegalArgumentException> {
            AuthoritativeStatePersistenceDto(
                rooms = mapOf(venueId.toString() to roomDto),
                games = mapOf(venueId.toString() to gameDto),
                gameFlowConfigs = gameState.gameFlowConfigs,
                gameRuntimeStates = gameState.gameRuntimeStates,
                historyRecordingState = HistoryRecordingPersistenceDto.EMPTY,
            )
        }
    }

    /** 驗證每個 Game 都必須具有對應的 runtime 狀態。 */
    @Test
    fun `missing game runtime state is rejected`() {
        val state = createState(emptyList(), listOf(createGame()))

        assertFailsWith<IllegalArgumentException> { state.copy(gameRuntimeStates = emptyMap()) }
    }

    /** 驗證 runtime 狀態中的玩家索引必須與 Game 玩家完全一致。 */
    @Test
    fun `mismatched runtime player IDs are rejected`() {
        val state = createState(emptyList(), listOf(createGame()))
        val gameId = state.games.keys.single()
        val invalidRuntimeState = state.gameRuntimeStates.getValue(gameId).copy(
            remainingReserveByPlayerId = mapOf(Uuid.random().toString() to 1.milliseconds),
        )

        assertFailsWith<IllegalArgumentException> {
            state.copy(gameRuntimeStates = mapOf(gameId to invalidRuntimeState))
        }
    }

    /** 驗證 persistence runtime 狀態不接受負數的剩餘保留思考時間。 */
    @Test
    fun `negative persisted reserve time is rejected`() {
        val state = createState(emptyList(), listOf(createGame()))
        val gameId = state.games.keys.single()
        val playerId = state.games.getValue(gameId).players.single().id
        val invalidRuntimeState = state.gameRuntimeStates.getValue(gameId).copy(
            remainingReserveByPlayerId = mapOf(playerId to (-1).milliseconds),
        )

        assertFailsWith<IllegalArgumentException> {
            state.copy(gameRuntimeStates = mapOf(gameId to invalidRuntimeState))
        }
    }

    /** 驗證強制自動操作狀態會隨權威遊戲保存及恢復。 */
    @Test
    fun `forced auto play players round-trip`() {
        val tableState = createGame()
        val playerId = tableState.players.single().id
        val game = Game(
            tableState = tableState,
            flowConfig = GameFlowConfig(),
            forcedAutoPlayPlayerIds = setOf(playerId),
        )
        val state = createAuthoritativeStatePersistenceDto(
            rooms = emptyList(),
            games = listOf(game),
            registries = bundledPersistenceRegistries(),
            historyRecordingState = HistoryRecordingState(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )

        val restored = state.toGames(
            ruleConfigRegistry = ruleConfigRegistry,
            discardPileRegistry = discardPileRegistry,
            exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
            extensionGameActionRegistry = extensionGameActionRegistry,
            componentRegistry = bundledPersistenceRegistries().components,
            componentViewRegistry = bundledPersistenceRegistries().componentViews,
        ).getValue(game.id)

        assertEquals(setOf(playerId), restored.forcedAutoPlayPlayerIds)
    }

    /** 驗證 AI 操控的玩家與其策略 key 會隨權威遊戲保存及恢復。 */
    @Test
    fun `ai player strategy keys round-trip`() {
        val tableState = createGame()
        val playerId = tableState.players.single().id
        val game = Game(
            tableState = tableState,
            flowConfig = GameFlowConfig(),
            aiPlayerStrategyKeys = mapOf(playerId to "example:strategy"),
        )
        val state = createAuthoritativeStatePersistenceDto(
            rooms = emptyList(),
            games = listOf(game),
            registries = bundledPersistenceRegistries(),
            historyRecordingState = HistoryRecordingState(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )

        val restored = state.toGames(
            ruleConfigRegistry = ruleConfigRegistry,
            discardPileRegistry = discardPileRegistry,
            exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
            extensionGameActionRegistry = extensionGameActionRegistry,
            componentRegistry = bundledPersistenceRegistries().components,
            componentViewRegistry = bundledPersistenceRegistries().componentViews,
        ).getValue(game.id)

        assertEquals(mapOf(playerId to "example:strategy"), restored.aiPlayerStrategyKeys)
    }

    /** 驗證對局種子會隨權威遊戲保存及恢復，伺服器重開後接著打仍使用同一串亂數。 */
    @Test
    fun `match seed round-trips`() {
        val seed = MatchSeed.fromByteArray(ByteArray(MatchSeed.SIZE_BYTES) { (it * 3).toByte() })
        val game = Game(tableState = createGame(), flowConfig = GameFlowConfig(), matchSeed = seed)
        val state = createAuthoritativeStatePersistenceDto(
            rooms = emptyList(),
            games = listOf(game),
            registries = bundledPersistenceRegistries(),
            historyRecordingState = HistoryRecordingState(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )

        val restored = state.toGames(
            ruleConfigRegistry = ruleConfigRegistry,
            discardPileRegistry = discardPileRegistry,
            exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
            extensionGameActionRegistry = extensionGameActionRegistry,
            componentRegistry = bundledPersistenceRegistries().components,
            componentViewRegistry = bundledPersistenceRegistries().componentViews,
        ).getValue(game.id)

        assertEquals(seed, restored.matchSeed)
    }

    /** 驗證終局結果會隨權威遊戲保存及恢復，名次、分數與 AI 標記都不變。 */
    @Test
    fun `match result round-trips`() {
        val table = createGame()
        val game = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = MatchSeed.fromByteArray(ByteArray(MatchSeed.SIZE_BYTES)))
        val result = MatchResult(
            matchId = game.matchId,
            players = table.players.mapIndexed { index, player ->
                MatchResultPlayer(playerId = player.id, isAi = index % 2 == 1, finalScore = 1000 * (4 - index) - 500, rank = index + 1)
            },
        )
        val ended = game.copy(isMatchOver = true, matchResult = result)

        assertEquals(result, restore(ended).matchResult)
    }

    /** 驗證留到本局結束才列出的胡牌結算，以及尚待判定本局要不要繼續的結算，會隨權威遊戲保存及恢復，順序與每個欄位都不變。 */
    @Test
    fun `deferred win settlements round-trip`() {
        val table = createGame()
        val player = table.players.single()
        val tileIds = List(4) { Uuid.random() }
        val settlement = WinSettlementPresentationRequest(
            outcomeId = "test:outcome",
            ruleModuleId = "test:rule",
            isTsumo = false,
            winners = listOf(
                element = WinSettlementWinnerPresentation(
                    playerId = player.id,
                    seatIndex = 0,
                    responsiblePlayerId = Uuid.random(),
                    totalScore = 8,
                    standingTileIds = tileIds.take(1),
                    melds = listOf(
                        element = MeldPresentation(
                            type = MeldType.ClosedKan,
                            tileIds = tileIds.drop(1),
                            calledTileId = tileIds[1],
                            sourceDirection = RelativeDirection.Across,
                            allTilesFaceDown = false,
                            faceDownTileIds = setOf(tileIds[2]),
                        ),
                    ),
                    winningTileId = tileIds.first(),
                    detailFields = listOf(
                        element = WinSettlementDetailField(
                            id = "test:entries",
                            value = WinSettlementDetailValue.Entries(
                                entries = listOf(
                                    element = WinSettlementDetailEntry(
                                        id = "test:entry",
                                        quantity = WinSettlementQuantity(unitId = "test:fan", amount = 2),
                                        appliesToSomePayersOnly = true,
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            ranking = ScoreRankingPresentation(
                players = listOf(
                    element = ScoreRankingPlayer(
                        playerId = player.id,
                        seatIndex = 0,
                        isAi = true,
                        previousScore = 100,
                        currentScore = 108,
                        previousRank = 1,
                        currentRank = 1,
                    ),
                ),
            ),
            paymentReasonsByPlayerId = mapOf(player.id to listOf(SettlementPaymentReason("test:win", 10), SettlementPaymentReason("test:reason", -2))),
        )
        val brief = settlement.copy(outcomeId = "test:brief", includesWinnerDetails = false, detailsUnavailable = true)
        val game = Game(tableState = table, flowConfig = GameFlowConfig(), deferredWinSettlements = listOf(settlement, brief), concludedWinSettlement = settlement)

        val restored = restore(game)
        assertEquals(listOf(settlement, brief), restored.deferredWinSettlements)
        assertEquals(settlement, restored.concludedWinSettlement)
    }

    /** 驗證本局自動操作控制會隨權威遊戲保存及恢復。 */
    @Test
    fun `round automatic controls round-trip`() {
        val tableState = createGame()
        val playerId = tableState.players.single().id
        val game = Game(
            tableState = tableState,
            flowConfig = GameFlowConfig(),
            enabledAutomaticControlIdsByPlayerId = mapOf(playerId to setOf("example:auto_action")),
            automaticControlRevision = 12L,
        )
        val state = createAuthoritativeStatePersistenceDto(
            rooms = emptyList(),
            games = listOf(game),
            registries = bundledPersistenceRegistries(),
            historyRecordingState = HistoryRecordingState(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )

        val restored = state.toGames(
            ruleConfigRegistry = ruleConfigRegistry,
            discardPileRegistry = discardPileRegistry,
            exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
            extensionGameActionRegistry = extensionGameActionRegistry,
            componentRegistry = bundledPersistenceRegistries().components,
            componentViewRegistry = bundledPersistenceRegistries().componentViews,
        ).getValue(game.id)

        assertEquals(
            expected = mapOf(playerId to setOf("example:auto_action")),
            actual = restored.enabledAutomaticControlIdsByPlayerId,
        )
        assertEquals(12L, restored.automaticControlRevision)
    }

    /** 驗證本局玩家活動、無人操作局數與離線暫停時間會隨權威遊戲保存及恢復。 */
    @Test
    fun `absence tracking round-trips`() {
        val tableState = createGame()
        val playerId = tableState.players.single().id
        val game = Game(
            tableState = tableState,
            flowConfig = GameFlowConfig(),
            roundActivity = RoundPlayerActivity(activePlayerIds = setOf(playerId), timedOutPlayerIds = setOf(playerId)),
            inactiveRoundStreak = 3,
            offlinePauseElapsed = 4_250.milliseconds,
        )
        val state = createAuthoritativeStatePersistenceDto(
            rooms = emptyList(),
            games = listOf(game),
            registries = bundledPersistenceRegistries(),
            historyRecordingState = HistoryRecordingState(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )

        val restored = state.toGames(
            ruleConfigRegistry = ruleConfigRegistry,
            discardPileRegistry = discardPileRegistry,
            exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
            extensionGameActionRegistry = extensionGameActionRegistry,
            componentRegistry = bundledPersistenceRegistries().components,
            componentViewRegistry = bundledPersistenceRegistries().componentViews,
        ).getValue(game.id)

        assertEquals(game.roundActivity, restored.roundActivity)
        assertEquals(3, restored.inactiveRoundStreak)
        assertEquals(4_250.milliseconds, restored.offlinePauseElapsed)
    }

    /** 驗證開局世代與決策修訂隨權威遊戲保存及恢復，每一種待轉移（包括沒有待轉移）都保留原樣。 */
    @Test
    fun `game identity round-trips with every pending transition`() {
        val table = createGame()
        val simple = listOf(null, PendingGameTransition.AdvanceRound, PendingGameTransition.SettleExhaustiveDraw, PendingGameTransition.ReturnToRoom).map { transition ->
            Game(tableState = table, flowConfig = GameFlowConfig(), pendingTransition = transition, openingGeneration = 2L, decisionRevision = 7L)
        }
        val drawSettled = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.ExhaustiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi, emptySet())))
        val roundEndAfterDraw = roundEndDecisionGame(drawSettled).let { game ->
            game.copy(roundCompletion = game.roundCompletion?.copy(outcomeId = RiichiExhaustiveDrawReason.SuuchaRiichi.id, classification = RoundCompletionClassification.EXHAUSTIVE_DRAW, beneficiaryPlayerIds = emptySet()))
        }
        val olderInstance = roundEndDecisionGame(table).copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(instance = 3L))
        val ruleDecisionWin = concludedWinGame(table).let { game ->
            val basis = assertIs<PendingGameTransition.ConcludeRound>(game.pendingTransition).winBasis!!
            game.copy(ruleDecisionWin = RuleDecisionWinOutcome(basis.outcomeId, basis.winnerPlayerIds, basis.responsiblePlayerIds, basis.winningTileId, revealsWinnerHands = false))
        }
        val continuationWindow = PendingRuleDecision.open(RuleDecisionStep("test:continue", 0, emptyMap()), RuleDecisionTiming.WIN_CONTINUES)
        val movingWait = PendingGameTransition.AwaitContinuationPresentation(
            instance = 7L,
            wonTile = WonTileMove(tileId = Uuid.random(), winnerPlayerId = table.players.single().id, areaId = "test:won_tiles"),
        )
        val continuationWaits = listOf(
            continuationWaitGame(table),
            continuationWaitGame(table).copy(pendingRuleDecision = continuationWindow),
            continuationWaitGame(table).copy(pendingTransition = movingWait),
        )
        val games = simple + listOf(roundEndDecisionGame(table), roundEndAfterDraw, olderInstance, concludedWinGame(table), concludedDrawGame(table), ruleDecisionWin) +
            continuationWaits + exhaustedWallGame(table)
        games.forEach { game ->
            val transition = game.pendingTransition

            val restored = restore(game)

            assertEquals(2L, restored.openingGeneration, "transition $transition")
            assertEquals(7L, restored.decisionRevision, "transition $transition")
            assertEquals(transition, restored.pendingTransition)
            assertEquals(game, restored, "transition $transition")
        }
    }

    /** 驗證帶實例編號的待完成流程，實例編號不能超過對局的決策修訂。 */
    @Test
    fun `a pending transition instance beyond the decision revision is rejected`() {
        val table = createGame()
        listOf(roundEndDecisionGame(table), concludedWinGame(table), concludedDrawGame(table), continuationWaitGame(table)).forEach { game ->
            val saved = createAuthoritativeStatePersistenceDto(
                rooms = emptyList(),
                games = listOf(game.copy(decisionRevision = 6L)),
                registries = bundledPersistenceRegistries(),
                historyRecordingState = HistoryRecordingState(),
                skippedHistoryEventReporter = failOnSkippedHistoryEvent,
            )

            assertFailsWith<IllegalArgumentException>("transition ${game.pendingTransition}") { saved.toGames() }
        }
    }

    /** 驗證結束本局的待完成流程與對局其他狀態不一致時無法還原。 */
    @Test
    fun `an inconsistent concluded round is rejected`() {
        val table = createGame()
        val win = concludedWinGame(table)
        val winTransition = assertIs<PendingGameTransition.ConcludeRound>(win.pendingTransition)
        val draw = concludedDrawGame(table)
        val winBasis = winTransition.winBasis!!
        val openWindow = PendingRuleDecision.open(RuleDecisionStep("test:open", 0, emptyMap()), RuleDecisionTiming.ROUND_END)
        val cases = mapOf(
            "previous table from another round" to win.copy(pendingTransition = winTransition.copy(previousTableState = table.copy(roundSerial = table.roundSerial + 1))),
            "previous table from another venue" to win.copy(pendingTransition = winTransition.copy(previousTableState = table.copy(id = Uuid.random()))),
            "previous table already over" to win.copy(pendingTransition = winTransition.copy(previousTableState = win.tableState)),
            "round still in progress" to win.copy(tableState = table),
            "round completion already written" to win.copy(roundCompletion = roundCompletion(table)),
            "win basis for a draw" to draw.copy(pendingTransition = winTransition.copy(previousTableState = table)),
            "draw without win basis for a win" to win.copy(pendingTransition = winTransition.copy(winBasis = null)),
            "win basis with other winners" to win.copy(
                tableState = win.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(Uuid.random())))),
            ),
            "round end decision without round completion" to roundEndDecisionGame(table).copy(roundCompletion = null),
            "round end decision with an open window" to roundEndDecisionGame(table).copy(pendingRuleDecision = openWindow),
            "concluded round with an open window" to win.copy(pendingRuleDecision = openWindow),
            "continuation wait for an absent winner" to continuationWaitGame(table).copy(
                pendingTransition = PendingGameTransition.AwaitContinuationPresentation(
                    instance = 7L,
                    wonTile = WonTileMove(tileId = Uuid.random(), winnerPlayerId = Uuid.random(), areaId = "test:won_tiles"),
                ),
            ),
            "continuation wait in a concluded round" to continuationWaitGame(win.tableState),
            "continuation wait with a round completion" to continuationWaitGame(table).copy(roundCompletion = roundCompletion(table)),
            "continuation wait with a round end window" to continuationWaitGame(table).copy(pendingRuleDecision = openWindow),
            "rule decision win with another tile" to win.copy(
                ruleDecisionWin = RuleDecisionWinOutcome("test:tsumo", winBasis.winnerPlayerIds, emptySet(), Uuid.random(), revealsWinnerHands = false),
            ),
            "rule decision win with another outcome" to win.copy(
                ruleDecisionWin = RuleDecisionWinOutcome("test:other", winBasis.winnerPlayerIds, emptySet(), winBasis.winningTileId, revealsWinnerHands = false),
            ),
            "rule decision win on a draw" to draw.copy(
                ruleDecisionWin = RuleDecisionWinOutcome("test:tsumo", winBasis.winnerPlayerIds, emptySet(), winBasis.winningTileId, revealsWinnerHands = false),
            ),
        )
        cases.forEach { (label, game) ->
            assertFailsWith<IllegalArgumentException>(label) { restore(game) }
        }
    }

    /** 驗證強制結束本局與它的摘要成對還原：局末待接續、待換局，以及終局後只剩最後一局的桌況。 */
    @Test
    fun `a forced round end round-trips with its summary`() {
        val forcedTable = createGame().copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.ForcedEnd))
        val summary = forcedRoundCompletion(forcedTable)
        val games = listOf(
            Game(tableState = forcedTable, flowConfig = GameFlowConfig(), pendingTransition = PendingGameTransition.BeginRoundEndDecision(instance = 7L), roundCompletion = summary, openingGeneration = 2L, decisionRevision = 7L),
            Game(tableState = forcedTable, flowConfig = GameFlowConfig(), pendingTransition = PendingGameTransition.AdvanceRound, roundCompletion = summary, openingGeneration = 2L, decisionRevision = 7L),
            Game(tableState = forcedTable, flowConfig = GameFlowConfig(), isMatchOver = true, pendingTransition = PendingGameTransition.ReturnToRoom, openingGeneration = 2L, decisionRevision = 7L),
        )

        games.forEach { game -> assertEquals(game, restore(game), "transition ${game.pendingTransition}") }
    }

    /** 驗證強制結束本局與摘要不成對時無法還原，不論掛著哪種待完成流程。 */
    @Test
    fun `an unpaired forced round end is rejected`() {
        val table = createGame()
        val forcedTable = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.ForcedEnd))
        val drawTable = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)))
        val cases = mapOf(
            "forced end with a win summary" to Game(tableState = forcedTable, flowConfig = GameFlowConfig(), pendingTransition = PendingGameTransition.AdvanceRound, roundCompletion = roundCompletion(forcedTable)),
            "forced summary for a draw" to Game(tableState = drawTable, flowConfig = GameFlowConfig(), pendingTransition = PendingGameTransition.AdvanceRound, roundCompletion = forcedRoundCompletion(drawTable)),
            "forced summary while the round is in progress" to Game(tableState = table, flowConfig = GameFlowConfig(), roundCompletion = forcedRoundCompletion(table)),
            "forced end without a summary before the match is over" to Game(tableState = forcedTable, flowConfig = GameFlowConfig(), pendingTransition = PendingGameTransition.AdvanceRound),
            "forced end without a summary and a pending round transition" to Game(
                tableState = forcedTable,
                flowConfig = GameFlowConfig(),
                isMatchOver = true,
                pendingTransition = PendingGameTransition.AdvanceRound,
            ),
            "forced summary with changed scores" to Game(
                tableState = forcedTable,
                flowConfig = GameFlowConfig(),
                pendingTransition = PendingGameTransition.AdvanceRound,
                roundCompletion = forcedRoundCompletion(forcedTable).let { it.copy(settledScoresByPlayerId = it.settledScoresByPlayerId.mapValues { (_, score) -> score + 1 }) },
            ),
            "forced summary passing the deal to the current dealer" to Game(
                tableState = forcedTable,
                flowConfig = GameFlowConfig(),
                pendingTransition = PendingGameTransition.AdvanceRound,
                roundCompletion = forcedRoundCompletion(forcedTable).copy(transitionDirective = RoundTransitionDirective.PassTo(forcedTable.dealerPlayerId)),
            ),
        )
        cases.forEach { (label, game) ->
            assertFailsWith<IllegalArgumentException>(label) { restore(game) }
        }
    }

    /** 驗證牌山摸完的意圖只在實例等於決策修訂、場次未結束、本局進行中、沒有結算摘要也沒有開著的規則選擇時還原。 */
    @Test
    fun `an exhausted wall that does not fit the game is rejected`() {
        val table = createGame()
        val exhausted = exhaustedWallGame(table)
        val openWindow = PendingRuleDecision.open(RuleDecisionStep("test:open", 0, emptyMap()), RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW)
        val cases = mapOf(
            "older instance" to exhausted.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(instance = 6L)),
            "instance beyond the decision revision" to exhausted.copy(decisionRevision = 6L),
            "match over" to exhausted.copy(isMatchOver = true),
            "round over" to exhausted.copy(tableState = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.ExhaustiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi, emptySet())))),
            "round completion already written" to exhausted.copy(roundCompletion = roundCompletion(table)),
            "open rule decision" to exhausted.copy(pendingRuleDecision = openWindow),
        )
        cases.forEach { (label, game) ->
            assertFailsWith<IllegalArgumentException>(label) { restore(game) }
        }
    }

    /** 驗證存檔中待完成流程的欄位與種類不符時無法還原，例如缺少必填欄位，或不帶參數的種類帶了欄位。 */
    @Test
    fun `pending transition fields must match their type`() {
        val table = createGame()
        val concluded = createAuthoritativeStatePersistenceDto(
            rooms = emptyList(),
            games = listOf(concludedWinGame(table)),
            registries = bundledPersistenceRegistries(),
            historyRecordingState = HistoryRecordingState(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )
        val gameId = concluded.gameRuntimeStates.keys.single()
        val runtimeState = concluded.gameRuntimeStates.getValue(gameId)
        val concludedDto = assertNotNull(runtimeState.pendingTransition)
        val invalid = mapOf(
            "conclude round without instance" to concludedDto.copy(instance = null),
            "conclude round without previous table" to concludedDto.copy(previousTableState = null),
            "round end decision without instance" to concludedDto.copy(type = PendingGameTransitionPersistenceDto.Type.BEGIN_ROUND_END_DECISION, instance = null, previousTableState = null, winBasis = null),
            "round end decision with previous table" to concludedDto.copy(type = PendingGameTransitionPersistenceDto.Type.BEGIN_ROUND_END_DECISION, winBasis = null),
            "round end decision with win basis" to concludedDto.copy(type = PendingGameTransitionPersistenceDto.Type.BEGIN_ROUND_END_DECISION, previousTableState = null),
            "continuation wait without instance" to concludedDto.copy(type = PendingGameTransitionPersistenceDto.Type.AWAIT_CONTINUATION_PRESENTATION, instance = null, previousTableState = null, winBasis = null),
            "continuation wait with previous table" to concludedDto.copy(type = PendingGameTransitionPersistenceDto.Type.AWAIT_CONTINUATION_PRESENTATION, winBasis = null),
            "advance round with instance" to concludedDto.copy(type = PendingGameTransitionPersistenceDto.Type.ADVANCE_ROUND, previousTableState = null, winBasis = null),
            "settle draw with previous table" to concludedDto.copy(type = PendingGameTransitionPersistenceDto.Type.SETTLE_EXHAUSTIVE_DRAW, instance = null, winBasis = null),
            "return to room with win basis" to concludedDto.copy(type = PendingGameTransitionPersistenceDto.Type.RETURN_TO_ROOM, instance = null, previousTableState = null),
            "exhausted wall without instance" to concludedDto.copy(type = PendingGameTransitionPersistenceDto.Type.RESOLVE_EXHAUSTED_WALL, instance = null, previousTableState = null, winBasis = null),
            "exhausted wall with previous table" to concludedDto.copy(type = PendingGameTransitionPersistenceDto.Type.RESOLVE_EXHAUSTED_WALL, winBasis = null),
        )
        invalid.forEach { (label, dto) ->
            val state = concluded.copy(gameRuntimeStates = mapOf(gameId to runtimeState.copy(pendingTransition = dto)))
            assertFailsWith<IllegalArgumentException>(label) { state.toGames() }
        }
    }

    /**
     * 建立本局進行中、牌山已摸完待收斂的對局。
     *
     * @param table 本局的桌況。
     * @return 掛著實例編號 7 的 [PendingGameTransition.ResolveExhaustedWall] 的對局。
     */
    private fun exhaustedWallGame(table: TableState): Game = Game(
        tableState = table,
        flowConfig = GameFlowConfig(),
        pendingTransition = PendingGameTransition.ResolveExhaustedWall(instance = 7L),
        openingGeneration = 2L,
        decisionRevision = 7L,
    )

    /**
     * 建立和牌後本局繼續、等待和牌呈現的對局。
     *
     * @param table 本局的桌況。
     * @return 掛著實例編號 7 的 [PendingGameTransition.AwaitContinuationPresentation] 的對局。
     */
    private fun continuationWaitGame(table: TableState): Game = Game(
        tableState = table,
        flowConfig = GameFlowConfig(),
        pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 7L),
        openingGeneration = 2L,
        decisionRevision = 7L,
    )

    /**
     * 建立本局已結算、待開啟本局結算後規則選擇的對局。
     *
     * @param table 已結算的桌況。
     * @return 掛著實例編號 7 的 [PendingGameTransition.BeginRoundEndDecision] 的對局。
     */
    private fun roundEndDecisionGame(table: TableState): Game = Game(
        tableState = table,
        flowConfig = GameFlowConfig(),
        pendingTransition = PendingGameTransition.BeginRoundEndDecision(instance = 7L),
        roundCompletion = roundCompletion(table),
        openingGeneration = 2L,
        decisionRevision = 7L,
    )

    /**
     * 建立以自摸結束、尚待補上結算摘要的對局。
     *
     * @param table 結束前的桌況。
     * @return 掛著實例編號 7 的 [PendingGameTransition.ConcludeRound] 的對局。
     */
    private fun concludedWinGame(table: TableState): Game {
        val winnerId = table.players.single().id
        return Game(
            tableState = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(winnerId)))),
            flowConfig = GameFlowConfig(),
            pendingTransition = PendingGameTransition.ConcludeRound(
                instance = 7L,
                previousTableState = table,
                winBasis = ConcludedWinBasis(
                    outcomeId = "test:tsumo",
                    winnerPlayerIds = setOf(winnerId),
                    winningTileId = Uuid.random(),
                    reactionSourcePlayerId = null,
                    responsiblePlayerIds = emptySet(),
                ),
            ),
            openingGeneration = 2L,
            decisionRevision = 7L,
        )
    }

    /**
     * 建立以途中流局結束、尚待補上結算摘要的對局。
     *
     * @param table 結束前的桌況。
     * @return 掛著實例編號 7、沒有和牌依據的 [PendingGameTransition.ConcludeRound] 的對局。
     */
    private fun concludedDrawGame(table: TableState): Game = Game(
        tableState = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi))),
        flowConfig = GameFlowConfig(),
        pendingTransition = PendingGameTransition.ConcludeRound(instance = 7L, previousTableState = table, winBasis = null),
        openingGeneration = 2L,
        decisionRevision = 7L,
    )

    /**
     * 建立 [table] 的本局結算摘要。
     *
     * @param table 已結算的桌況。
     * @return 由唯一玩家自摸的結算摘要。
     */
    private fun roundCompletion(table: TableState): RoundCompletionSummary = RoundCompletionSummary(
        outcomeId = "test:tsumo",
        classification = RoundCompletionClassification.WIN,
        beneficiaryPlayerIds = setOf(table.players.single().id),
        transitionDirective = RoundTransitionDirective.RepeatDealer,
        settledScoresByPlayerId = table.players.associate { it.id to it.score },
        nextComboCountOverride = null,
    )

    /**
     * 建立 [table] 的強制結束摘要。
     *
     * @param table 已結算的桌況。
     * @return 指定下一局連莊次數的強制結束摘要。
     */
    private fun forcedRoundCompletion(table: TableState): RoundCompletionSummary = RoundCompletionSummary(
        outcomeId = RoundConclusion.ForcedEnd.OUTCOME_ID,
        classification = RoundCompletionClassification.FORCED_END,
        beneficiaryPlayerIds = emptySet(),
        transitionDirective = RoundTransitionDirective.RepeatDealer,
        settledScoresByPlayerId = table.players.associate { it.id to it.score },
        nextComboCountOverride = 4,
    )

    /** 驗證存檔中的負數決策修訂或開局世代無法還原成權威遊戲。 */
    @Test
    fun `negative persisted game identity is rejected`() {
        val state = createState(emptyList(), listOf(createGame()))
        val gameId = state.games.keys.single()
        val runtimeState = state.gameRuntimeStates.getValue(gameId)
        listOf(runtimeState.copy(decisionRevision = -1L), runtimeState.copy(openingGeneration = -1L)).forEach { invalid ->
            assertFailsWith<IllegalArgumentException> {
                state.copy(gameRuntimeStates = mapOf(gameId to invalid)).toGames(
                    ruleConfigRegistry = ruleConfigRegistry,
                    discardPileRegistry = discardPileRegistry,
                    exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
                    extensionGameActionRegistry = extensionGameActionRegistry,
                    componentRegistry = bundledPersistenceRegistries().components,
                    componentViewRegistry = bundledPersistenceRegistries().componentViews,
                )
            }
        }
    }

    /**
     * 經過存檔格式保存後還原 [game]。
     *
     * @param game 要保存的遊戲。
     * @return 還原後的遊戲。
     */
    private fun restore(game: Game): Game = createAuthoritativeStatePersistenceDto(
        rooms = emptyList(),
        games = listOf(game),
        registries = bundledPersistenceRegistries(),
        historyRecordingState = HistoryRecordingState(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
    ).toGames(
        ruleConfigRegistry = ruleConfigRegistry,
        discardPileRegistry = discardPileRegistry,
        exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
        extensionGameActionRegistry = extensionGameActionRegistry,
        componentRegistry = bundledPersistenceRegistries().components,
        componentViewRegistry = bundledPersistenceRegistries().componentViews,
    ).getValue(game.id)

    /** 驗證暫停保存的決策與尚未使用的基本思考時間經過編碼後完整還原，自己回合與回應機會兩種決策都是。 */
    @Test
    fun `interrupted base time round-trips with its decision`() {
        val matchId = Uuid.random()
        val decisions = listOf(
            PlayerDecisionIdentity(matchId, roundSerial = 2, openingGeneration = 3L, PlayerDecisionPhase.OWN_TURN, occasionId = null, ownTurnRevision = 7L),
            PlayerDecisionIdentity(matchId, roundSerial = 4, openingGeneration = 5L, PlayerDecisionPhase.DISCARD_REACTION, occasionId = Uuid.random(), ownTurnRevision = null),
        )
        decisions.forEach { decision ->
            val tableState = createGame()
            val playerId = tableState.players.single().id
            val saved = InterruptedDecisionBase(decision, 3_500.milliseconds)
            val game = Game(tableState = tableState, flowConfig = GameFlowConfig(), matchId = matchId, interruptedBaseByPlayerId = mapOf(playerId to saved))

            val encoded = persistenceJson.encodeToString(PersistenceEnvelopeDto.serializer(), interruptedBaseState(game).toEnvelope())
            val restored = persistenceJson.decodeFromString(deserializer = PersistenceEnvelopeDto.serializer(), string = encoded)
                .decodeCurrentAuthoritativeState()
                .toGames(
                    ruleConfigRegistry = ruleConfigRegistry,
                    discardPileRegistry = discardPileRegistry,
                    exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
                    extensionGameActionRegistry = extensionGameActionRegistry,
                    componentRegistry = bundledPersistenceRegistries().components,
                    componentViewRegistry = bundledPersistenceRegistries().componentViews,
                ).getValue(game.id)

            assertEquals(mapOf(playerId to saved), restored.interruptedBaseByPlayerId, "decision: $decision")
        }
    }

    /** 驗證只有剩餘時間、沒有決策的保存格式無法解碼。 */
    @Test
    fun `interrupted base time without its decision is rejected`() {
        val tableState = createGame()
        val playerId = tableState.players.single().id
        val matchId = Uuid.random()
        val decision = PlayerDecisionIdentity(matchId, roundSerial = 0, openingGeneration = 0L, PlayerDecisionPhase.OWN_TURN, occasionId = null, ownTurnRevision = 1L)
        val game = Game(
            tableState = tableState,
            flowConfig = GameFlowConfig(),
            matchId = matchId,
            interruptedBaseByPlayerId = mapOf(playerId to InterruptedDecisionBase(decision, 3_500.milliseconds)),
        )
        val state = interruptedBaseState(game)
        val savedJson = persistenceJson.encodeToString(
            serializer = InterruptedDecisionBasePersistenceDto.serializer(),
            value = state.gameRuntimeStates.values.single().interruptedBaseByPlayerId.values.single(),
        )
        val encoded = persistenceJson.encodeToString(PersistenceEnvelopeDto.serializer(), state.toEnvelope())
        assertTrue(savedJson in encoded)
        val legacy = encoded.replace(savedJson, persistenceJson.encodeToString(Duration.serializer(), 3_500.milliseconds))

        assertFailsWith<SerializationException> {
            persistenceJson.decodeFromString(deserializer = PersistenceEnvelopeDto.serializer(), string = legacy).decodeCurrentAuthoritativeState()
        }
    }

    /**
     * 建立只有 [game] 的權威狀態。
     *
     * @param game 對局。
     * @return 權威狀態。
     */
    private fun interruptedBaseState(game: Game) = createAuthoritativeStatePersistenceDto(
        rooms = emptyList(),
        games = listOf(game),
        registries = bundledPersistenceRegistries(),
        historyRecordingState = HistoryRecordingState(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
    )

    /** 驗證強制自動操作索引不得包含遊戲以外的玩家。 */
    @Test
    fun `unknown forced auto play player is rejected`() {
        val state = createState(emptyList(), listOf(createGame()))
        val gameId = state.games.keys.single()
        val invalidRuntimeState = state.gameRuntimeStates.getValue(gameId).copy(
            forcedAutoPlayPlayerIds = setOf(Uuid.random().toString()),
        )

        assertFailsWith<IllegalArgumentException> {
            state.copy(gameRuntimeStates = mapOf(gameId to invalidRuntimeState))
        }
    }

    /** 驗證 AI 策略索引不得包含遊戲以外的玩家。 */
    @Test
    fun `unknown ai player is rejected`() {
        val state = createState(emptyList(), listOf(createGame()))
        val gameId = state.games.keys.single()
        val invalidRuntimeState = state.gameRuntimeStates.getValue(gameId).copy(
            aiPlayerStrategyKeys = mapOf(Uuid.random().toString() to "example:strategy"),
        )

        assertFailsWith<IllegalArgumentException> {
            state.copy(gameRuntimeStates = mapOf(gameId to invalidRuntimeState))
        }
    }

    /**
     * 建立使用台麻規則的等待階段房間。
     *
     * @param id 房間識別碼，省略時隨機產生。
     * @return 僅有房主的測試房間。
     */
    private fun createRoom(id: Uuid = Uuid.random()): Room {
        val hostId = Uuid.random()
        return Room(
            id = id,
            hostId = hostId,
            gameConfig = GameConfig(TaiwanRuleConfig()),
            playerIds = listOf(hostId),
        )
    }

    /**
     * 建立使用台麻規則的最小桌況。
     *
     * @param id 桌況識別碼，省略時隨機產生。
     * @return 含一位玩家與空牌山的測試桌況。
     */
    private fun createGame(id: Uuid = Uuid.random()): TableState {
        val player = MahjongPlayer(
            id = Uuid.random(),
            initialSeatIndex = Wind.EAST.ordinal,
            seatWind = Wind.EAST,
            discardPile = TaiwanDiscardPile(),
        )
        return TableState(
            id = id,
            players = listOf(player),
            config = TaiwanRuleConfig(),
            tileWall = TileWall(emptyList()),
            dealerPlayerId = player.id,
            turnPhase = TurnPhase.AwaitingDraw,
        )
    }

    /**
     * 使用所有內建註冊表建立伺服器權威狀態 DTO。
     *
     * @param rooms 要保存的房間。
     * @param games 要以預設流程設定包裝成遊戲後保存的桌況。
     * @return 同批保存房間與遊戲的權威狀態 DTO。
     */
    private fun createState(
        rooms: Collection<Room>,
        games: Collection<TableState>,
    ): AuthoritativeStatePersistenceDto = createAuthoritativeStatePersistenceDto(
        rooms = rooms,
        games = games.map { Game(it, GameFlowConfig()) },
        registries = bundledPersistenceRegistries(),
        historyRecordingState = HistoryRecordingState(),
        skippedHistoryEventReporter = failOnSkippedHistoryEvent,
    )

    /** 使用所有內建註冊表還原遊戲，再取出以遊戲 ID 索引的桌況。 */
    private fun AuthoritativeStatePersistenceDto.toGames(): Map<Uuid, TableState> = toGames(
        ruleConfigRegistry = ruleConfigRegistry,
        discardPileRegistry = discardPileRegistry,
        exhaustiveDrawReasonRegistry = exhaustiveDrawReasonRegistry,
        extensionGameActionRegistry = extensionGameActionRegistry,
        componentRegistry = bundledPersistenceRegistries().components,
        componentViewRegistry = bundledPersistenceRegistries().componentViews,
    ).mapValues { it.value.tableState }
}
