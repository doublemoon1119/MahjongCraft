package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestHistoryFixtureGeneration

/**
 * 在背景開始產生全部測試牌譜，不等它完成；`replay` 步驟等結果並檢查，見 [AutotestHistoryFixtureGeneration]。
 *
 * - 排在 `replay` 之前最後一個會離開世界的步驟之後：產生屬於開始時的世界，離開世界時就取消。
 * - 只開始，不檢查產生的內容。
 */
internal object AutotestHistoryFixturesStep : AutotestStep {
    override val id: String = AutotestStepIds.HISTORY_FIXTURES

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override suspend fun run(context: AutotestContext) {
        val server = context.client.singleplayerServer
        if (!context.check("An integrated server generates the history fixtures", server != null)) return
        AutotestHistoryFixtureGeneration.start(checkNotNull(server))
        context.check("The history fixtures start generating in the background", passed = true)
    }
}
