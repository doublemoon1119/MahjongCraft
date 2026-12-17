package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.ResultNamesPayload
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證客戶端把局結算的兩包配成一筆、擋住重送，並以收包連線隔離狀態。 */
class ClientResultInboxTest {
    /** 一條連線。 */
    private val connection = Any()

    /** 一場對局。 */
    private val match = ResultMatchKey(loadGeneration = 1, matchId = Uuid.random())

    /** 身分包之後的正文配成一筆，配對後清掉身分。 */
    @Test
    fun `a body pairs with the identity just before it once`() {
        val inbox = ClientResultInbox()

        inbox.receiveRoundIdentity(connection, round(0))

        assertEquals(round(0), inbox.receiveRoundBody(connection))
        assertNull(inbox.receiveRoundBody(connection))
    }

    /** 沒有身分的正文丟棄。 */
    @Test
    fun `a body without an identity is dropped`() {
        assertNull(ClientResultInbox().receiveRoundBody(connection))
    }

    /** 只到身分包的一筆被下一筆的身分取代，正文配到新的身分。 */
    @Test
    fun `an unpaired identity is replaced by the next one`() {
        val inbox = ClientResultInbox()

        inbox.receiveRoundIdentity(connection, round(0))
        inbox.receiveRoundIdentity(connection, round(1))

        assertEquals(round(1), inbox.receiveRoundBody(connection))
    }

    /** 同一場已印過的序號再到時不印，正文仍取走身分。 */
    @Test
    fun `a resent round is not printed again`() {
        val inbox = ClientResultInbox()
        inbox.receiveRoundIdentity(connection, round(0))
        inbox.receiveRoundBody(connection)
        inbox.receiveRoundIdentity(connection, round(1))
        inbox.receiveRoundBody(connection)

        inbox.receiveRoundIdentity(connection, round(1))
        assertNull(inbox.receiveRoundBody(connection))
        inbox.receiveRoundIdentity(connection, round(0))
        assertNull(inbox.receiveRoundBody(connection))

        assertNull(inbox.receiveRoundBody(connection))
    }

    /** 讀檔後同一場從序號 0 重新編號，新的載入代數視為不同的場次身分。 */
    @Test
    fun `a new load generation starts the same match over`() {
        val inbox = ClientResultInbox()
        inbox.receiveRoundIdentity(connection, round(3))
        inbox.receiveRoundBody(connection)
        val reloaded = RoundResultKey(match.copy(loadGeneration = 2), sequence = 0)

        inbox.receiveRoundIdentity(connection, reloaded)

        assertEquals(reloaded, inbox.receiveRoundBody(connection))
    }

    /** 終局同一場只印一次。 */
    @Test
    fun `a match result prints once`() {
        val inbox = ClientResultInbox()

        assertTrue(inbox.receiveMatch(connection, match))
        assertFalse(inbox.receiveMatch(connection, match))
        assertTrue(inbox.receiveMatch(connection, match.copy(loadGeneration = 2)))
    }

    /** 另一條連線的封包先清掉舊連線的待配對身分、去重紀錄與名稱描述。 */
    @Test
    fun `a packet from another connection resets everything`() {
        val inbox = ClientResultInbox()
        inbox.receiveNames(connection, match, names())
        inbox.receiveMatch(connection, match)
        inbox.receiveRoundIdentity(connection, round(0))
        val next = Any()

        assertNull(inbox.receiveRoundBody(next))
        assertNull(inbox.names(match))
        assertTrue(inbox.receiveMatch(next, match))
        inbox.receiveRoundIdentity(next, round(0))
        assertEquals(round(0), inbox.receiveRoundBody(next))
    }

    /** 清除後狀態全部消失，下一條連線從頭開始。 */
    @Test
    fun `clear forgets everything`() {
        val inbox = ClientResultInbox()
        inbox.receiveNames(connection, match, names())
        inbox.receiveMatch(connection, match)
        inbox.receiveRoundIdentity(connection, round(0))

        inbox.clear()

        assertNull(inbox.names(match))
        assertNull(inbox.receiveRoundBody(connection))
        assertTrue(inbox.receiveMatch(connection, match))
    }

    /** 名稱描述與去重紀錄各保留最近的場數，最舊的先淘汰。 */
    @Test
    fun `only the most recent matches are kept`() {
        val inbox = ClientResultInbox()
        val matches = List(ClientResultInbox.CAPACITY + 1) { ResultMatchKey(loadGeneration = 1, matchId = Uuid.random()) }
        matches.forEach { key ->
            inbox.receiveNames(connection, key, names())
            inbox.receiveMatch(connection, key)
            inbox.receiveRoundIdentity(connection, RoundResultKey(key, sequence = 0))
            inbox.receiveRoundBody(connection)
        }

        assertNull(inbox.names(matches.first()))
        assertNotNull(inbox.names(matches.last()))
        assertNotNull(inbox.names(matches[1]))
        assertTrue(inbox.receiveMatch(connection, matches.first()))
        inbox.receiveRoundIdentity(connection, RoundResultKey(matches.first(), sequence = 0))
        assertNotNull(inbox.receiveRoundBody(connection))
        inbox.receiveRoundIdentity(connection, RoundResultKey(matches.last(), sequence = 0))
        assertNull(inbox.receiveRoundBody(connection))
    }

    /**
     * 這場的一筆局結算身分。
     *
     * @param sequence 揭曉順序。
     * @return 局結算身分。
     */
    private fun round(sequence: Int) = RoundResultKey(match, sequence)

    /**
     * 一份名稱描述。
     *
     * @return 只有一位 AI 的描述。
     */
    private fun names() = ResultNamesPayload(aiPlayerIds = listOf(Uuid.random().toString()), players = emptyList())
}
