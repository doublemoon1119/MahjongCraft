package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證整理後牌譜檔的讀取與第一個不同。 */
class AutotestReplayFileTest {
    /** 測試檔案的資料夾。 */
    private val folder: Path = createTempDirectory("autotest-replay")

    /** 寫出的檔案數，用來產生不同的檔名。 */
    private var written = 0

    /**
     * 寫出一份檔案。
     *
     * @param bytes 內容。
     * @return 路徑。
     */
    private fun file(bytes: ByteArray): Path = folder.resolve("replay-${written++}.json").also { Files.write(it, bytes) }

    /**
     * 讀取一份內容。
     *
     * @param text 內容。
     * @param rule 規則。
     * @param seats 座位數。
     * @param limits 讀取的上限。
     * @return 結果。
     */
    private fun read(text: String, rule: String = RULE, seats: Int = SEATS, limits: AutotestReplayFile.Limits = AutotestReplayFile.Limits()): Result<AutotestReplayFile.Valid> =
        AutotestReplayFile.read(file(text.toByteArray()), rule, seats, limits)

    /**
     * 確認讀取失敗，而且說明包含 [expected]。
     *
     * @param expected 說明中應有的文字。
     * @param result 結果。
     */
    private fun assertRejected(expected: String, result: Result<AutotestReplayFile.Valid>) {
        val message = result.exceptionOrNull()?.message
        assertTrue(message != null && expected in message, "Expected a failure mentioning '$expected', got ${result.getOrNull()?.sha256 ?: message}")
    }

    /** 合法的檔案：雜湊來自位元組、交易數與最後一局正確；非 ASCII 字元也可以。 */
    @Test
    fun `a valid replay file is read`() {
        val text = VALID.replace("\"base\":\"PT5S\"", "\"base\":\"東風場\"")
        val valid = read(text).getOrThrow()
        assertEquals(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }, valid.sha256)
        assertEquals(20, valid.transactionCount)
        assertEquals(1, valid.lastRound)
        assertEquals("replays/mahjongcraft-riichi-0.json", AutotestReplayFile.fileName(RULE, 0))
        assertEquals("replays/mahjongcraft-riichi_three_player-2.json", AutotestReplayFile.fileName("mahjongcraft:riichi_three_player", 2))
    }

    /** 內容是正規序列化、可以重算雜湊，但格式不對的檔案都拒絕。 */
    @Test
    fun `replay files with the wrong shape are rejected`() {
        assertRejected("has no transactions", read(VALID.replace(Regex("\"transactions\":\\[.*]}],\"rule\""), "\"transactions\":[]}],\"rule\"")))
        assertRejected("lacks [\"newTiles\"]", read(VALID.replace(",\"newTiles\":[]", "")))
        assertRejected("not a seat index", read(VALID.replace("\"actors\":[0]", "\"actors\":[4]")))
        assertRejected("not a seat index", read(VALID.replace("\"actors\":[0]", "\"actors\":[-1]")))
        assertRejected("invalid JSON value bogus", read(VALID.replace("\"base\":\"PT5S\"", "\"base\":bogus")))
        assertRejected("actors is not an array", read(VALID.replace("\"actors\":[0]", "\"actors\":null")))
        assertRejected("facts is not an array", read(VALID.replace("\"facts\":[{\"kind\":\"draw\"}]", "\"facts\":null")))
        assertRejected("frames is not an array", read(VALID.replace("\"frames\":[]", "\"frames\":null")))
        assertRejected("actors for", read(VALID.replace("\"actors\":[0]", "\"actors\":[0,1]")))
        assertRejected("opening should be", read(VALID.replace("\"opening\":true", "\"opening\":false")))
        assertRejected("opening should be", read(VALID.replace("\"opening\":false,\"projection\":{\"step\":1}", "\"opening\":true,\"projection\":{\"step\":1}")))
        assertRejected("players", read(VALID, seats = SEATS + 1))
        assertRejected("rule type", read(VALID, rule = "mahjongcraft:taiwan"))
        assertRejected("The replay has no rounds", read(VALID.replace(Regex("\"rounds\":\\[.*]}],\"rule\""), "\"rounds\":[],\"rule\"")))
        assertRejected("Unsupported normalization", read(VALID.replace("\"normalization\":${AutotestReplayFile.NORMALIZATION}", "\"normalization\":${AutotestReplayFile.NORMALIZATION + 1}")))
        assertRejected("number is not a 32-bit integer", read(VALID.replace("\"number\":1", "\"number\":\"1\"")))
        assertRejected("number is not a 32-bit integer", read(VALID.replace("\"number\":1", "\"number\":4294967296")))
    }

    /** 內容相同但不是正規序列化的檔案拒絕。 */
    @Test
    fun `replay files that are not in normalized form are rejected`() {
        assertRejected("normalized form", read(VALID.replaceFirst("{", "{ ")))
        val reordered = VALID.replace("\"ai\":\"default\",\"id\":\"AI#0\",\"seat\":0", "\"id\":\"AI#0\",\"ai\":\"default\",\"seat\":0")
        assertRejected("normalized form", read(reordered))
        assertRejected("not JSON", read(VALID.dropLast(1)))
    }

    /** 結構的計算：每個值算一次，欄位名稱與標點不算；剛好在上限內可以，超過就在建立 JSON 樹之前拒絕。 */
    @Test
    fun `structural limits count each value once`() {
        assertEquals(3 to 5L, AutotestReplayFile.structure("{\"a\":[1,\"x\",{}]}"))
        assertEquals(1 to 3L, AutotestReplayFile.structure("[\"a,b\",\"c\\\"]\"]"))
        val (depth, values) = AutotestReplayFile.structure(VALID)
        assertTrue(read(VALID, limits = AutotestReplayFile.Limits(depth = depth, values = values)).isSuccess)
        assertRejected("nests deeper", read(VALID, limits = AutotestReplayFile.Limits(depth = depth - 1)))
        assertRejected("values", read(VALID, limits = AutotestReplayFile.Limits(values = values - 1)))
        val deeper = "[".repeat(AutotestReplayFile.MAX_DEPTH) + "]".repeat(AutotestReplayFile.MAX_DEPTH)
        assertRejected("nests deeper", read(VALID.replace("\"projection\":{\"step\":3}", "\"projection\":{\"step\":$deeper}")))
        val emptyStrings = "[" + List(2_100_000) { "\"\"" }.joinToString(",") + "]"
        assertTrue(read(VALID.replace("\"projection\":{\"step\":3}", "\"projection\":{\"step\":$emptyStrings}")).isSuccess)
        val many = "[" + "0,".repeat(AutotestReplayFile.MAX_VALUES.toInt()) + "0]"
        assertRejected("values", read(VALID.replace("\"projection\":{\"step\":3}", "\"projection\":{\"step\":$many}")))
    }

    /** 位元組與字元數上限：剛好在上限內可以，超過就拒絕；不合法的 UTF-8 拒絕；問題說明都截短。 */
    @Test
    fun `byte and character limits and invalid UTF-8`() {
        val bytes = VALID.toByteArray()
        assertTrue(read(VALID, limits = AutotestReplayFile.Limits(bytes = bytes.size.toLong())).isSuccess)
        assertRejected("larger than", read(VALID, limits = AutotestReplayFile.Limits(bytes = bytes.size - 1L)))
        val wide = VALID.replace("\"base\":\"PT5S\"", "\"base\":\"東風場\"")
        assertTrue(read(wide, limits = AutotestReplayFile.Limits(chars = wide.length.toLong())).isSuccess)
        assertRejected("characters", read(wide, limits = AutotestReplayFile.Limits(chars = wide.length - 1L)))
        val invalid = VALID.toByteArray().also { it[it.indexOf('P'.code.toByte())] = 0xC3.toByte() }
        assertRejected("UTF-8", AutotestReplayFile.read(file(invalid), RULE, SEATS))
        val longKey = "東".repeat(100_000)
        val failure = read(VALID.replaceFirst("{", "{\"$longKey\":1,")).exceptionOrNull()?.message.orEmpty()
        assertTrue(failure.length < 600, "The message has ${failure.length} characters")
    }

    /** 第一個不同：標頭、局的初始桌況（與局號同時不同時先報初始桌況）、交易的欄位、前段已不同又多出一局、多出交易或局、含標點的欄位名稱、很長的值。 */
    @Test
    fun `the first difference is located over the common prefix`() {
        val a = parse(VALID)
        assertNull(AutotestReplayFile.firstDifference(a, parse(VALID)))
        assertEquals("players[1].id: A \"AI#1\", B \"P\"", AutotestReplayFile.firstDifference(a, parse(VALID.replace("\"id\":\"AI#1\"", "\"id\":\"P\""))))
        assertEquals(
            "rounds[0].initial.wall (round numbers A 1, B 2): A 0, B 9",
            AutotestReplayFile.firstDifference(a, parse(VALID.replace("\"wall\":0", "\"wall\":9").replace("\"number\":1", "\"number\":2"))),
        )
        assertEquals(
            "rounds[0].transactions[3].projection.step (round number 1): A 3, B 4",
            AutotestReplayFile.firstDifference(a, parse(VALID.replace("\"step\":3}", "\"step\":4}"))),
        )
        val round = checkNotNull(Regex("\"rounds\":\\[(.*)],\"rule\"").find(VALID)).groupValues[1]
        val changedAndLonger = VALID.replace("\"rounds\":[$round]", "\"rounds\":[${round.replace("\"step\":5}", "\"step\":6}")},$round]")
        assertEquals("rounds[0].transactions[5].projection.step (round number 1): A 5, B 6", AutotestReplayFile.firstDifference(a, parse(changedAndLonger)))
        val twoRounds = parse(VALID.replace("\"rounds\":[$round]", "\"rounds\":[$round,${round.replace("\"number\":1", "\"number\":2")}]"))
        assertEquals(
            "rounds: A has 1 rounds, B has 2; the first 1 are the same and B has extra rounds from index 1; their round numbers are 2",
            AutotestReplayFile.firstDifference(a, twoRounds),
        )
        assertEquals(
            "rounds: A has 2 rounds, B has 1; the first 1 are the same and A has extra rounds from index 1; their round numbers are 2",
            AutotestReplayFile.firstDifference(twoRounds, a),
        )
        val shorter = VALID.replace(Regex(",\\{\"actors\":\\[[0-9]+],\"facts\":\\[\\{\"kind\":\"draw\"}],\"frames\":\\[],\"newTiles\":\\[],\"opening\":false,\"projection\":\\{\"step\":19}}"), "")
        assertEquals(
            "rounds[0].transactions (round number 1): A has 20 transactions, B has 19; the first 19 are the same and A has extra transactions from index 19",
            AutotestReplayFile.firstDifference(a, parse(shorter)),
        )
        assertEquals(
            "flow[\"a.b\"]: A 1, B 2",
            AutotestReplayFile.firstDifference(
                parse(VALID.replace("\"base\":\"PT5S\"", "\"a.b\":1,\"base\":\"PT5S\"")),
                parse(VALID.replace("\"base\":\"PT5S\"", "\"a.b\":2,\"base\":\"PT5S\"")),
            ),
        )
        val long = AutotestReplayFile.firstDifference(a, parse(VALID.replace("\"step\":3}", "\"step\":\"${"x".repeat(100_000)}\"}")))
        assertTrue(long != null && long.length < 600 && long.endsWith("…"), "The difference is not bounded: ${long?.length}")
    }

    /**
     * 解析一份內容。
     *
     * @param text 內容。
     * @return JSON 物件。
     */
    private fun parse(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

    private companion object {
        /** 規則。 */
        const val RULE = "mahjongcraft:riichi"

        /** 座位數。 */
        const val SEATS = 4

        /** 合法的內容：一局 20 筆交易。 */
        val VALID: String = AutotestReplayFixture.text(RULE, 0, SEATS)
    }
}
