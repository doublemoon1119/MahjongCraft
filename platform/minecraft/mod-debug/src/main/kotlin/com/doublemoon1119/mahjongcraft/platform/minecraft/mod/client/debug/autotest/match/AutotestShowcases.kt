package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity

/**
 * 等展示演到指定的刻數。展示舞台提早消失時以失敗結束。
 *
 * @param showcase 展示舞台。
 * @param tick 從展示開始算起的刻數。
 * @return 演到時為 true。結果已記為一項檢查。
 */
internal suspend fun AutotestContext.awaitShowcaseTick(showcase: WinCelebrationShowcaseEntity, tick: Long): Boolean = awaitCheck(
    name = "The showcase reaches tick $tick",
    operation = "showcase tick $tick",
) {
    when {
        showcase.isRemoved -> AutotestWaitOutcome.Failed("The showcase stage disappeared")
        showcase.elapsedTicks(0f) >= tick -> AutotestWaitOutcome.Ready(Unit)
        else -> AutotestWaitOutcome.Pending("At tick ${showcase.elapsedTicks(0f)}")
    }
} != null
