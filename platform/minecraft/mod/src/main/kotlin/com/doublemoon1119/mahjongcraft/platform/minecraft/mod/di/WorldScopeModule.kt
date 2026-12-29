package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.di

import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.action.GameActionCommandMapper
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticDecisionDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.RuleDecisionAiDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.UpdatePlayerAutomaticControlsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.command.DefaultExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameActionRouter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameDecisionTimeoutService
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.AutomaticDecisionEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimeoutHold
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerHold
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerSampleSource
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.EndContinuationPresentationWaitUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetPlayerDecisionOptionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareKanUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareTsumoUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.HandReadinessVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.SetHandSortPreferenceUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflinePauseExpiryService
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RuleDecisionWinPresentationStager
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToRobbingUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.round.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ConcludeRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.DeclareAbortiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.DeclareExhaustiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ResolvePostReactionRoundOutcomeUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundConclusionFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ScheduleRoundConclusionStepUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.SubmitRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.start.StartGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DeclareAndDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DiscardTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DrawTileUseCase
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
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.ToggleReadyUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.UpdateConfigUseCase
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSession
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ConfiguredMatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.WorldScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.AiDecisionTimeoutOverrides
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.DecisionTimeoutHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.DecisionTimerHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.MatchSeedSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.MatchSeedSources
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report.AiDecisionObservers
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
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
 * - flow server 的服務由每個存檔一份的 [ServerSession] 建立，這裡的定義只把它們交給平台取用；[ServerSession] 需要的平台
 *   介面由 [ScopeServerSessionPorts] 從同一個 scope 取得。
 * - 胡牌後續判定（`WinRoundContinuationResolution`）由平台在每次開啟存檔時組成，[ServerSession] 取得那一份。
 * - 設定狀態以預設的有效設定作為初值。
 * - AI 決策的等待上限由 [AiDecisionTimeoutOverrides] 依對局換掉；沒有換掉時使用執行器的上限。
 */
val worldScopeModule: Module = module {
    scope<WorldScope> {
        scoped { ServerSession(ScopeServerSessionPorts(this)) }
        scoped<AiDecisionObservers>()
        scoped<AiDecisionTimeoutOverrides>()
        scoped { get<ServerSession>().aiDecisionExecutor }
        scoped { get<ServerSession>().automatedAdvanceManager }

        scoped<AiTurnDriver> { get<ServerSession>().aiTurnDriver }
        scoped<AutomaticDecisionDriver> { get<ServerSession>().automaticDecisionDriver }
        scoped<AutomaticGameCommandResolver> { get<ServerSession>().automaticGameCommandResolver }
        scoped<AbortGameUseCase> { get<ServerSession>().abortGameUseCase } bind GameAbortHandler::class
        scoped<DefaultExtensionGameCommandContext> { get<ServerSession>().extensionGameCommandContext } bind ExtensionGameCommandContext::class
        scoped<ExtensionGameCommandExecutor> { get<ServerSession>().extensionGameCommandExecutor }
        scoped<ForcedAutoPlayDriver> { get<ServerSession>().forcedAutoPlayDriver }
        scoped<GameActionCommandMapper> { get<ServerSession>().gameActionCommandMapper }
        scoped<GameActionRouter> { get<ServerSession>().gameActionRouter }
        scoped<GameFlowCoordinator> { get<ServerSession>().gameFlowCoordinator }
        scoped<RuleDecisionAiDriver> { get<ServerSession>().ruleDecisionAiDriver }
        scoped<RoundConclusionFollowUp> { get<ServerSession>().roundConclusionFollowUp }
        scoped<GameVisibilityPolicyImpl> { get<ServerSession>().gameVisibilityPolicy } bind GameVisibilityPolicy::class
        scoped<HandReadinessVisibilityPolicy> { get<ServerSession>().handReadinessVisibilityPolicy }
        scoped<GameRepositoryImpl> { get<ServerSession>().gameRepository } bind GameRepository::class
        scoped<DeclareAndDiscardUseCase> { get<ServerSession>().declareAndDiscardUseCase }
        scoped<AutomaticDecisionEvaluator> { get<ServerSession>().automaticDecisionEvaluator }
        scoped<ExhaustiveDrawSettlementPresentationService> { get<ServerSession>().exhaustiveDrawSettlementPresentationService }
        scoped<GameDecisionAuthorityResolver> { get<ServerSession>().gameDecisionAuthorityResolver }
        scoped<GameDecisionAvailabilityService> { get<ServerSession>().gameDecisionAvailabilityService }
        scoped<DecisionTimerHolds>() bind DecisionTimerHold::class
        scoped<DecisionTimeoutHolds>() bind DecisionTimeoutHold::class
        scoped<MatchSeedSources>() bind MatchSeedSource::class
        scoped<GameDecisionTimeoutService> { get<ServerSession>().gameDecisionTimeoutService }
        scoped<GameDecisionTimerManager> { get<ServerSession>().gameDecisionTimerManager } bind DecisionTimerSampleSource::class
        scoped<HandSortPreferenceStore> { get<ServerSession>().handSortPreferenceStore }
        scoped<OfflineMatchPause> { get<ServerSession>().offlineMatchPause }
        scoped<OfflinePauseExpiryService> { get<ServerSession>().offlinePauseExpiryService }
        scoped<PlayerActionContextResolver> { get<ServerSession>().playerActionContextResolver }
        scoped<PlayerDecisionTimerFactory> { get<ServerSession>().playerDecisionTimerFactory }
        scoped<WinPresentationHandoff> { get<ServerSession>().winPresentationHandoff }
        scoped<RoundConclusionClaims> { get<ServerSession>().roundConclusionClaims }
        scoped<RuleDecisionWinPresentationStager> { get<ServerSession>().ruleDecisionWinPresentationStager }
        scoped<AdvanceAutomaticRuleDecisionUseCase> { get<ServerSession>().advanceAutomaticRuleDecisionUseCase }
        scoped<AdvanceRoundUseCase> { get<ServerSession>().advanceRoundUseCase }
        scoped<ScheduleRoundConclusionStepUseCase> { get<ServerSession>().scheduleRoundConclusionStepUseCase }
        scoped<BeginRuleDecisionUseCase> { get<ServerSession>().beginRuleDecisionUseCase }
        scoped<DeclareAbortiveDrawUseCase> { get<ServerSession>().declareAbortiveDrawUseCase }
        scoped<DeclareExhaustiveDrawUseCase> { get<ServerSession>().declareExhaustiveDrawUseCase }
        scoped<DeclareKanUseCase> { get<ServerSession>().declareKanUseCase }
        scoped<DeclareTsumoUseCase> { get<ServerSession>().declareTsumoUseCase }
        scoped<DiscardTileUseCase> { get<ServerSession>().discardTileUseCase }
        scoped<DrawTileUseCase> { get<ServerSession>().drawTileUseCase }
        scoped<GetLegalActionsUseCase> { get<ServerSession>().getLegalActionsUseCase }
        scoped<GetPlayerDecisionOptionsUseCase> { get<ServerSession>().getPlayerDecisionOptionsUseCase }
        scoped<ResolvePostReactionRoundOutcomeUseCase> { get<ServerSession>().resolvePostReactionRoundOutcomeUseCase }
        scoped<ConcludeRoundUseCase> { get<ServerSession>().concludeRoundUseCase }
        scoped<EndContinuationPresentationWaitUseCase> { get<ServerSession>().endContinuationPresentationWaitUseCase }
        scoped<RespondToDiscardUseCase> { get<ServerSession>().respondToDiscardUseCase }
        scoped<RespondToRobbingUseCase> { get<ServerSession>().respondToRobbingUseCase }
        scoped<ReturnToRoomUseCase> { get<ServerSession>().returnToRoomUseCase }
        scoped<SetHandSortPreferenceUseCase> { get<ServerSession>().setHandSortPreferenceUseCase }
        scoped<StartGameUseCase> { get<ServerSession>().startGameUseCase }
        scoped<SubmitRuleDecisionUseCase> { get<ServerSession>().submitRuleDecisionUseCase }
        scoped<UpdatePlayerAutomaticControlsUseCase> { get<ServerSession>().updatePlayerAutomaticControlsUseCase }

        scoped { get<ServerSession>().authority }

        scoped<PlayerMembershipRepositoryImpl> { get<ServerSession>().playerMembershipRepository } bind PlayerMembershipRepository::class

        scoped<DefaultObserverViewProjector> { get<ServerSession>().observerViewProjector } bind ObserverViewProjector::class
        scoped<ObserverViewReplicator> { get<ServerSession>().observerViewReplicator } bind ObserverViewRequester::class
        scoped<ObserverVenueInvalidations> { get<ObserverViewReplicator>() }
        scoped<ObserverResultDelivery> { get<ServerSession>().observerResultDelivery }
        scoped<ObserverDecisionProjector> { get<ServerSession>().observerDecisionProjector }

        scoped<RoomRepositoryImpl> { get<ServerSession>().roomRepository } bind RoomRepository::class
        scoped<JoinExternalRoomParticipantUseCase> { get<ServerSession>().joinExternalRoomParticipantUseCase }
        scoped<AllowRoomParticipantUseCase> { get<ServerSession>().allowRoomParticipantUseCase }
        scoped<AddAiPlayerUseCase> { get<ServerSession>().addAiPlayerUseCase }
        scoped<ChangeAiStrategyUseCase> { get<ServerSession>().changeAiStrategyUseCase }
        scoped<CreateRoomUseCase> { get<ServerSession>().createRoomUseCase }
        scoped<JoinRoomUseCase> { get<ServerSession>().joinRoomUseCase }
        scoped<KickPlayerUseCase> { get<ServerSession>().kickPlayerUseCase }
        scoped<LeaveRoomUseCase> { get<ServerSession>().leaveRoomUseCase }
        scoped<ToggleReadyUseCase> { get<ServerSession>().toggleReadyUseCase }
        scoped<UpdateConfigUseCase> { get<ServerSession>().updateConfigUseCase }

        scoped<HistoryTilePresentationResolverImpl> { get<ServerSession>().historyTilePresentationResolver } bind HistoryTilePresentationResolver::class
        scoped { get<ServerSession>().authoritativeStateStore }

        scoped { MinecraftServerConfigState(MinecraftServerConfig()) }
        scoped<ConfiguredMatchAbsenceSettings>() bind MatchAbsenceSettings::class
        scoped<TableLocationRegistry>()
    }
}
