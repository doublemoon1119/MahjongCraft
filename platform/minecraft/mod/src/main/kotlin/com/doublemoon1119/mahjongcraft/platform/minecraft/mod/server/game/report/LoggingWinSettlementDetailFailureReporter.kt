package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report

import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlin.uuid.Uuid

/** 把和牌詳情解析失敗記成 warn。對局照常進行，只有詳情改用空清單。 */
class LoggingWinSettlementDetailFailureReporter : WinSettlementDetailFailureReporter {
    /** 詳情解析失敗的專用 logger。 */
    private val logger = mahjongCraftLogger(LoggingWinSettlementDetailFailureReporter::class)

    override fun detailsFailed(ruleModuleId: String, winnerId: Uuid?, cause: Throwable) {
        logger.warn("Win settlement details failed rule={} winnerId={}", ruleModuleId, winnerId, cause)
    }
}
