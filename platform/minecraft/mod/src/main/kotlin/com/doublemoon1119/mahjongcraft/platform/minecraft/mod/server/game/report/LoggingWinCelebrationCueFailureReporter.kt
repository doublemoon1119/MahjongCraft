package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report

import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger

/** 把和牌展示理由解析失敗記成 warn。和牌照常演出，只是不帶展示理由。 */
class LoggingWinCelebrationCueFailureReporter : WinCelebrationCueFailureReporter {
    /** 展示理由解析失敗的專用 logger。 */
    private val logger = mahjongCraftLogger(LoggingWinCelebrationCueFailureReporter::class)

    override fun cuesFailed(ruleModuleId: String, cause: Throwable) {
        logger.warn("Win celebration cues failed rule={}", ruleModuleId, cause)
    }
}
