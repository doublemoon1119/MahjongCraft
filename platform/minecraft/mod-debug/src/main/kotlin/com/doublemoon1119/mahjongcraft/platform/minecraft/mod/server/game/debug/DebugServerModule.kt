package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

import com.doublemoon1119.mahjongcraft.flow.server.game.round.ForceEndRoundUseCase
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.WorldScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.di.modServerModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.animation.DebugAnimationCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.DebugHumanCommandLog
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.character.DebugSeatedParticipantCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.decision.DebugDecisionCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history.DebugHistoryCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history.HistoryGenerationController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDealOccupantProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDecisionTimeoutHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDecisionTimerHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDrawAttempts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugEntitySpawnFault
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugFastCountdown
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugPresentationCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugRemovedMatchClears
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugReturnToRoomGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTablePresentationGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTableTickRecorder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugWinPresentationProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression.DebugProgressionCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression.DebugRoundCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result.DebugResultMarkerEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result.DebugResultMarkers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result.MinecraftResultMarkerEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room.DebugRoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room.DebugRoomWatchCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugGameScenarioLoader
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugGameScenarioPresentationSynchronizer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugGameScenarioPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugGameScenarioRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugGameScenarioValidator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugScenarioCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugScenarioRecovery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress.DebugStressCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress.StressTestController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress.StressTestEnvironmentFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPlayerTableScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPreviewEntityLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugTilePreviewSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.text.DebugTextCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldScopeSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.HistoryGenerationRuntimeFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.RegisteredHistoryGenerationRuntimeFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixtureRuntimeFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinRoundContinuationState
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinShowcaseOverride
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentationPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugVirtualTableLayoutFactory
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module
import org.koin.plugin.module.dsl.scoped
import org.koin.plugin.module.dsl.single

/**
 * debug 工具的伺服器服務。開發環境載入本體的 Koin，依賴本體 [modServerModule] 提供的服務。
 *
 * - 根層只放指令樹、凍結的情境登錄、牌面補全支援與只依賴根層登記的無頭牌譜生成。
 * - 其餘定義屬於每次開啟的存檔，寫在 [WorldScope] 區塊；開啟時由開發工具的世界掛鉤經 [DebugWorldServices] 一次建立。
 * - [DebugWinRoundContinuationState] 由世界掛鉤的第一段建立並寫進 [WorldScopeSource]，scope 從那裡讀取同一個實例。
 */
val debugServerModule: Module = module {
    single<DebugCommand>()
    single<RegisteredHistoryGenerationRuntimeFactory>() binds arrayOf(HistoryGenerationRuntimeFactory::class, HistoryFixtureRuntimeFactory::class)
    single<DebugGameScenarioRegistry>()
    single<DebugTilePreviewSupport>()
    scope<WorldScope> {
        scoped<DebugWinRoundContinuationState> { checkNotNull(getSource<WorldScopeSource>()).prepared(DebugWinRoundContinuationState::class) }
        scoped<DebugSeatedParticipantCommand>()
        scoped<DebugAnimationCommand>()
        scoped<DebugDecisionCommand>()
        scoped<DebugHistoryCommand>()
        // 時間上限、時鐘與時間來源使用預設值。
        scoped<HistoryGenerationController> {
            HistoryGenerationController(
                writer = get(),
                runtimeFactory = get(),
                fixtureRuntimeFactory = get(),
                store = get(),
                configState = get(),
                scope = get(),
                dispatchers = get(),
            )
        }
        scoped<DebugWorldServices>()
        scoped<DebugWinShowcaseOverride>()
        scoped<DebugTablePresentationGate>()
        scoped<DebugEntitySpawnFault>()
        scoped<DebugDealOccupantProbe>()
        scoped<DebugReturnToRoomGate>()
        scoped<DebugHumanCommandLog>()
        scoped<DebugRemovedMatchClears>()
        scoped<DebugWinPresentationProbe>()
        scoped<DebugDrawAttempts>()
        scoped<DebugDecisionTimerHold>()
        scoped<DebugDecisionTimeoutHold>()
        scoped<DebugFastCountdown>()
        scoped<MinecraftResultMarkerEnvironment>() bind DebugResultMarkerEnvironment::class
        scoped<DebugResultMarkers>()
        scoped<DebugTableTickRecorder>()
        scoped<DebugPresentationCommand>()
        scoped<DebugProgressionCommand>()
        scoped<DebugRoundCommand>()
        scoped<ForceEndRoundUseCase>()
        scoped<DebugRoomCommand>()
        scoped<DebugRoomWatchCommand>()
        scoped<DebugGameScenarioLoader>()
        scoped<DebugScenarioRecovery>()
        scoped<DebugGameScenarioPresentationPublisher>()
        scoped<DebugGameScenarioPresentationSynchronizer>() bind DebugGameScenarioPresenter::class
        scoped<DebugGameScenarioValidator>()
        scoped<DebugScenarioCommand>()
        scoped<DebugStressCommand>()
        scoped<StressTestController>()
        scoped<StressTestEnvironmentFactory>()
        scoped<DebugPlayerTableScope>()
        scoped<DebugPreviewEntityLifecycle>()
        scoped<DebugVirtualTableLayoutFactory>()
        scoped<DebugTextCommand>()
    }
}
