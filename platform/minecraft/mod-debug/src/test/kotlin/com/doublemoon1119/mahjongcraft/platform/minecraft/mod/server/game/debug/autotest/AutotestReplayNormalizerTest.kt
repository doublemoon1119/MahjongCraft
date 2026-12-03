package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.CompactReplayDictionary
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.ReplayReadLimits
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.internal.GameInitializer
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.security.MessageDigest
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證牌譜整理只去掉執行差異：每次執行都會不同的部分不影響指紋，牌局內容的改變都會改變指紋。 */
class AutotestReplayNormalizerTest {
    /** 固定身分的玩家。 */
    private val human = Uuid.parse("cd4ec1e8-5281-30c5-bdf6-959cc0ed56f4")

    /** 牌譜使用的擴充型別轉換表。 */
    private val registries = bundledPersistenceRegistries()

    /**
     * 一場編碼後的牌譜。
     *
     * @property matchId 對局識別碼。
     * @property document 牌譜文件。
     */
    private class Encoded(val matchId: Uuid, val document: JsonObject)

    /**
     * 照固定的種子開一局、換一次行動玩家後結束，編碼成牌譜。
     *
     * @param scatterSeed 桌況附註中散放牌河種子的基數；null 時附註沒有種子。
     * @param otherNote 附註中與種子無關的欄位值。
     * @param nextPlayer 第二份桌況的行動玩家。
     * @param ruleConfig 規則設定。
     * @return 編碼後的牌譜。每次呼叫的對局、牌桌與 AI 玩家識別碼都不同。
     */
    private fun encode(
        scatterSeed: Int? = 12,
        otherNote: Int = 1,
        nextPlayer: Int = 1,
        ruleConfig: RiichiRuleConfig = RiichiRuleConfig(),
    ): Encoded {
        val players = listOf(human) + List(3) { Uuid.random() }
        val state = GameInitializer.initialize(
            id = Uuid.random(),
            playerIds = players,
            module = RiichiRuleModule("test:riichi", ruleConfig),
            randomness = testRoundRandomness(seed = 7),
        ).tableState
        val changed = state.copy(currentPlayerIndex = nextPlayer)
        val ai = players.drop(1).associateWith { "test:ai" }
        val matchId = Uuid.random()
        val events = listOf(
            HistoryOutboxEvent(matchId, state.id, 1, 1, 1, 100, null, HistoryFact.MatchStarted(state, GameFlowConfig(), ai)),
            HistoryOutboxEvent(matchId, state.id, 1, 2, 2, 200, null, HistoryFact.TableChanged(HistoryTableResult.Checkpoint("test:turn", changed))),
            HistoryOutboxEvent(matchId, state.id, 1, 3, 3, 300, null, HistoryFact.MatchCompleted("test:complete", state.players.associate { it.id to it.score }, emptyMap())),
            HistoryOutboxEvent(matchId, state.id, 1, 4, 4, 400, null, HistoryFact.ReturnedToRoom),
        )
        // 種子隨行動玩家變化，開局與經差異帶入的桌況都帶有不同的種子。
        val notes = ReplayPresentationNotes { table ->
            JsonObject(
                content = buildMap {
                    put("wallReach", JsonArray(listOf(JsonPrimitive(otherNote))))
                    scatterSeed?.let { put("scatterSeed", JsonPrimitive(it + table.currentPlayerIndex)) }
                },
            )
        }
        val document = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, notes)
        return Encoded(matchId, document)
    }

    /**
     * 整理一場牌譜。
     *
     * @param encoded 編碼後的牌譜。
     * @param maximumChars 允許寫出的字元數上限。
     * @param limits 讀取牌譜時的資源上限。
     * @return 寫出的內容與結果。
     */
    private fun normalize(
        encoded: Encoded,
        maximumChars: Long = Long.MAX_VALUE,
        limits: ReplayReadLimits = ReplayReadLimits(),
    ): Pair<String, AutotestReplayNormalizer.Result> {
        val out = StringBuilder()
        val result = AutotestReplayNormalizer.write(encoded.document, encoded.matchId, out, maximumChars, limits)
        return out.toString() to result
    }

    /**
     * 改寫牌譜第一局的交易，再編碼回文件。
     *
     * @param encoded 編碼後的牌譜。
     * @param change 由原本的交易得到新的交易清單。
     * @return 改寫後的牌譜。
     */
    private fun withTransactions(encoded: Encoded, change: (List<JsonObject>) -> List<JsonObject>): Encoded {
        val payload = encoded.document.getValue("payload").jsonObject
        val content = CompactReplayDictionary.decode(payload).jsonObject
        val rounds = content.getValue("rounds").jsonArray
        val round = rounds.first().jsonObject
        val transactions = change(round.getValue("transactions").jsonArray.map { it.jsonObject })
        val changedRound = JsonObject(round + ("transactions" to JsonArray(transactions)))
        val changedContent = JsonObject(content + ("rounds" to JsonArray(listOf(changedRound) + rounds.drop(1))))
        return Encoded(encoded.matchId, JsonObject(encoded.document + ("payload" to CompactReplayDictionary.encode(changedContent))))
    }

    /** 對局、牌桌與 AI 玩家識別碼不同，散放牌河種子不同（開局與經差異帶入的桌況都不同）時，內容與指紋相同。 */
    @Test
    fun `run specific values do not change the fingerprint`() {
        val (text, result) = normalize(encode())
        val (otherText, other) = normalize(encode(scatterSeed = 29))

        assertEquals(text, otherText)
        assertEquals(result, other)
        val digest = MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).joinToString("") { "%02x".format(Locale.ROOT, it) }
        assertEquals(digest, result.sha256)
        assertTrue("AI#1" in text && human.toString() in text)
        assertTrue("scatterSeed" !in text)
    }

    /** 桌況、規則設定或散放種子以外的附註改變時，指紋改變；沒有種子的附註與去掉種子後的附註相同。 */
    @Test
    fun `changes to the match change the fingerprint`() {
        val base = normalize(encode()).second.sha256

        assertNotEquals(base, normalize(encode(nextPlayer = 2)).second.sha256)
        assertNotEquals(base, normalize(encode(ruleConfig = RiichiRuleConfig(redDoraCount = 0))).second.sha256)
        assertNotEquals(base, normalize(encode(otherNote = 2)).second.sha256)
        assertEquals(base, normalize(encode(scatterSeed = null)).second.sha256)
    }

    /** 整理後的內容是欄位排序過的 JSON，交易筆數相符，只有第一筆交易標為開局。 */
    @Test
    fun `the written content is canonical json`() {
        val (text, result) = normalize(encode())
        val parsed = Json.parseToJsonElement(text).jsonObject

        assertEquals(listOf("flow", "normalization", "players", "rounds", "rule"), parsed.keys.toList())
        val transactions = parsed.getValue("rounds").jsonArray.single().jsonObject.getValue("transactions").jsonArray
        assertEquals(transactions.size, result.transactionCount)
        assertEquals(listOf(true) + List(transactions.size - 1) { false }, transactions.map { it.jsonObject.getValue("opening").toString().toBoolean() })
    }

    /** 第一筆交易沒有標為開局、開局標記不是布林值、之後的交易標為開局，或一局沒有交易時，視為牌譜損壞。 */
    @Test
    fun `round openings out of order are rejected`() {
        val encoded = encode()
        val missingOpening = withTransactions(encoded) { transactions -> listOf(JsonObject(transactions.first() - "h")) + transactions.drop(1) }
        val extraOpening = withTransactions(encoded) { transactions -> transactions.take(1) + transactions.drop(1).map { JsonObject(it + ("h" to JsonPrimitive(true))) } }

        val textOpening = withTransactions(encoded) { transactions -> listOf(JsonObject(transactions.first() + ("h" to JsonPrimitive("true")))) + transactions.drop(1) }
        val emptyRound = withTransactions(encoded) { emptyList() }

        assertFailsWith<IllegalArgumentException> { normalize(missingOpening) }
        assertFailsWith<IllegalArgumentException> { normalize(extraOpening) }
        assertFailsWith<IllegalStateException> { normalize(textOpening) }
        assertFailsWith<IllegalArgumentException> { normalize(emptyRound) }
    }

    /** 讀取牌譜時超過資源上限就停止，不必等到寫出內容。 */
    @Test
    fun `reading beyond the resource limits is rejected`() {
        val encoded = encode()

        assertFailsWith<IllegalArgumentException> { normalize(encoded, limits = ReplayReadLimits(maxProjectionNodes = 10)) }
        assertFailsWith<IllegalArgumentException> { normalize(encoded, limits = ReplayReadLimits(maxWorkUnits = 1_000)) }
        assertFailsWith<IllegalArgumentException> { normalize(encoded, limits = ReplayReadLimits(maxTransactionsPerRound = 1)) }
        assertFailsWith<IllegalArgumentException> { normalize(encoded, limits = ReplayReadLimits(maxPlayers = 3)) }
        assertFailsWith<IllegalArgumentException> { normalize(encoded, limits = ReplayReadLimits(maxTiles = 10)) }
        assertFailsWith<IllegalArgumentException> { normalize(encoded, limits = ReplayReadLimits(maxExpandedStringBytes = 64)) }
    }

    /** 一局開局的牌加上之後新宣告的牌超過實體牌數上限時拒絕；剛好等於上限時接受。 */
    @Test
    fun `tiles declared after the opening count toward the tile limit`() {
        val encoded = encode()
        val opening = CompactReplayCodec.decodeRounds(encoded.document).single().openingTileTypes.size
        val withNewTile = withTransactions(encoded) { transactions ->
            transactions.take(1) + JsonObject(transactions[1] + ("new" to JsonArray(listOf(JsonPrimitive(0))))) + transactions.drop(2)
        }

        normalize(withNewTile, limits = ReplayReadLimits(maxTiles = opening + 1))
        val rejected = assertFailsWith<IllegalArgumentException> { normalize(withNewTile, limits = ReplayReadLimits(maxTiles = opening)) }
        assertEquals("Replay read limit exceeded", rejected.message)
    }

    /** 別場的牌譜被拒絕。 */
    @Test
    fun `a replay of another match is rejected`() {
        val encoded = encode()

        assertFailsWith<IllegalArgumentException> { normalize(Encoded(Uuid.random(), encoded.document)) }
    }

    /** 寫出的字元數超過上限時立刻停止。 */
    @Test
    fun `content beyond the character limit is rejected`() {
        val encoded = encode()
        val size = normalize(encoded).first.length.toLong()

        assertFailsWith<IllegalStateException> { normalize(encoded, maximumChars = size - 1) }
        assertEquals(size, normalize(encoded, maximumChars = size).first.length.toLong())
    }
}
