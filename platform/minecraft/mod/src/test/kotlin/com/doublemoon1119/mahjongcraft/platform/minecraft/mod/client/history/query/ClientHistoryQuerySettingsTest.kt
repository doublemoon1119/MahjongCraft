package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryListRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRuleSettingsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySummaryRequestDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftHistoryConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryQuerySettingsPayload
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.milliseconds

/** 驗證伺服器公布的歷史查詢間隔邊界與工作階段清理。 */
class ClientHistoryQuerySettingsTest {
    /** 合法值會套用，超出共用邊界的值會保留原本設定。 */
    @Test
    fun `test apply accepts valid value and ignores invalid values`() {
        val settings = ClientHistoryQuerySettings()
        settings.apply(HistoryQuerySettingsPayload(500.milliseconds))
        assertEquals(500.milliseconds, settings.minimumInterval.value)

        settings.apply(HistoryQuerySettingsPayload(MinecraftHistoryConfig.MIN_QUERY_MINIMUM_INTERVAL - 1.milliseconds))
        assertEquals(500.milliseconds, settings.minimumInterval.value)
        settings.apply(HistoryQuerySettingsPayload(MinecraftHistoryConfig.MAX_QUERY_MINIMUM_INTERVAL + 1.milliseconds))
        assertEquals(500.milliseconds, settings.minimumInterval.value)
    }

    /** reset 會恢復與伺服器設定共享的預設間隔。 */
    @Test
    fun `test reset restores default interval`() {
        val settings = ClientHistoryQuerySettings()
        settings.apply(HistoryQuerySettingsPayload(500.milliseconds))
        settings.reset()

        assertEquals(
            expected = MinecraftHistoryConfig.DEFAULT_QUERY_MINIMUM_INTERVAL,
            actual = settings.minimumInterval.value,
        )
    }

    /** 協調器 clear 會清除要求並恢復查詢間隔預設值。 */
    @Test
    fun `test coordinator clear resets settings`() {
        val settings = ClientHistoryQuerySettings()
        settings.apply(HistoryQuerySettingsPayload(500.milliseconds))
        val coordinator = ClientHistoryQueryCoordinator(
            sender = object : HistoryQuerySender {
                /** 設定清理測試不送出清單查詢。 */
                override fun sendList(request: HistoryListRequestDto) = Unit

                /** 設定清理測試不送出摘要查詢。 */
                override fun sendSummary(request: HistorySummaryRequestDto) = Unit

                /** 設定清理測試不送出規則設定查詢。 */
                override fun sendRuleSettings(request: HistoryRuleSettingsRequestDto) = Unit

                /**
                 * 設定測試不執行實際事件查詢。
                 *
                 * @param request 單局事件要求。
                 */
                override fun sendRoundEvents(request: HistoryRoundEventsRequestDto) = Unit

                /**
                 * 設定測試不執行實際牌面查詢。
                 *
                 * @param request 單局牌面要求。
                 */
                override fun sendRoundState(request: HistoryRoundStateRequestDto) = Unit
            },
            settings = settings,
        )

        coordinator.clear()

        assertIs<ClientHistoryQueryState.Idle>(coordinator.state.value)
        assertEquals(
            expected = MinecraftHistoryConfig.DEFAULT_QUERY_MINIMUM_INTERVAL,
            actual = settings.minimumInterval.value,
        )
    }
}
