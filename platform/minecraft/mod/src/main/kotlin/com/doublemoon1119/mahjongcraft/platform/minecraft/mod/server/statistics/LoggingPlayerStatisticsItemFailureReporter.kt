package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import java.util.concurrent.ConcurrentHashMap

/** 把統計項目的判斷失敗記成 warn。每個規則的每個項目只記第一次，避免補算大量牌譜時重複。 */
class LoggingPlayerStatisticsItemFailureReporter : PlayerStatisticsItemFailureReporter {
    /** 統計項目判斷失敗的專用 logger。 */
    private val logger = mahjongCraftLogger(LoggingPlayerStatisticsItemFailureReporter::class)

    /** 已經記錄過的規則模組 ID 與項目 ID。 */
    private val reported = ConcurrentHashMap.newKeySet<Pair<String, String>>()

    override fun itemFailed(ruleModuleId: String, itemId: String, cause: Throwable) {
        if (reported.add(ruleModuleId to itemId)) logger.warn("Player statistics item failed rule={} item={}; further failures of this item are not logged", ruleModuleId, itemId, cause)
    }
}
