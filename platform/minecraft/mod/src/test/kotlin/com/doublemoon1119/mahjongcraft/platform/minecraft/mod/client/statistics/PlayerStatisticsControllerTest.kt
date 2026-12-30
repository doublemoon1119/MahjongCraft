package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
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
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds

/** 驗證對局數據畫面的查詢：條件改變、過期回覆、失敗與連線切換。 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerStatisticsControllerTest {
    private val sent = mutableListOf<PlayerStatisticsRequestDto>()
    private val settings = ClientHistoryQuerySettings()

    /** 第一次不指定規則，之後沿用伺服器選的規則。 */
    @Test
    fun `the rule chosen by the server is kept`() = runTest {
        val fixture = Fixture(this)
        fixture.controller.refresh()
        runCurrent()
        assertNull(sent.single().ruleModuleId)
        assertNull(sent.single().recentMatchLimit)

        fixture.reply(RULE)
        assertEquals(HistoryBrowseStatus.Ready, fixture.controller.state.status)
        fixture.controller.select(fixture.controller.state.conditions.copy(recentOnly = true))
        advanceTimeBy(settings.minimumInterval.value)
        runCurrent()

        assertEquals(RULE, sent.last().ruleModuleId)
        assertEquals(PlayerStatisticsConditions.RECENT_MATCH_LIMIT, sent.last().recentMatchLimit)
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
        assertEquals(StatisticsHumanFilterDto.HUMANS_ONLY, sent.last().humans)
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

    /**
     * 以測試時間建立的查詢與畫面狀態。
     *
     * @property scope 測試作用域。
     */
    private inner class Fixture(private val scope: TestScope) {
        val query = ClientPlayerStatisticsQuery(sender = { sent += it }, settings = settings, now = { scope.currentTime.milliseconds })
        val controller = PlayerStatisticsController(query = query, scope = scope)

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
        playedRuleModuleIds = listOfNotNull(rule),
        ruleModuleId = rule,
        statistics = null,
        importInProgress = false,
    )

    private companion object {
        /** 規則模組 ID。 */
        const val RULE = "test:rule"
    }
}
