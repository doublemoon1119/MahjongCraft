package com.doublemoon1119.mahjongcraft.format.persistence.history.replay

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryFactTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryActionTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayDiscard
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayPlayerIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayTileArea
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundTileCatalog
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryTileReference
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryTransitionDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentViewPersistenceRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.game.MeldTypePersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.game.TurnPhaseSerialNames
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryFactPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.WinRoundDirectivePersistenceDto
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證局級讀取把不分規則的投影轉為歷史讀模型，並以受限索引上下文驗證參照。 */
class CompactReplayRoundReaderTest {
    /** 讀取摸牌後的投影時，最後摸入牌與立牌分開保留。 */
    @Test
    fun `state mapping preserves separately stored last drawn tile`() {
        val state = HistoryReplayProjectionMapper.mapState(
            projection = playerProjection(standingTiles = listOf(0), lastDrawn = 1, wallTiles = listOf(2)),
            identity = identity(),
            roundNumber = 1,
            position = HistoryRoundPosition.Initial,
            tileCatalog = HistoryRoundTileCatalog((listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West)).map(::TileFaceView)),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
            poses = emptyMap(),
        )

        assertEquals(listOf(HistoryTileReference(0)), state.players.single().handTiles)
        assertEquals(HistoryTileReference(1), state.players.single().lastDrawn)
    }

    /** 不允許最後摸入牌同時出現在立牌中，避免同一實體牌被重複持有。 */
    @Test
    fun `state mapping rejects last drawn tile duplicated in standing hand`() {
        assertFailsWith<IllegalArgumentException> {
            HistoryReplayProjectionMapper.mapState(
                projection = playerProjection(standingTiles = listOf(0), lastDrawn = 0, wallTiles = listOf(1)),
                identity = identity(),
                roundNumber = 1,
                position = HistoryRoundPosition.Initial,
                tileCatalog = HistoryRoundTileCatalog((listOf(Tile.Honor.East, Tile.Honor.South)).map(::TileFaceView)),
                budget = ReplayReadBudget(ReplayReadLimits()) {},
                componentViews = ComponentViewPersistenceRegistry(),
                poses = emptyMap(),
            )
        }
    }

    /** 不允許最後摸入牌同時出現在活牌牆，避免牌張從牌牆與手牌重複持有。 */
    @Test
    fun `state mapping rejects last drawn tile duplicated in wall`() {
        assertFailsWith<IllegalArgumentException> {
            HistoryReplayProjectionMapper.mapState(
                projection = playerProjection(standingTiles = listOf(0), lastDrawn = 1, wallTiles = listOf(1)),
                identity = identity(),
                roundNumber = 1,
                position = HistoryRoundPosition.Initial,
                tileCatalog = HistoryRoundTileCatalog((listOf(Tile.Honor.East, Tile.Honor.South)).map(::TileFaceView)),
                budget = ReplayReadBudget(ReplayReadLimits()) {},
                componentViews = ComponentViewPersistenceRegistry(),
                poses = emptyMap(),
            )
        }
    }

    /** 讀取摸牌後再捨牌的相鄰桌況，確認摸入牌可併入立牌並從獨立欄位移除。 */
    @Test
    fun `state mapping follows draw and discard transition`() {
        val identity = identity()
        val catalog = HistoryRoundTileCatalog((listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West)).map(::TileFaceView))
        val budget = ReplayReadBudget(ReplayReadLimits()) {}

        val afterDraw = HistoryReplayProjectionMapper.mapState(
            projection = playerProjection(standingTiles = listOf(0), lastDrawn = 1, wallTiles = listOf(2)),
            identity = identity,
            roundNumber = 1,
            position = HistoryRoundPosition.Initial,
            tileCatalog = catalog,
            budget = budget,
            componentViews = ComponentViewPersistenceRegistry(),
            poses = emptyMap(),
        )
        val afterDiscard = HistoryReplayProjectionMapper.mapState(
            projection = playerProjection(standingTiles = listOf(1), lastDrawn = null, wallTiles = listOf(2)),
            identity = identity,
            roundNumber = 1,
            position = HistoryRoundPosition.Initial,
            tileCatalog = catalog,
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
            poses = emptyMap(),
        )

        assertEquals(HistoryTileReference(1), afterDraw.players.single().lastDrawn)
        assertEquals(listOf(HistoryTileReference(1)), afterDiscard.players.single().handTiles)
        assertEquals(null, afterDiscard.players.single().lastDrawn)
    }

    /** 替換摸牌使用同一個獨立摸入欄位，不會把牌張誤判為立牌的一部分。 */
    @Test
    fun `state mapping preserves replacement draw separately`() {
        val state = HistoryReplayProjectionMapper.mapState(
            projection = playerProjection(standingTiles = listOf(0, 1), lastDrawn = 2, wallTiles = emptyList()),
            identity = identity(),
            roundNumber = 1,
            position = HistoryRoundPosition.Initial,
            tileCatalog = HistoryRoundTileCatalog((listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West)).map(::TileFaceView)),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
            poses = emptyMap(),
        )

        assertEquals(listOf(HistoryTileReference(0), HistoryTileReference(1)), state.players.single().handTiles)
        assertEquals(HistoryTileReference(2), state.players.single().lastDrawn)
    }

    /** 不允許最後摸入牌同時出現在保留牌區，避免牌張跨區重複持有。 */
    @Test
    fun `state mapping rejects last drawn tile duplicated in reserved wall`() {
        assertFailsWith<IllegalArgumentException> {
            HistoryReplayProjectionMapper.mapState(
                projection = playerProjection(standingTiles = listOf(0), lastDrawn = 1, wallTiles = emptyList(), reservedTiles = listOf(1)),
                identity = identity(),
                roundNumber = 1,
                position = HistoryRoundPosition.Initial,
                tileCatalog = HistoryRoundTileCatalog((listOf(Tile.Honor.East, Tile.Honor.South)).map(::TileFaceView)),
                budget = ReplayReadBudget(ReplayReadLimits()) {},
                componentViews = ComponentViewPersistenceRegistry(),
                poses = emptyMap(),
            )
        }
    }

    /** 牌譜讀到的結算摘要必須與分類一致：強制結束沒有受益人、使用自己的結果 ID，只有它能指定下一局連莊次數，而且欄位不可省略。 */
    @Test
    fun `completion mapping rejects summaries inconsistent with their classification`() {
        val identity = HistoryReplayIdentity(Uuid.random(), Uuid.random(), listOf(HistoryReplayPlayerIdentity(0, Uuid.random(), null), HistoryReplayPlayerIdentity(1, Uuid.random(), null)))
        fun summary(outcomeId: String, classification: String, beneficiaries: List<Int>, override: JsonElement?): JsonObject = JsonObject(
            content = buildMap {
                put(ReplaySourceKeys.OUTCOME_ID, JsonPrimitive(outcomeId))
                put(ReplaySourceKeys.CLASSIFICATION, JsonPrimitive(classification))
                put(ReplaySourceKeys.BENEFICIARY_PLAYER_IDS, JsonArray(beneficiaries.map(::JsonPrimitive)))
                put(ReplaySourceKeys.RESPONSIBLE_PLAYER_IDS, JsonArray(emptyList()))
                put(ReplaySourceKeys.SETTLED_SCORES_BY_PLAYER_ID, JsonObject(mapOf("0" to JsonPrimitive(25000), "1" to JsonPrimitive(25000))))
                override?.let { put(ReplaySourceKeys.NEXT_COMBO_COUNT_OVERRIDE, it) }
                put(ReplaySourceKeys.SETTLEMENT_STATUS_IDS_BY_PLAYER_ID, JsonObject(emptyMap()))
                put(ReplaySourceKeys.PAYMENT_REASONS_BY_PLAYER_ID, JsonObject(emptyMap()))
                put(ReplaySourceKeys.TRANSITION_DIRECTIVE, JsonObject(mapOf(ReplaySourceKeys.TYPE to JsonPrimitive(HistoryTransitionDirective.REPEAT_DEALER_TYPE_ID))))
            },
        )
        fun map(summary: JsonObject) = HistoryReplayProjectionMapper.mapFacts(
            facts = listOf(JsonObject(mapOf(ReplaySourceKeys.TYPE to JsonPrimitive(HistoryFactTypeKeys.ROUND_COMPLETED), ReplaySourceKeys.SUMMARY to summary))),
            actorSeats = listOf(null),
            identity = identity,
            roundNumber = 1,
            tileCatalog = HistoryRoundTileCatalog(emptyList()),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
        )
        val forcedId = RoundConclusion.ForcedEnd.OUTCOME_ID
        val forced = assertIs<HistoryReplayFact.Completion>(map(summary(forcedId, "FORCED_END", emptyList(), JsonPrimitive(3))).single()).outcome
        assertEquals(RoundCompletionClassification.FORCED_END, forced?.classification)
        listOf(
            summary("test:other", "FORCED_END", emptyList(), JsonNull),
            summary(forcedId, "FORCED_END", listOf(0), JsonNull),
            summary(forcedId, "FORCED_END", emptyList(), JsonPrimitive(TableState.MAX_COMBO_COUNT + 1)),
            summary("test:draw", "EXHAUSTIVE_DRAW", emptyList(), JsonPrimitive(0)),
            summary(forcedId, "FORCED_END", emptyList(), null),
        ).forEach { invalid -> assertFails { map(invalid) } }
    }

    /** 胡牌後的判定照保存的內容讀出本局是否繼續，以及那次胡牌是否倒牌。 */
    @Test
    fun `win continuation mapping reads the stored decision`() {
        val continuing = WinRoundDirectivePersistenceDto.ContinueRound(
            newlyFinishedPlayerIds = emptySet(),
            nextPlayerId = "1",
            settlementDetail = "DETAILS_AT_ROUND_END",
            revealsWinnerHands = false,
            winnerHandPose = "STANDING",
            winnerHandAudience = "OWNER",
        )
        val stored = listOf(
            HistoryFactPersistenceDto.WinContinuationResolved(continuing, revealsWinnerHands = false),
            HistoryFactPersistenceDto.WinContinuationResolved(continuing, revealsWinnerHands = true),
            HistoryFactPersistenceDto.WinContinuationResolved(WinRoundDirectivePersistenceDto.EndRound, revealsWinnerHands = true),
        )

        val mapped = HistoryReplayProjectionMapper.mapFacts(
            facts = stored.map { persistenceJson.encodeToJsonElement(HistoryFactPersistenceDto.serializer(), it) as JsonObject },
            actorSeats = stored.map { null },
            identity = identity(),
            roundNumber = 1,
            tileCatalog = HistoryRoundTileCatalog(emptyList()),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
        )

        assertEquals(
            expected = listOf(true to false, true to true, false to true).map { (continues, reveals) ->
                HistoryReplayFact.WinContinuation(HistoryFactTypeKeys.WIN_CONTINUATION_RESOLVED, roundContinues = continues, revealsWinnerHands = reveals)
            },
            actual = mapped,
        )
    }

    /** 局結算與規則效果使用已保存結果，不重新計算分數或丟失責任座位。 */
    @Test
    fun `completion mapping preserves saved classification and responsibility`() {
        val identity = HistoryReplayIdentity(Uuid.random(), Uuid.random(), listOf(HistoryReplayPlayerIdentity(0, Uuid.random(), null), HistoryReplayPlayerIdentity(1, Uuid.random(), null)))
        val summary = JsonObject(
            content = mapOf(
                ReplaySourceKeys.OUTCOME_ID to JsonPrimitive("test:win"),
                ReplaySourceKeys.CLASSIFICATION to JsonPrimitive("WIN"),
                ReplaySourceKeys.BENEFICIARY_PLAYER_IDS to JsonArray(listOf(JsonPrimitive(0))),
                ReplaySourceKeys.RESPONSIBLE_PLAYER_IDS to JsonArray(listOf(JsonPrimitive(1))),
                ReplaySourceKeys.SETTLED_SCORES_BY_PLAYER_ID to JsonObject(mapOf("0" to JsonPrimitive(26000), "1" to JsonPrimitive(24000))),
                ReplaySourceKeys.NEXT_COMBO_COUNT_OVERRIDE to JsonNull,
                ReplaySourceKeys.SETTLEMENT_STATUS_IDS_BY_PLAYER_ID to JsonObject(emptyMap()),
                ReplaySourceKeys.PAYMENT_REASONS_BY_PLAYER_ID to JsonObject(emptyMap()),
                ReplaySourceKeys.TRANSITION_DIRECTIVE to JsonObject(
                    content = mapOf(
                        ReplaySourceKeys.TYPE to JsonPrimitive(HistoryTransitionDirective.PASS_TO_TYPE_ID),
                        ReplaySourceKeys.NEXT_DEALER_PLAYER_ID to JsonPrimitive(0),
                    ),
                ),
            ),
        )
        val result = HistoryReplayProjectionMapper.mapFacts(listOf(JsonObject(mapOf(ReplaySourceKeys.TYPE to JsonPrimitive(HistoryFactTypeKeys.ROUND_COMPLETED), ReplaySourceKeys.SUMMARY to summary)), JsonObject(mapOf(ReplaySourceKeys.TYPE to JsonPrimitive(HistoryFactTypeKeys.RULE_EFFECT_RESOLVED), ReplaySourceKeys.REASON_ID to JsonPrimitive("test:effect"), ReplaySourceKeys.ROUND_COMPLETION to summary))), listOf(null, null), identity, 1, HistoryRoundTileCatalog(emptyList()), ReplayReadBudget(ReplayReadLimits()) {}, ComponentViewPersistenceRegistry())
        val completed = assertIs<HistoryReplayFact.Completion>(result[0]).outcome
        assertEquals(RoundCompletionClassification.WIN, completed?.classification)
        assertEquals(listOf(1), completed?.responsibleSeats)
        assertEquals(HistoryTransitionDirective.PassTo(nextDealerSeat = 0), completed?.transitionDirective)
        assertEquals(completed, assertIs<HistoryReplayFact.RuleEffect>(result[1]).outcome)
    }

    /** 中止事實保留原因，但不偽造完整對局的分數或結算分類。 */
    @Test
    fun `aborted match mapping preserves reason without completion details`() {
        val identity = HistoryReplayIdentity(
            matchId = Uuid.random(),
            venueId = Uuid.random(),
            players = listOf(HistoryReplayPlayerIdentity(0, Uuid.random(), null)),
        )
        val fact = JsonObject(
            content = mapOf(
                ReplaySourceKeys.TYPE to JsonPrimitive(HistoryFactTypeKeys.MATCH_ABORTED),
                ReplaySourceKeys.REASON_ID to JsonPrimitive("test:aborted"),
            ),
        )

        val result = HistoryReplayProjectionMapper.mapFacts(
            facts = listOf(fact),
            actorSeats = listOf(null),
            identity = identity,
            roundNumber = 1,
            tileCatalog = HistoryRoundTileCatalog(emptyList()),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
        ).single()

        val completion = assertIs<HistoryReplayFact.Completion>(result)
        assertEquals(HistoryFactTypeKeys.MATCH_ABORTED, completion.typeKey)
        assertEquals("test:aborted", completion.outcome?.reasonId)
        assertEquals(emptyMap(), completion.outcome?.scoresBySeat)
        assertEquals(null, completion.outcome?.classification)
    }

    /** 動作即時收付保留動作種類、各座位增減與點數池數量。增減指向不存在的座位時拒絕。 */
    @Test
    fun `action scored mapping preserves seats and pot`() {
        val identity = HistoryReplayIdentity(
            matchId = Uuid.random(),
            venueId = Uuid.random(),
            players = listOf(HistoryReplayPlayerIdentity(0, Uuid.random(), null), HistoryReplayPlayerIdentity(1, Uuid.random(), null)),
        )

        /**
         * 映射一筆收付事實。
         *
         * @param deltas 以座位字串為鍵的增減。
         * @return 公開歷史事實。
         */
        fun facts(deltas: Map<String, Int>) = HistoryReplayProjectionMapper.mapFacts(
            facts = listOf(
                element = buildJsonObject {
                    put(ReplaySourceKeys.TYPE, HistoryFactTypeKeys.ACTION_SCORED)
                    put(ReplaySourceKeys.ACTION, buildJsonObject { put(ReplaySourceKeys.TYPE, HistoryActionTypeKeys.KAN) })
                    put(ReplaySourceKeys.SCORE_DELTAS_BY_PLAYER_ID, JsonObject(deltas.mapValues { JsonPrimitive(it.value) }))
                    put(ReplaySourceKeys.POT_DEPOSIT, 1000)
                    put(ReplaySourceKeys.REASON_ID, "test:payment")
                },
            ),
            actorSeats = listOf(0),
            identity = identity,
            roundNumber = 1,
            tileCatalog = HistoryRoundTileCatalog(emptyList()),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
        )

        assertEquals(
            expected = HistoryReplayFact.ActionScored(
                typeKey = HistoryFactTypeKeys.ACTION_SCORED,
                actorSeat = 0,
                actionType = HistoryActionTypeKeys.KAN,
                extensionTypeId = null,
                reasonId = "test:payment",
                scoreDeltasBySeat = mapOf(0 to 2000, 1 to -3000),
                potDeposit = 1000,
            ),
            actual = facts(mapOf("0" to 2000, "1" to -3000)).single(),
        )
        assertFailsWith<ReplayReadException> { facts(mapOf("5" to 1000)) }
    }

    /** 擲骰事實保留輪次、行為者與每顆骰子的點數。 */
    @Test
    fun `dice roll mapping preserves transcript fields`() {
        val identity = identity()
        val fact = buildJsonObject {
            put(ReplaySourceKeys.TYPE, HistoryFactTypeKeys.DICE_ROLLED)
            put(
                key = ReplaySourceKeys.ROLL,
                element = buildJsonObject {
                    put(ReplaySourceKeys.ROLL_INDEX, 2)
                    put(ReplaySourceKeys.PLAYER_ID, 0)
                    put(ReplaySourceKeys.DICE, JsonArray(listOf(JsonPrimitive(2), JsonPrimitive(6))))
                },
            )
        }

        val result = HistoryReplayProjectionMapper.mapFacts(
            facts = listOf(fact),
            actorSeats = listOf(0),
            identity = identity,
            roundNumber = 1,
            tileCatalog = HistoryRoundTileCatalog(emptyList()),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
        ).single()

        assertEquals(HistoryReplayFact.DiceRolled(HistoryFactTypeKeys.DICE_ROLLED, 2, 0, listOf(2, 6)), result)
    }

    /** 規則選擇事實的回放保留開啟視窗的時間點。 */
    @Test
    fun `rule decision mapping preserves the timing`() {
        val fact = buildJsonObject {
            put(ReplaySourceKeys.TYPE, HistoryFactTypeKeys.RULE_DECISION_STARTED)
            put(ReplaySourceKeys.TIMING, RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW.name)
            put(ReplaySourceKeys.STEP_ID, "test:step")
            put(ReplaySourceKeys.STEP_INDEX, 0)
        }

        val result = HistoryReplayProjectionMapper.mapFacts(
            facts = listOf(fact),
            actorSeats = listOf(0),
            identity = identity(),
            roundNumber = 1,
            tileCatalog = HistoryRoundTileCatalog(emptyList()),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
        ).single()

        assertEquals(
            expected = HistoryReplayFact.RuleDecision(HistoryFactTypeKeys.RULE_DECISION_STARTED, RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW, "test:step", 0, null, actorSeat = 0, optionId = null, passed = false),
            actual = result,
        )
    }

    /** 擲骰事實的記錄玩家與交易行為者不一致時拒絕回放。 */
    @Test
    fun `dice roll mapping rejects actor mismatch`() {
        val identity = HistoryReplayIdentity(
            matchId = Uuid.random(),
            venueId = Uuid.random(),
            players = listOf(
                HistoryReplayPlayerIdentity(0, Uuid.random(), null),
                HistoryReplayPlayerIdentity(1, Uuid.random(), null),
            ),
        )
        val fact = buildJsonObject {
            put(ReplaySourceKeys.TYPE, HistoryFactTypeKeys.DICE_ROLLED)
            put(
                key = ReplaySourceKeys.ROLL,
                element = buildJsonObject {
                    put(ReplaySourceKeys.ROLL_INDEX, 0)
                    put(ReplaySourceKeys.PLAYER_ID, 1)
                    put(ReplaySourceKeys.DICE, JsonArray(listOf(JsonPrimitive(1), JsonPrimitive(1))))
                },
            )
        }

        assertFailsWith<IllegalArgumentException> {
            HistoryReplayProjectionMapper.mapFacts(
                facts = listOf(fact),
                actorSeats = listOf(0),
                identity = identity,
                roundNumber = 1,
                tileCatalog = HistoryRoundTileCatalog(emptyList()),
                budget = ReplayReadBudget(ReplayReadLimits()) {},
                componentViews = ComponentViewPersistenceRegistry(),
            )
        }
    }

    /** 擴充動作只保留種類，不暴露私有資料。缺少種類的 envelope 被拒絕。 */
    @Test
    fun `extension action mapping keeps only its type and rejects missing envelope`() {
        val identity = HistoryReplayIdentity(Uuid.random(), Uuid.random(), listOf(HistoryReplayPlayerIdentity(0, Uuid.random(), null)))
        val budget = ReplayReadBudget(ReplayReadLimits()) {}
        val action = JsonObject(mapOf(ReplaySourceKeys.TYPE to JsonPrimitive(HistoryActionTypeKeys.EXTENSION), ReplaySourceKeys.VALUE to JsonObject(mapOf(ReplaySourceKeys.TYPE_KEY to JsonPrimitive("test:spell"), ReplayFormatKeys.PAYLOAD to JsonObject(mapOf("private" to JsonPrimitive("secret")))))))

        /**
         * 映射一筆動作事實。
         *
         * @param value 動作 envelope。
         * @return 公開歷史事實。
         */
        fun facts(value: JsonObject) = HistoryReplayProjectionMapper.mapFacts(listOf(JsonObject(mapOf(ReplaySourceKeys.TYPE to JsonPrimitive(HistoryFactTypeKeys.ACTION_ACCEPTED), ReplaySourceKeys.ACTION to value))), listOf(0), identity, 1, HistoryRoundTileCatalog(emptyList()), budget, ComponentViewPersistenceRegistry())
        assertEquals(HistoryReplayFact.KnownAction(HistoryFactTypeKeys.ACTION_ACCEPTED, 0, HistoryActionTypeKeys.EXTENSION, emptyList(), emptyList(), "test:spell"), facts(action).single())
        assertFailsWith<NoSuchElementException> { facts(JsonObject(mapOf(ReplaySourceKeys.TYPE to JsonPrimitive(HistoryActionTypeKeys.EXTENSION)))) }
    }

    /** 牌河項目保留牌、鳴走、公開標記與是否摸切。省略的欄位代表未鳴走與沒有標記。 */
    @Test
    fun `state mapping reads rule neutral discards`() {
        val state = HistoryReplayProjectionMapper.mapState(
            projection = playerProjection(
                standingTiles = listOf(0),
                lastDrawn = null,
                wallTiles = emptyList(),
                discards = listOf(
                    discard(tile = 1),
                    discard(tile = 2, taken = true, markers = listOf("test:declared")),
                ),
                melds = listOf(pon(tiles = listOf(2, 3, 4), source = 2)),
            ),
            identity = identity(),
            roundNumber = 1,
            position = HistoryRoundPosition.Initial,
            tileCatalog = HistoryRoundTileCatalog(
                tiles = (listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.West, Tile.Honor.West)).map(::TileFaceView),
            ),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
            poses = emptyMap(),
            drawnDiscards = setOf(2),
        )

        assertEquals(
            expected = listOf(
                HistoryReplayDiscard(HistoryTileReference(1), isTaken = false, markers = emptySet(), isDiscardedFromDraw = false),
                HistoryReplayDiscard(HistoryTileReference(2), isTaken = true, markers = setOf("test:declared"), isDiscardedFromDraw = true),
            ),
            actual = state.players.single().discards,
        )
    }

    /** 和牌後牌局繼續時，和下的捨牌移到贏家面前的牌區，牌河留下已取走的紀錄。 */
    @Test
    fun `state mapping accepts a taken discard that moved to a tile area`() {
        val state = HistoryReplayProjectionMapper.mapState(
            projection = playerProjection(
                standingTiles = listOf(0),
                lastDrawn = null,
                wallTiles = emptyList(),
                discards = listOf(discard(tile = 1, taken = true)),
                tileAreas = mapOf("test:won_tiles" to listOf(1)),
            ),
            identity = identity(),
            roundNumber = 1,
            position = HistoryRoundPosition.Initial,
            tileCatalog = HistoryRoundTileCatalog((listOf(Tile.Honor.East, Tile.Honor.South)).map(::TileFaceView)),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
            poses = emptyMap(),
        )

        assertTrue(state.players.single().discards.single().isTaken)
        assertEquals(listOf(HistoryReplayTileArea("test:won_tiles", listOf(HistoryTileReference(1)))), state.players.single().tileAreas)
    }

    /** 牌河的牌只會因副露或移到牌區被取走。標成取走卻兩者都不是的牌河項目會被拒絕。 */
    @Test
    fun `state mapping rejects a taken discard that no meld or tile area claimed`() {
        assertFailsWith<IllegalArgumentException> {
            HistoryReplayProjectionMapper.mapState(
                projection = playerProjection(
                    standingTiles = listOf(0),
                    lastDrawn = null,
                    wallTiles = emptyList(),
                    discards = listOf(discard(tile = 1, taken = true)),
                    melds = listOf(pon(tiles = listOf(2, 3, 4), source = 2)),
                ),
                identity = identity(),
                roundNumber = 1,
                position = HistoryRoundPosition.Initial,
                tileCatalog = HistoryRoundTileCatalog(
                    tiles = (listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.West, Tile.Honor.West)).map(::TileFaceView),
                ),
                budget = ReplayReadBudget(ReplayReadLimits()) {},
                componentViews = ComponentViewPersistenceRegistry(),
                poses = emptyMap(),
            )
        }
    }

    /** 每個移出牌區依保存順序讀出，空的牌區也保留。 */
    @Test
    fun `state mapping reads each tile area with its tiles in saved order`() {
        val state = HistoryReplayProjectionMapper.mapState(
            projection = playerProjection(
                standingTiles = listOf(0),
                lastDrawn = null,
                wallTiles = emptyList(),
                tileAreas = mapOf("test:flowers" to listOf(2, 1), "test:north" to emptyList()),
            ),
            identity = identity(),
            roundNumber = 1,
            position = HistoryRoundPosition.Initial,
            tileCatalog = HistoryRoundTileCatalog((listOf(Tile.Honor.East, Tile.Honor.North, Tile.Honor.North)).map(::TileFaceView)),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
            poses = emptyMap(),
        )

        assertEquals(
            expected = listOf(
                HistoryReplayTileArea("test:flowers", listOf(HistoryTileReference(2), HistoryTileReference(1))),
                HistoryReplayTileArea("test:north", emptyList()),
            ),
            actual = state.players.single().tileAreas,
        )
    }

    /** 副露牌有保存姿態時依姿態決定是否朝下，沒有姿態時沿用副露保存的朝下牌。 */
    @Test
    fun `meld face down tiles follow saved poses and fall back to the meld`() {
        val kan = buildJsonObject {
            put(ReplaySourceKeys.TYPE, persistenceJson.encodeToJsonElement(MeldTypePersistenceDto.serializer(), MeldTypePersistenceDto.ClosedKan))
            put(ReplaySourceKeys.MELD_TILES, JsonArray((0..3).map(::JsonPrimitive)))
            put(ReplaySourceKeys.SOURCE_TILE, JsonNull)
            put(ReplaySourceKeys.SOURCE_DIRECTION, "SELF")
            put(ReplaySourceKeys.FACE_DOWN_TILE_IDS, JsonArray(listOf(0, 3).map(::JsonPrimitive)))
            put(ReplaySourceKeys.PUBLICLY_REVEALED_TILE_IDS, JsonArray(emptyList()))
        }
        val state = HistoryReplayProjectionMapper.mapState(
            projection = playerProjection(standingTiles = emptyList(), lastDrawn = null, wallTiles = emptyList(), melds = listOf(kan)),
            identity = identity(),
            roundNumber = 1,
            position = HistoryRoundPosition.Initial,
            tileCatalog = HistoryRoundTileCatalog(List(4) { TileFaceView(Tile.Honor.East) }),
            budget = ReplayReadBudget(ReplayReadLimits()) {},
            componentViews = ComponentViewPersistenceRegistry(),
            poses = mapOf(0 to TilePose.UPRIGHT, 1 to TilePose.FACE_DOWN),
        )

        assertEquals(setOf(HistoryTileReference(1), HistoryTileReference(3)), state.players.single().melds.single().faceDownTileIds)
    }

    /** 牌河項目出現未知欄位、明寫未鳴走或參照未宣告的牌時拒絕整份投影。 */
    @Test
    fun `state mapping rejects malformed discards`() {
        val malformed = listOf(
            JsonObject(mapOf(ReplayFormatKeys.DISCARD_TILE to JsonPrimitive(1), "isRiichi" to JsonPrimitive(true))),
            JsonObject(mapOf(ReplayFormatKeys.DISCARD_TILE to JsonPrimitive(1), ReplayFormatKeys.DISCARD_TAKEN to JsonPrimitive(false))),
            discard(tile = 5),
        )

        malformed.forEach { entry ->
            assertFailsWith<Exception>("$entry") {
                HistoryReplayProjectionMapper.mapState(
                    projection = playerProjection(standingTiles = listOf(0), lastDrawn = null, wallTiles = emptyList(), discards = listOf(entry)),
                    identity = identity(),
                    roundNumber = 1,
                    position = HistoryRoundPosition.Initial,
                    tileCatalog = HistoryRoundTileCatalog((listOf(Tile.Honor.East, Tile.Honor.South)).map(::TileFaceView)),
                    budget = ReplayReadBudget(ReplayReadLimits()) {},
                    componentViews = ComponentViewPersistenceRegistry(),
                    poses = emptyMap(),
                )
            }
        }
    }

    /** 受限上下文拒絕超出已宣告範圍的牌與座位索引。 */
    @Test
    fun `projection context rejects out of range references`() {
        val context = HistoryReplayProjectionContext(ReplayReadBudget(ReplayReadLimits()) {}, 2, 2, ComponentViewPersistenceRegistry())

        assertEquals(HistoryTileReference(1), context.tile(1))
        assertEquals(1, context.seat(1))
        assertFailsWith<ReplayReadException> { context.tile(2) }
        assertFailsWith<ReplayReadException> { context.seat(2) }
    }

    /**
     * 建立單玩家歷史身分標頭。
     *
     * @return 可供投影測試使用的玩家身分。
     */
    private fun identity(): HistoryReplayIdentity = HistoryReplayIdentity(
        matchId = Uuid.random(),
        venueId = Uuid.random(),
        players = listOf(HistoryReplayPlayerIdentity(0, Uuid.random(), null)),
    )

    /**
     * 建立包含手牌、牌牆與必要局位欄位的桌況投影。
     *
     * @param standingTiles 立牌索引。
     * @param lastDrawn 最近摸入牌索引，沒有時為 null。
     * @param wallTiles 活牌牆索引。
     * @param reservedTiles 保留牌區索引。
     * @param discards 牌河項目。
     * @param tileAreas 各個移出牌區的牌索引，依區域識別碼。
     * @param melds 副露投影。
     * @return 可供投影映射器讀取的 JSON 桌況。
     */
    private fun playerProjection(
        standingTiles: List<Int>,
        lastDrawn: Int?,
        wallTiles: List<Int>,
        reservedTiles: List<Int> = emptyList(),
        discards: List<JsonObject> = emptyList(),
        tileAreas: Map<String, List<Int>> = emptyMap(),
        melds: List<JsonObject> = emptyList(),
    ): JsonObject = buildJsonObject {
        put(
            key = ReplayFormatKeys.PLAYERS,
            element = JsonArray(
                content = listOf(
                    element = buildJsonObject {
                        put("initialSeatIndex", 0)
                        put(
                            key = ReplaySourceKeys.HAND,
                            element = buildJsonObject {
                                put(ReplaySourceKeys.HAND_TILES, JsonArray(standingTiles.map(::JsonPrimitive)))
                                put(ReplaySourceKeys.MELDS, JsonArray(melds))
                                put(ReplaySourceKeys.LAST_DRAWN, lastDrawn?.let(::JsonPrimitive) ?: JsonNull)
                            },
                        )
                        put(ReplayFormatKeys.DISCARDS, JsonArray(discards))
                        put(
                            key = ReplaySourceKeys.TILE_AREAS,
                            element = JsonArray(
                                content = tileAreas.map { (areaId, tiles) ->
                                    buildJsonObject {
                                        put(ReplaySourceKeys.ID, areaId)
                                        put(ReplaySourceKeys.TILE_AREA_TILES, JsonArray(tiles.map(::JsonPrimitive)))
                                    }
                                },
                            ),
                        )
                        put(ReplaySourceKeys.SCORE, 25000)
                        put(ReplaySourceKeys.SEAT_WIND, "EAST")
                    },
                ),
            ),
        )
        put(ReplaySourceKeys.TILE_WALL, buildJsonObject { put(ReplaySourceKeys.WALL_TILES, JsonArray(wallTiles.map(::JsonPrimitive))) })
        put(ReplaySourceKeys.RESERVED_WALL_TILES, JsonArray(reservedTiles.map(::JsonPrimitive)))
        put(ReplaySourceKeys.PHYSICAL_WALL_LAYOUT, JsonNull)
        put(ReplaySourceKeys.DISCARD_ORDER, JsonArray(emptyList()))
        put(ReplayFormatKeys.PRESENTATION_NOTES, JsonNull)
        put(ReplaySourceKeys.DEALER_PLAYER_ID, 0)
        put(ReplaySourceKeys.CURRENT_PLAYER_INDEX, 0)
        put(
            key = ReplaySourceKeys.ROUND_POSITION,
            element = buildJsonObject {
                put("sequenceIndex", 0)
                put(ReplaySourceKeys.PREVALENT_WIND, "EAST")
                put("localRoundNumber", 1)
                put("phase", "REGULAR")
            },
        )
        put(ReplaySourceKeys.PREVALENT_WIND, "EAST")
        put(ReplaySourceKeys.COMBO_COUNT, 0)
        put(ReplaySourceKeys.FINISHED_PLAYER_IDS, JsonArray(emptyList()))
        put(ReplaySourceKeys.TURN_PHASE, buildJsonObject { put(ReplaySourceKeys.TYPE, TurnPhaseSerialNames.AWAITING_DRAW) })
    }

    /**
     * 建立一筆不分規則的牌河項目。
     *
     * @param tile 牌索引。
     * @param taken 是否已被鳴走。未鳴走時省略欄位。
     * @param markers 公開標記。沒有標記時省略欄位。
     * @return 牌河項目投影。
     */
    private fun discard(
        tile: Int,
        taken: Boolean = false,
        markers: List<String> = emptyList(),
    ): JsonObject = buildJsonObject {
        put(ReplayFormatKeys.DISCARD_TILE, tile)
        if (taken) put(ReplayFormatKeys.DISCARD_TAKEN, true)
        if (markers.isNotEmpty()) put(ReplayFormatKeys.DISCARD_MARKERS, JsonArray(markers.map(::JsonPrimitive)))
    }

    /**
     * 建立一組由左家打出的碰。
     *
     * @param tiles 副露牌索引。
     * @param source 被鳴的牌索引。
     * @return 副露投影。
     */
    private fun pon(tiles: List<Int>, source: Int): JsonObject = buildJsonObject {
        put(ReplaySourceKeys.TYPE, persistenceJson.encodeToJsonElement(MeldTypePersistenceDto.serializer(), MeldTypePersistenceDto.Pon))
        put(ReplaySourceKeys.MELD_TILES, JsonArray(tiles.map(::JsonPrimitive)))
        put(ReplaySourceKeys.SOURCE_TILE, source)
        put(ReplaySourceKeys.SOURCE_DIRECTION, "LEFT")
        put(ReplaySourceKeys.FACE_DOWN_TILE_IDS, JsonArray(emptyList()))
        put(ReplaySourceKeys.PUBLICLY_REVEALED_TILE_IDS, JsonArray(emptyList()))
    }
}
