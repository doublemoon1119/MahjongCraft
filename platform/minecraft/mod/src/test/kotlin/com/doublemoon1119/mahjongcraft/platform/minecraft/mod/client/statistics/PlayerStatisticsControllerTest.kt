package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsAccessDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayerRowDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingResponseDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseFailure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryQuerySettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證對局數據畫面的查詢：條件改變、過期回覆、失敗與連線切換。 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerStatisticsControllerTest {
    private val sent = mutableListOf<PlayerStatisticsRequestDto>()
    private val sentSharing = mutableListOf<StatisticsSharingRequestDto>()
    private val sentPlayers = mutableListOf<StatisticsPlayersRequestDto>()
    private val settings = ClientHistoryQuerySettings()
    private val sender = object : PlayerStatisticsSender {
        override fun send(request: PlayerStatisticsRequestDto) {
            sent += request
        }

        override fun send(request: StatisticsSharingRequestDto) {
            sentSharing += request
        }

        override fun send(request: StatisticsPlayersRequestDto) {
            sentPlayers += request
        }
    }

    /** 第一次不指定規則，之後沿用伺服器選的規則。 */
    @Test
    fun `the rule chosen by the server is kept`() = runTest {
        val fixture = Fixture(this)
        fixture.controller.refresh()
        runCurrent()
        assertNull(sent.single().conditions.ruleModuleId)
        assertNull(sent.single().conditions.recentMatchLimit)

        fixture.reply(RULE)
        assertEquals(HistoryBrowseStatus.Ready, fixture.controller.state.status)
        fixture.controller.select(fixture.controller.state.conditions.copy(recentOnly = true))
        advanceTimeBy(settings.minimumInterval.value)
        runCurrent()

        assertEquals(RULE, sent.last().conditions.ruleModuleId)
        assertEquals(PlayerStatisticsConditions.RECENT_MATCH_LIMIT, sent.last().conditions.recentMatchLimit)
        fixture.reply(RULE)
    }

    /** 查詢途中改變條件時不顯示舊條件的結果，等間隔過後以最新的條件再查詢一次。 */
    @Test
    fun `changing conditions while loading queries the latest ones`() = runTest {
        val fixture = Fixture(this)
        fixture.controller.refresh()
        runCurrent()
        fixture.controller.select(PlayerStatisticsConditions(RULE, StatisticsHumanFilterDto.WITH_OTHER_PLAYERS))
        fixture.controller.select(PlayerStatisticsConditions(RULE, StatisticsHumanFilterDto.HUMANS_ONLY))
        fixture.reply(RULE)
        assertEquals(HistoryBrowseStatus.Loading, fixture.controller.state.status)
        assertEquals(1, sent.size)

        advanceTimeBy(settings.minimumInterval.value)
        runCurrent()
        assertEquals(StatisticsHumanFilterDto.HUMANS_ONLY, sent.last().conditions.humans)
        fixture.reply(RULE)

        assertEquals(2, sent.size)
        assertEquals(HistoryBrowseStatus.Ready, fixture.controller.state.status)
    }

    /** 錯誤碼、逾時與切換連線都結束等待並顯示原因；不是這次查詢的回覆不影響結果。 */
    @Test
    fun `failures end the query`() = runTest {
        val fixture = Fixture(this)
        fixture.controller.refresh()
        runCurrent()
        fixture.query.apply(response(requestId = "another", rule = RULE))
        runCurrent()
        assertEquals(HistoryBrowseStatus.Loading, fixture.controller.state.status)
        fixture.query.apply(response(requestId = sent.last().requestId, rule = null).copy(errorCode = HistoryQueryErrorCodeDto.NOT_AVAILABLE))
        runCurrent()
        assertEquals(HistoryBrowseStatus.Failed(HistoryBrowseFailure.NOT_AVAILABLE), fixture.controller.state.status)

        assertEquals(PlayerStatisticsConditions(), fixture.controller.state.conditions)

        fixture.controller.refresh()
        advanceTimeBy(settings.minimumInterval.value + HistoryBrowseTiming.responseTimeout)
        runCurrent()
        assertEquals(HistoryBrowseStatus.Failed(HistoryBrowseFailure.CLIENT_TIMEOUT), fixture.controller.state.status)

        fixture.controller.refresh()
        advanceTimeBy(settings.minimumInterval.value)
        runCurrent()
        fixture.query.clear()
        runCurrent()
        assertEquals(HistoryBrowseStatus.Failed(HistoryBrowseFailure.DISCONNECTED), fixture.controller.state.status)
    }

    /** 換條件失敗時保留原來的內容，條件也回到這份內容的條件。 */
    @Test
    fun `a failed change keeps the shown content and its conditions`() = runTest {
        val fixture = Fixture(this)
        fixture.controller.refresh()
        runCurrent()
        fixture.reply(RULE)
        val shown = fixture.controller.state

        fixture.controller.select(shown.conditions.copy(recentOnly = true))
        advanceTimeBy(settings.minimumInterval.value)
        runCurrent()
        fixture.query.apply(response(requestId = sent.last().requestId, rule = null).copy(errorCode = HistoryQueryErrorCodeDto.NOT_AVAILABLE))
        runCurrent()

        assertEquals(shown.copy(status = HistoryBrowseStatus.Failed(HistoryBrowseFailure.NOT_AVAILABLE)), fixture.controller.state)
    }

    /** 等待送出途中，或改變條件後切換連線時，不把舊畫面的要求送到新的伺服器。 */
    @Test
    fun `a request never reaches the next connection`() = runTest {
        val fixture = Fixture(this)
        fixture.controller.refresh()
        runCurrent()
        fixture.reply(RULE)
        fixture.controller.select(fixture.controller.state.conditions.copy(recentOnly = true))
        assertTrue(fixture.controller.showsPreviousConditions)
        runCurrent()
        fixture.query.clear()
        advanceTimeBy(settings.minimumInterval.value * 2)
        runCurrent()
        assertEquals(1, sent.size)
        assertEquals(HistoryBrowseStatus.Failed(HistoryBrowseFailure.DISCONNECTED), fixture.controller.state.status)
        assertFalse(fixture.controller.showsPreviousConditions)

        fixture.controller.refresh()
        advanceTimeBy(settings.minimumInterval.value)
        runCurrent()
        fixture.controller.select(fixture.controller.state.conditions.copy(recentOnly = true))
        fixture.query.clear()
        advanceTimeBy(settings.minimumInterval.value * 2)
        runCurrent()
        assertEquals(2, sent.size)
    }

    /** 分享送出目前的條件，並以本機時間倒數有效時間與間隔。 */
    @Test
    fun `sharing sends the shown conditions and counts down`() = runTest {
        val fixture = Fixture(this)
        fixture.controller.refresh()
        runCurrent()
        fixture.reply(RULE)
        fixture.controller.select(fixture.controller.state.conditions.copy(recentOnly = true))
        advanceTimeBy(settings.minimumInterval.value)
        runCurrent()
        fixture.reply(RULE)

        fixture.controller.changeSharing(StatisticsSharingActionDto.SHARE)
        fixture.controller.changeSharing(StatisticsSharingActionDto.STOP_SHARING)
        advanceTimeBy(settings.minimumInterval.value)
        runCurrent()
        val request = sentSharing.single()
        assertEquals(StatisticsSharingActionDto.SHARE, request.action)
        assertEquals(fixture.controller.state.conditions.toDto(), request.conditions)
        assertTrue(fixture.controller.state.isChangingSharing)

        fixture.query.apply(StatisticsSharingResponseDto(request.requestId, errorCode = null, sharing = sharing().copy(shareRemainingMillis = 60_000L, shareCooldownMillis = 10_000L)))
        runCurrent()
        val sharing = assertNotNull(fixture.controller.state.sharing)
        assertFalse(fixture.controller.state.isChangingSharing)
        assertEquals(60.seconds, sharing.remaining(currentTime.milliseconds))
        assertEquals(10, sharing.cooldownSeconds(currentTime.milliseconds))
        assertEquals(1, sharing.cooldownSeconds(currentTime.milliseconds + 9100.milliseconds))
        assertEquals(0, sharing.cooldownSeconds(currentTime.milliseconds + 10.seconds))
        assertNull(sharing.remaining(currentTime.milliseconds + 60.seconds))
    }

    /** 不能再查看其他玩家時保留內容，之後不再查詢。 */
    @Test
    fun `losing access keeps the content and stops querying`() = runTest {
        val playerId = Uuid.random()
        val fixture = Fixture(this, playerId)
        fixture.controller.refresh()
        runCurrent()
        assertEquals(playerId.toString(), sent.single().playerId)
        fixture.reply(RULE)
        val shown = fixture.controller.state

        fixture.controller.refresh()
        advanceTimeBy(settings.minimumInterval.value)
        runCurrent()
        fixture.query.apply(response(requestId = sent.last().requestId, rule = null).copy(errorCode = HistoryQueryErrorCodeDto.ACCESS_DENIED))
        runCurrent()
        assertTrue(fixture.controller.state.accessLost)
        assertEquals(shown.response, fixture.controller.state.response)

        fixture.controller.refresh()
        fixture.controller.select(shown.conditions.copy(recentOnly = true))
        advanceTimeBy(settings.minimumInterval.value)
        runCurrent()
        assertEquals(2, sent.size)
        assertEquals(shown.conditions, fixture.controller.state.conditions)
    }

    /** 連續輸入時只以最新的文字再查詢一次，中間的結果不顯示。 */
    @Test
    fun `the player list shows the latest search`() = runTest {
        val fixture = Fixture(this)
        val players = StatisticsPlayersController(query = fixture.query, scope = this)
        players.search("")
        runCurrent()
        listOf("A", "Al", "Alex").forEach(players::search)
        fixture.query.apply(StatisticsPlayersResponseDto(sentPlayers.single().requestId, errorCode = null, players = listOf(row("Steve"))))
        advanceTimeBy(settings.minimumInterval.value)
        runCurrent()
        assertEquals(HistoryBrowseStatus.Loading, players.status)
        assertEquals(listOf("", "Alex"), sentPlayers.map { it.nameQuery })

        fixture.query.apply(StatisticsPlayersResponseDto(sentPlayers.last().requestId, errorCode = null, players = listOf(row("Alex"))))
        runCurrent()
        assertEquals(HistoryBrowseStatus.Ready, players.status)
        assertEquals(listOf("Alex"), players.players.map { it.name })
    }

    /**
     * 以測試時間建立的查詢與畫面狀態。
     *
     * @property scope 測試作用域。
     * @param playerId 查看的其他玩家。查看自己時為 null。
     */
    private inner class Fixture(private val scope: TestScope, playerId: Uuid? = null) {
        val query = ClientPlayerStatisticsQuery(sender = sender, now = { scope.currentTime.milliseconds })
        val controller = PlayerStatisticsController(query = query, scope = scope, playerId = playerId)

        /**
         * 回覆最近送出的查詢。
         *
         * @param rule 伺服器選的規則。
         */
        fun reply(rule: String) {
            query.apply(response(requestId = sent.last().requestId, rule = rule))
            scope.runCurrent()
        }
    }

    /**
     * 建立沒有對局數據內容的成功回覆。
     *
     * @param requestId 配對識別碼。
     * @param rule 規則。
     * @return 回覆。
     */
    private fun response(requestId: String, rule: String?) = PlayerStatisticsResponseDto(
        requestId = requestId,
        errorCode = null,
        playerName = "Steve",
        access = StatisticsAccessDto.OWN,
        playedRuleModuleIds = listOfNotNull(rule),
        ruleModuleId = rule,
        statistics = null,
        importInProgress = false,
        recordingEnabled = true,
        sharing = sharing(),
    )

    /** @return 沒有公開也沒有分享的狀態。 */
    private fun sharing() = StatisticsSharingDto(
        isPublic = false,
        sharingEnabled = true,
        shareRemainingMillis = null,
        shareDurationMillis = 600_000L,
        shareCooldownMillis = 0L,
    )

    /**
     * 建立一位公開的線上玩家。
     *
     * @param name 玩家名稱。
     * @return 清單的一列。
     */
    private fun row(name: String) = StatisticsPlayerRowDto(playerId = Uuid.random().toString(), name = name, isOnline = true, access = StatisticsAccessDto.PUBLIC, hasMatches = true)

    private companion object {
        /** 規則模組 ID。 */
        const val RULE = "test:rule"
    }
}
