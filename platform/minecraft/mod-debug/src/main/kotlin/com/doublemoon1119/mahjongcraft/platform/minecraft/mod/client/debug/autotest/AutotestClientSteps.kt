package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestCaptureStep

/** 用戶端自動測試的全部步驟，依執行順序。第一個步驟建立並進入測試世界；最後一個步驟離開它，改開其他新建的世界。 */
internal val autotestClientSteps: List<AutotestStep> = buildList {
    add(AutotestEnterWorldStep)
    add(AutotestAccelerationStep)
    add(AutotestCaptureStep)
    add(AutotestResourcesStep)
    add(AutotestItemsStep)
    add(AutotestScreensStep)
    add(AutotestPresentationsStep)
    add(AutotestTableStep)
    add(AutotestScenesStep)
    add(AutotestSaveStep)
    add(AutotestStopTimeoutStep)
    add(AutotestWorldSimulationStep)
    add(AutotestHistoryFixturesStep)
    add(AutotestPlayStep)
    add(AutotestResultChatStep)
    add(AutotestMatchSettlementReloadStep)
    add(AutotestMatchSwitchStep)
    add(AutotestWallFailureStep)
    add(AutotestOpeningRetirementStep)
    add(AutotestTablePresentationStep)
    add(AutotestWinPresentationStep)
    add(AutotestDrawPresentationStep)
    add(AutotestHandOrderArrivalStep)
    add(AutotestScenarioStressStep)
    add(AutotestDealerFlowerStep)
    add(AutotestUnsortedHandSortStep)
    add(AutotestReplayStep)
    add(AutotestOfflinePauseStep)
    add(AutotestConnectionStep)
    add(AutotestTableReplacementStep)
    add(AutotestTableOverlapStep)
    add(AutotestReopenWorldsStep)
}
