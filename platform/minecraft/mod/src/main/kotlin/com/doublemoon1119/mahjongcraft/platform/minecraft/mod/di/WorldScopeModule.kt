package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.di

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.repository.GameSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.game.repository.GameSnapshotRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.ExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AutomaticDecisionDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.DefaultExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ExtensionGameCommandExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameActionCommandMapper
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameActionRouter
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RoundConclusionFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionAiDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.HandReadinessVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.riichi.DeclareRiichiUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.service.AutomaticDecisionEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.game.service.DecisionTimerSampleSource
import com.doublemoon1119.mahjongcraft.flow.server.game.service.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimeoutService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.service.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.service.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.service.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.service.OfflinePauseExpiryService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.service.RuleDecisionWinPresentationStager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ConcludeRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareAbortiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareAndDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareExhaustiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareKanUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareTsumoUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DiscardTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DrawTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.EndContinuationPresentationWaitUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.GetPlayerDecisionOptionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ResolvePostReactionRoundOutcomeUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.RespondToDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.RespondToRobbingUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ScheduleRoundConclusionStepUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.SetHandSortPreferenceUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.StartGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.SubmitRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.SyncGameSnapshotUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.UpdatePlayerAutomaticControlsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.lifecycle.ServerSessionStateCleaner
import com.doublemoon1119.mahjongcraft.flow.server.lifecycle.ServerSessionStateRestorer
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.observer.DefaultObserverViewProjector
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverDecisionProjector
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDelivery
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverVenueInvalidations
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewProjector
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewRequester
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.AddAiPlayerUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.AllowRoomParticipantUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.ChangeAiStrategyUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.CreateRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.JoinExternalRoomParticipantUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.JoinRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.KickPlayerUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.LeaveRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.SyncRoomSnapshotUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.ToggleReadyUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.UpdateConfigUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ConfiguredMatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.WorldScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.AiDecisionObservers
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.scoped

/**
 * 每次開啟存檔時，flow 與 Minecraft 共用層在 [WorldScope] 中建立的定義。
 *
 * - 與 mod 的提供者寫在同一個編譯單元：載入器把 mod 的原始碼一起編譯，Koin 的編譯期檢查只比對同一個編譯單元中同名 scope 的
 *   依賴，其他模組讀入的定義不帶 scope 資訊。
 * - scope 內一律使用 `scoped`：同一個存檔中每個型別一份。編譯期檢查把 scope 內的 `factory` 當成沒有 scope 的需求，看不到
 *   scope 內的提供者；這些物件沒有實例狀態，每個存檔一份與每次取用新建的行為相同。
 * - 胡牌後續判定（`WinRoundContinuationResolution`）由平台在每次開啟存檔時組成，用例取得那一份。
 * - 設定狀態以預設的有效設定作為初值。
 * - AI 決策執行器的容量依 runtime 平行度計算，同時存在的策略工作上限為 AI 執行緒數的 [AiDecisionExecutor.CAPACITY_PER_THREAD] 倍。
 * - 單局推進管理器以 [AutomatedAdvanceManager.forCoordinator] 將協調器組成推進 callback，
 *   在目前執行階段的作用域與權威狀態調度器上推進遊戲。
 */
val worldScopeModule: Module = module {
    scope<WorldScope> {
        scoped<GameSnapshotRepositoryImpl>() bind GameSnapshotRepository::class
        scoped<RoomSnapshotRepositoryImpl>() bind RoomSnapshotRepository::class
        scoped<AiDecisionObservers>()
        scoped {
            val dispatchers = get<CoroutineDispatchers>()
            AiDecisionExecutor(
                dispatcher = dispatchers.aiDecision,
                capacity = dispatchers.aiDecisionParallelism * AiDecisionExecutor.CAPACITY_PER_THREAD,
                reporter = get(),
                failurePolicy = get(),
                observer = get<AiDecisionObservers>(),
            )
        }
        scoped {
            AutomatedAdvanceManager.forCoordinator(
                scope = get<AppCoroutineScope>(),
                dispatcher = get<CoroutineDispatchers>().main,
                coordinator = get(),
                followUp = get(),
                failureReporter = get(),
            )
        }

        scoped<AiTurnDriver>()
        scoped<AutomaticDecisionDriver>()
        scoped<AutomaticGameCommandResolver>()
        scoped<AbortGameUseCase>() bind GameAbortHandler::class
        scoped<DefaultExtensionGameCommandContext>() bind ExtensionGameCommandContext::class
        scoped<ExtensionGameCommandExecutor>()
        scoped<ForcedAutoPlayDriver>()
        scoped<GameActionCommandMapper>()
        scoped<GameActionRouter>()
        scoped<GameFlowCoordinator>()
        scoped<RuleDecisionAiDriver>()
        scoped<RoundConclusionFollowUp>()
        scoped<GameVisibilityPolicyImpl>() bind GameVisibilityPolicy::class
        scoped<HandReadinessVisibilityPolicy>()
        scoped<GameRepositoryImpl>() bind GameRepository::class
        scoped<DeclareRiichiUseCase>()
        scoped<DeclareAndDiscardUseCase>()
        scoped<AutomaticDecisionEvaluator>()
        scoped<ExhaustiveDrawSettlementPresentationService>()
        scoped<GameDecisionAuthorityResolver>()
        scoped<GameDecisionAvailabilityService>()
        scoped<GameDecisionTimeoutService>()
        scoped<GameDecisionTimerManager>() bind DecisionTimerSampleSource::class
        scoped<GameSnapshotSynchronizer>()
        scoped<HandSortPreferenceStore>()
        scoped<OfflineMatchPause>()
        scoped<OfflinePauseExpiryService>()
        scoped<PlayerActionContextResolver>()
        scoped<PlayerDecisionTimerFactory>()
        scoped<WinPresentationHandoff>()
        scoped<RoundConclusionClaims>()
        scoped<RuleDecisionWinPresentationStager>()
        scoped<AdvanceAutomaticRuleDecisionUseCase>()
        scoped<AdvanceRoundUseCase>()
        scoped<ScheduleRoundConclusionStepUseCase>()
        scoped<BeginRuleDecisionUseCase>()
        scoped<DeclareAbortiveDrawUseCase>()
        scoped<DeclareExhaustiveDrawUseCase>()
        scoped<DeclareKanUseCase>()
        scoped<DeclareTsumoUseCase>()
        scoped<DiscardTileUseCase>()
        scoped<DrawTileUseCase>()
        scoped<GetLegalActionsUseCase>()
        scoped<GetPlayerDecisionOptionsUseCase>()
        scoped<ResolvePostReactionRoundOutcomeUseCase>()
        scoped<ConcludeRoundUseCase>()
        scoped<EndContinuationPresentationWaitUseCase>()
        scoped<RespondToDiscardUseCase>()
        scoped<RespondToRobbingUseCase>()
        scoped<ReturnToRoomUseCase>()
        scoped<SetHandSortPreferenceUseCase>()
        scoped<StartGameUseCase>()
        scoped<SubmitRuleDecisionUseCase>()
        scoped<SyncGameSnapshotUseCase>()
        scoped<UpdatePlayerAutomaticControlsUseCase>()

        scoped<ServerSessionStateCleaner>()
        scoped<ServerSessionStateRestorer>()

        scoped<PlayerMembershipRepositoryImpl>() bind PlayerMembershipRepository::class

        scoped<DefaultObserverViewProjector>() bind ObserverViewProjector::class
        scoped<ObserverViewReplicator>() bind ObserverViewRequester::class
        scoped<ObserverVenueInvalidations> { get<ObserverViewReplicator>() }
        scoped<ObserverResultDelivery>()
        scoped<ObserverDecisionProjector>()

        scoped<RoomRepositoryImpl>() bind RoomRepository::class
        scoped<JoinExternalRoomParticipantUseCase>()
        scoped<AllowRoomParticipantUseCase>()
        scoped<AddAiPlayerUseCase>()
        scoped<ChangeAiStrategyUseCase>()
        scoped<CreateRoomUseCase>()
        scoped<JoinRoomUseCase>()
        scoped<KickPlayerUseCase>()
        scoped<LeaveRoomUseCase>()
        scoped<SyncRoomSnapshotUseCase>()
        scoped<ToggleReadyUseCase>()
        scoped<UpdateConfigUseCase>()

        // 使用建構子的預設設定；記錄政策由伺服器啟動流程套用。
        scoped<HistoryTilePresentationResolverImpl>() bind HistoryTilePresentationResolver::class
        scoped { AuthoritativeStateStore(tilePresentationResolver = get(), failureReporter = get(), failurePolicy = get()) }

        scoped { MinecraftServerConfigState(MinecraftServerConfig()) }
        scoped<ConfiguredMatchAbsenceSettings>() bind MatchAbsenceSettings::class
        scoped<TableLocationRegistry>()
    }
}
