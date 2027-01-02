package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientResultEvent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.markerReceipt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.ExpectedRoundResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultKindDto
import net.minecraft.client.multiplayer.ClientPacketListener
import sun.misc.Unsafe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 客戶端結果紀錄的判斷：[markerReceipt] 找標記，[ExpectedRoundResult] 確認標記之前正好是那一筆流局結算。 */
class AutotestClientResultClassificationTest {
    init {
        MinecraftTestBootstrap.ensure()
    }

    /** 案例開始時的連線。 */
    private val connection = allocate()

    /** 另一條連線。 */
    private val otherConnection = allocate()

    /** 伺服器送出的標記。 */
    private val sent = AutotestMarker(runId = "run", sequence = 3)

    /** 伺服器收下的局結算。 */
    private val key = RoundResultKey(ResultMatchKey(loadGeneration = 1, matchId = Uuid.random()), sequence = 0)

    /** 場地。 */
    private val gameId = Uuid.random().toString()

    /** 預期的流局結算。 */
    private val expected = ExpectedRoundResult(key = key, connection = connection, gameId = gameId, reasonId = REASON_ID)

    /**
     * 一筆局結算正文。
     *
     * @param pairedKey 配對到的身分。
     * @param venue 正文的場地。
     * @param kind 正文的結算種類。
     * @param outcomeId 正文的結果識別碼。
     * @return 事件。
     */
    private fun body(
        pairedKey: RoundResultKey? = key,
        venue: String = gameId,
        kind: RoundResultKindDto = RoundResultKindDto.DRAW,
        outcomeId: String = REASON_ID,
    ) = AutotestClientResultEvent.Body(connection = connection, key = pairedKey, gameId = venue, kind = kind, outcomeId = outcomeId)

    /** 正確的身分、正文與聊天訊息。 */
    private val shown = listOf(
        AutotestClientResultEvent.Identity(connection, key),
        body(),
        AutotestClientResultEvent.Line(connection, key),
    )

    /** 還沒收到標記時繼續等；收到送出的標記時交出它之前的事件。 */
    @Test
    fun `the sent marker completes the wait with the events before it`() {
        assertIs<AutotestWaitOutcome.Pending>(markerReceipt(shown, sent, connection))

        val received = markerReceipt(shown + AutotestClientResultEvent.Marker(connection, sent), sent, connection)
        assertEquals(shown, assertIs<AutotestWaitOutcome.Ready<List<AutotestClientResultEvent>>>(received).value)
    }

    /** 第一個標記是別次執行、別的序號或在別的連線上時失敗，不繼續等。 */
    @Test
    fun `an unexpected first marker fails the wait`() {
        val wrongRun = AutotestClientResultEvent.Marker(connection, sent.copy(runId = "other"))
        val wrongSequence = AutotestClientResultEvent.Marker(connection, sent.copy(sequence = sent.sequence + 1))
        val otherLine = AutotestClientResultEvent.Marker(otherConnection, sent)

        for (marker in listOf(wrongRun, wrongSequence, otherLine)) {
            assertIs<AutotestWaitOutcome.Failed>(markerReceipt(listOf(marker, AutotestClientResultEvent.Marker(connection, sent)), sent, connection), marker.toString())
        }
    }

    /** 正好是那一筆的身分、正文與聊天訊息時符合。 */
    @Test
    fun `the expected round result matches`() {
        assertTrue(expected.matches(shown))
    }

    /** 正文屬於別的場地、是和牌、理由不同或沒有配對時不符合。 */
    @Test
    fun `a body of another venue, kind or reason does not match`() {
        val bodies = listOf(
            body(venue = Uuid.random().toString()),
            body(kind = RoundResultKindDto.WIN),
            body(outcomeId = "mahjongcraft:other_reason"),
            body(pairedKey = null),
        )
        for (wrong in bodies) {
            assertFalse(expected.matches(listOf(shown[0], wrong, shown[2])), wrong.toString())
        }
    }

    /** 少了或多了事件、順序不同、在別的連線上時不符合。 */
    @Test
    fun `missing, extra, reordered or foreign events do not match`() {
        assertFalse(expected.matches(shown.take(2)), "No line")
        assertFalse(expected.matches(shown + shown[2]), "An extra line")
        assertFalse(expected.matches(listOf(shown[1], shown[0], shown[2])), "Body before identity")
        assertFalse(expected.matches(listOf(AutotestClientResultEvent.Identity(otherConnection, key), shown[1], shown[2])), "Another connection")
        assertFalse(expected.matches(emptyList()))
    }

    /** 測試用的常數與建立連線物件的方式所在的伴生物件。 */
    private companion object {
        /** 流局理由。 */
        const val REASON_ID = "mahjongcraft:exhaustive_draw"

        /**
         * 建立一個不經過建構子的連線物件，只用來比較物件身分。
         *
         * @return 連線物件。
         */
        fun allocate(): ClientPacketListener {
            val unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe
            return unsafe.allocateInstance(ClientPacketListener::class.java) as ClientPacketListener
        }
    }
}
