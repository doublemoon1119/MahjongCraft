package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.ResultNamePlayerDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.ResultNamesPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPlayerDto
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import io.netty.buffer.Unpooled
import kotlinx.serialization.KSerializer
import net.minecraft.network.FriendlyByteBuf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

/**
 * 結果頻道與局結算身分頻道的封包與已提交的標準範例逐位元組一致，範例也能讀回原本的內容。
 *
 * - 結果封包：載入代數、場次 UUID，再接正文 JSON 字串（長度前綴與 UTF-8）。
 * - 局結算身分：載入代數、場次 UUID 與局序號。
 */
class ResultFrameFormatSampleTest {
    /** 線路序列化設定，登記全部內建規則。 */
    private val json = bundledNetworkJson()

    /** 對局結果封包與範例一致。 */
    @Test
    fun `a match result frame matches its sample`() {
        val value = MatchResultPayloadDto(
            gameId = VENUE_ID.toString(),
            players = listOf(
                MatchResultPlayerDto(playerId = HUMAN_ID.toString(), isAi = false, finalScore = 43_000, rank = 1),
                MatchResultPlayerDto(playerId = AI_ID.toString(), isAi = true, finalScore = -7_000, rank = 2),
            ),
        )
        assertFrameSample("samples/match-result.bin", MatchResultPayloadDto.serializer(), value, MatchResultPayloadDto.MAX_BYTES)
    }

    /** 結果名稱封包與範例一致，含有翻譯鍵與只有顯示名稱的兩種玩家。 */
    @Test
    fun `a result names frame matches its sample`() {
        val value = ResultNamesPayload(
            aiPlayerIds = listOf(AI_ID.toString()),
            players = listOf(
                ResultNamePlayerDto(playerId = HUMAN_ID.toString(), characterId = "", nameKey = null, displayName = "Steve"),
                ResultNamePlayerDto(playerId = AI_ID.toString(), characterId = "mahjongcraft:default", nameKey = "character.mahjongcraft.default", displayName = null),
            ),
        )
        assertFrameSample("samples/result-names.bin", ResultNamesPayload.serializer(), value, ResultNamesPayload.MAX_BYTES)
    }

    /** 局結算身分封包與範例一致。 */
    @Test
    fun `a round result identity matches its sample`() {
        val key = RoundResultKey(MATCH, sequence = 3)
        FormatContractFiles.assertBytes("samples/round-result-identity.bin", bytes(encodeRoundResultIdentity(key)))

        assertEquals(key, readRoundResultIdentity(committed("samples/round-result-identity.bin")))
    }

    /**
     * 比對一個結果封包，並確認範例讀回的場次身分與正文都與原本相同。
     *
     * @param path 範例位置。
     * @param serializer 正文的序列化契約。
     * @param value 正文。
     * @param maxPayloadBytes 正文上限。
     */
    private fun <T> assertFrameSample(path: String, serializer: KSerializer<T>, value: T, maxPayloadBytes: Int) {
        val frame = assertNotNull(encodeResultFrame(MATCH, json.encodeToString(serializer, value), maxPayloadBytes))
        FormatContractFiles.assertBytes(path, bytes(frame))

        val (key, body) = assertNotNull(readResultFrame(committed(path), maxPayloadBytes))
        assertEquals(MATCH, key)
        assertEquals(value, json.decodeFromString(serializer, body))
    }

    /**
     * 取出封包內容的位元組，不移動讀取位置。
     *
     * @param buf 封包內容。
     * @return 可讀的位元組。
     */
    private fun bytes(buf: FriendlyByteBuf): ByteArray = ByteArray(buf.readableBytes()).also { buf.getBytes(buf.readerIndex(), it) }

    /**
     * 把已提交的範例包成封包內容。
     *
     * @param path 範例位置。
     * @return 封包內容。
     */
    private fun committed(path: String): FriendlyByteBuf = FriendlyByteBuf(Unpooled.wrappedBuffer(FormatContractFiles.read(path)))

    private companion object {
        /** 範例的場次身分。 */
        val MATCH: ResultMatchKey = ResultMatchKey(loadGeneration = 7, matchId = Uuid.parse("00000000-0000-0000-0000-000000000001"))

        /** 範例的場地。 */
        val VENUE_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000002")

        /** 範例的真人玩家。 */
        val HUMAN_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000003")

        /** 範例的 AI 玩家。 */
        val AI_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000004")
    }
}
