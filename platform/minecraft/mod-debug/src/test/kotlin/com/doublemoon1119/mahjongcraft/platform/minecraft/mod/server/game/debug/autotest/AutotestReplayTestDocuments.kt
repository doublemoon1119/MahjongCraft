package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryActionResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryStepFrame
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.uuid.Uuid

/** 測試用的牌譜文件：以正式的編碼器從固定的事件編出。 */
internal object AutotestReplayTestDocuments {
    /** 固定身分的玩家。 */
    val HUMAN: Uuid = Uuid.parse("cd4ec1e8-5281-30c5-bdf6-959cc0ed56f4")

    /** 牌譜使用的擴充型別轉換表。 */
    private val registries = bundledPersistenceRegistries()

    /**
     * 一場編碼後的牌譜。
     *
     * @property matchId 對局識別碼。
     * @property document 牌譜文件。
     */
    class Encoded(val matchId: Uuid, val document: JsonObject)

    /**
     * 照固定的種子開一局、換一次行動玩家後結束，編碼成牌譜。換行動玩家的交易先呈現一段由座位 3 行動的中間段落。
     *
     * @param scatterSeed 桌況附註中散放牌河種子的基數；null 時附註沒有種子。
     * @param otherNote 附註中與種子無關的欄位值。
     * @param nextPlayer 第二份桌況的行動玩家。
     * @param ruleConfig 規則設定。
     * @return 編碼後的牌譜。每次呼叫的對局、牌桌與 AI 玩家識別碼都不同。
     */
    fun encode(
        scatterSeed: Int? = 12,
        otherNote: Int = 1,
        nextPlayer: Int = 1,
        ruleConfig: RiichiRuleConfig = RiichiRuleConfig(),
    ): Encoded {
        val players = listOf(HUMAN) + List(3) { Uuid.random() }
        val state = GameInitializer.initialize(
            id = Uuid.random(),
            playerIds = players,
            module = RiichiRuleModule("test:riichi", ruleConfig),
            randomness = testRoundRandomness(seed = 7),
        ).tableState
        val changed = state.copy(currentPlayerIndex = nextPlayer)
        val ai = players.drop(1).associateWith { "test:ai" }
        val matchId = Uuid.random()
        val step = HistoryStepFrame(HistoryTableResult.Checkpoint("test:step", state.copy(currentPlayerIndex = 3)))
        val events = listOf(
            HistoryOutboxEvent(matchId, state.id, 1, 1, 1, 100, null, HistoryFact.MatchStarted(state, GameFlowConfig(), ai)),
            HistoryOutboxEvent(matchId, state.id, 1, 2, 2, 200, null, HistoryFact.TableStepsPresented(listOf(step))),
            HistoryOutboxEvent(matchId, state.id, 1, 3, 2, 200, null, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:turn", changed))),
            HistoryOutboxEvent(matchId, state.id, 1, 4, 4, 300, null, HistoryFact.MatchCompleted("test:complete", state.players.associate { it.id to it.score }, emptyMap())),
            HistoryOutboxEvent(matchId, state.id, 1, 5, 5, 400, null, HistoryFact.ReturnedToRoom),
        )
        // 種子隨行動玩家變化，開局、中間段落與經差異帶入的桌況都帶有不同的種子。AI 識別碼同時當成值與欄位名稱，和規則的附加資料一樣。
        val notes = ReplayPresentationNotes { table ->
            JsonObject(
                content = buildMap {
                    put("wallReach", JsonArray(listOf(JsonPrimitive(otherNote))))
                    val aiId = table.players.first { it.id != HUMAN }.id.toString()
                    put("rulePlayer", JsonPrimitive(aiId))
                    put("byPlayer", JsonObject(mapOf(aiId to JsonPrimitive(true), HUMAN.toString() to JsonPrimitive(false))))
                    scatterSeed?.let { put("scatterSeed", JsonPrimitive(it + table.currentPlayerIndex)) }
                },
            )
        }
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, notes)
        return Encoded(matchId, document)
    }

    /**
     * 照固定的種子開一局，[discardSeat] 座位打出一張牌後以 [classification] 結束這一局與整場，編碼成牌譜。
     *
     * 交易依序為：開局、打牌（含桌況）、本局完成與整場完成、回到房間。
     *
     * @param discardSeat 打牌玩家的初始座位。
     * @param classification 這一局的結果分類。
     * @return 編碼後的牌譜與玩家；分數為開局分數，局結算時座位 0 加 1000 點、整場最終時座位 0 再加 1000 點。
     */
    fun encodeHand(discardSeat: Int = 0, classification: RoundCompletionClassification = RoundCompletionClassification.EXHAUSTIVE_DRAW): Hand {
        val players = listOf(HUMAN) + List(3) { Uuid.random() }
        val state = GameInitializer.initialize(
            id = Uuid.random(),
            playerIds = players,
            module = RiichiRuleModule("test:riichi", RiichiRuleConfig()),
            randomness = testRoundRandomness(seed = 7),
        ).tableState
        val discarder = state.players[discardSeat]
        val tile = discarder.hand.tiles.first().id
        val opening = state.players.associate { it.id to it.score }
        val settled = opening + (players[0] to opening.getValue(players[0]) + SCORE_STEP)
        val final = settled + (players[0] to settled.getValue(players[0]) + SCORE_STEP)
        val result = HistoryActionResult(
            affectedTileIds = listOf(tile),
            newlyRevealedTileIds = emptyList(),
            remainingWallTileCount = state.tileWall.remainingCount,
            reservedWallTileIds = state.reservedWallTiles.map { it.id },
            scoresByPlayerId = opening,
            nextPlayerId = state.players[(discardSeat + 1) % players.size].id,
        )
        val summary = RoundCompletionSummary(
            outcomeId = "test:round_completed",
            classification = classification,
            beneficiaryPlayerIds = emptySet(),
            transitionDirective = RoundTransitionDirective.PassToNextSeat,
            settledScoresByPlayerId = settled,
            nextComboCountOverride = null,
        )
        val matchId = Uuid.random()
        val ai = players.drop(1).associateWith { "test:ai" }
        val events = listOf(
            HistoryOutboxEvent(matchId, state.id, 1, 1, 1, 100, null, HistoryFact.MatchStarted(state, GameFlowConfig(), ai)),
            HistoryOutboxEvent(matchId, state.id, 1, 2, 2, 200, discarder.id, HistoryFact.ActionAccepted(GameAction.Discard(tile), result)),
            HistoryOutboxEvent(matchId, state.id, 1, 3, 2, 200, null, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:discard", state.copy(currentPlayerIndex = 1)))),
            HistoryOutboxEvent(matchId, state.id, 1, 4, 4, 300, null, HistoryFact.RoundCompleted(summary)),
            HistoryOutboxEvent(matchId, state.id, 1, 5, 4, 300, null, HistoryFact.MatchCompleted("test:complete", final, emptyMap())),
            HistoryOutboxEvent(matchId, state.id, 1, 6, 6, 400, null, HistoryFact.ReturnedToRoom),
        )
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)
        return Hand(Encoded(matchId, document), players, settled, final)
    }

    /**
     * [encodeHand] 編出的一局牌譜。
     *
     * @property encoded 編碼後的牌譜。
     * @property players 依初始座位排列的玩家識別碼。
     * @property settledScores 局結算後的分數。
     * @property finalScores 整場最終分數。
     */
    class Hand(val encoded: Encoded, val players: List<Uuid>, val settledScores: Map<Uuid, Int>, val finalScores: Map<Uuid, Int>) {
        /**
         * 把以玩家識別碼為鍵的分數換成以初始座位為鍵。
         *
         * @param scores 以玩家識別碼為鍵的分數。
         * @return 以初始座位為鍵的分數。
         */
        fun bySeat(scores: Map<Uuid, Int>): Map<Int, Int> = scores.mapKeys { (id, _) -> players.indexOf(id) }
    }

    /** 測試牌譜中每次結算給座位 0 的點數。 */
    private const val SCORE_STEP = 1000
}
