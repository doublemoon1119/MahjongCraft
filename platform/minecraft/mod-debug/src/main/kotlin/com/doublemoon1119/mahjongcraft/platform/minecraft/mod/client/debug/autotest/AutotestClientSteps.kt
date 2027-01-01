package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestAccelerationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestBackgroundsStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestCaptureStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestConnectionStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestEnterWorldStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestHistoryFixturesStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestItemsStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestModListStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestOfflinePauseStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestReopenWorldsStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestResourcesStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestSaveStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestScreensStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestServerConfigStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestStopTimeoutStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestThemePreviewStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestThemesStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment.AutotestWorldSimulationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestClosedKanWinStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestCrowdedLateRoundStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestDealerFlowerStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestFlowerWinShowcaseStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestGuobiaoOpeningStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestHandOrderArrivalStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestHongKongOpeningStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestMaidStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestMatchSettlementReloadStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestMatchSwitchStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestMouseModeProjectionStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestMouseModeSettlementStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestMouseModeSpectateStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestMouseModeStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestOpeningRetirementStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestPlayStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestReplayStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestResultChatStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestRoomWatchStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestScoreChangeStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestSichuanContinuingWinStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestSichuanOpeningStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestStatisticsStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestTableStatusStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestTableStatusThemeStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestUnsortedHandSortStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.presentation.AutotestDrawPresentationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.presentation.AutotestPresentationsStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.presentation.AutotestWinPresentationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestCommandsStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestNorthSecondRowStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestObjectInfoStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestRoomInvitationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestRoomSettingsStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestScenarioStressStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestScenesStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestTableOverlapStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestTablePresentationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestTableReplacementStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestTableStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table.AutotestWallFailureStep

/** 用戶端自動測試的全部步驟，依執行順序。第一個步驟建立並進入測試世界；最後一個步驟離開它，改開其他新建的世界。 */
internal val autotestClientSteps: List<AutotestStep> = buildList {
    add(AutotestEnterWorldStep)
    add(AutotestAccelerationStep)
    add(AutotestCaptureStep)
    add(AutotestResourcesStep)
    add(AutotestItemsStep)
    add(AutotestScreensStep)
    add(AutotestModListStep)
    add(AutotestServerConfigStep)
    add(AutotestPresentationsStep)
    add(AutotestBackgroundsStep)
    add(AutotestThemesStep)
    add(AutotestThemePreviewStep)
    add(AutotestTableStep)
    add(AutotestObjectInfoStep)
    add(AutotestScenesStep)
    add(AutotestSaveStep)
    add(AutotestStopTimeoutStep)
    add(AutotestWorldSimulationStep)
    add(AutotestPlayStep)
    add(AutotestResultChatStep)
    add(AutotestMaidStep)
    add(AutotestMatchSettlementReloadStep)
    add(AutotestMatchSwitchStep)
    add(AutotestWallFailureStep)
    add(AutotestOpeningRetirementStep)
    add(AutotestTablePresentationStep)
    add(AutotestWinPresentationStep)
    add(AutotestHistoryFixturesStep)
    add(AutotestDrawPresentationStep)
    add(AutotestHandOrderArrivalStep)
    add(AutotestScenarioStressStep)
    add(AutotestCommandsStep)
    add(AutotestRoomInvitationStep)
    add(AutotestRoomSettingsStep)
    add(AutotestTableStatusStep)
    add(AutotestTableStatusThemeStep)
    add(AutotestMouseModeStep)
    add(AutotestMouseModeSettlementStep)
    add(AutotestMouseModeProjectionStep)
    add(AutotestMouseModeSpectateStep)
    add(AutotestRoomWatchStep)
    add(AutotestDealerFlowerStep)
    add(AutotestUnsortedHandSortStep)
    add(AutotestFlowerWinShowcaseStep)
    add(AutotestScoreChangeStep)
    add(AutotestClosedKanWinStep)
    add(AutotestCrowdedLateRoundStep)
    add(AutotestSichuanOpeningStep)
    add(AutotestSichuanContinuingWinStep)
    add(AutotestGuobiaoOpeningStep)
    add(AutotestHongKongOpeningStep)
    add(AutotestReplayStep)
    add(AutotestStatisticsStep)
    add(AutotestOfflinePauseStep)
    add(AutotestNorthSecondRowStep)
    add(AutotestConnectionStep)
    add(AutotestTableReplacementStep)
    add(AutotestTableOverlapStep)
    add(AutotestReopenWorldsStep)
}
