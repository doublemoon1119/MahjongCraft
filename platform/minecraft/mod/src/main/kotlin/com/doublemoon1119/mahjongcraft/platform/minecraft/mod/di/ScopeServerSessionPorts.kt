package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.di

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverResultSender
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.action.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionTimeouts
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedAdvanceFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedAdvanceFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.command.HumanCommandObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimeoutHold
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerHold
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.PlayerPresence
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.random.RoundRandomnessSource
import com.doublemoon1119.mahjongcraft.flow.server.game.round.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolution
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomHold
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverDecisionPromptProjector
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDeliveryListener
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewProjectionFailureListener
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomRosterChangePolicy
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSession
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionPorts
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateFailureReporter
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.AuthoritativeComponentValidator
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.AiDecisionTimeoutOverrides
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.report.AiDecisionObservers
import org.koin.core.scope.Scope

/**
 * 從一個存檔的 Koin scope 取得 [ServerSession] 需要的平台介面。
 *
 * 每次讀取都向 [scope] 解析；scope 內的定義每個存檔一份，所以同一個屬性每次讀取得到同一個實例。
 *
 * @property scope 這個存檔的 world scope。
 */
internal class ScopeServerSessionPorts(private val scope: Scope) : ServerSessionPorts {
    override val aiDecisionObserver: AiDecisionObserver
        get() = scope.get<AiDecisionObservers>()

    override val aiDecisionReporter: AiDecisionReporter
        get() = scope.get()

    override val aiDecisionTimeouts: AiDecisionTimeouts
        get() = scope.get<AiDecisionTimeoutOverrides>()

    override val applicationScope: AppCoroutineScope
        get() = scope.get()

    override val authoritativeComponentValidator: AuthoritativeComponentValidator
        get() = scope.get()

    override val authoritativeStateFailureReporter: AuthoritativeStateFailureReporter
        get() = scope.get()

    override val automatedAdvanceFailureReporter: AutomatedAdvanceFailureReporter
        get() = scope.get()

    override val automatedAdvanceFollowUp: AutomatedAdvanceFollowUp
        get() = scope.get()

    override val componentRegistry: ComponentRegistry
        get() = scope.get()

    override val coroutineDispatchers: CoroutineDispatchers
        get() = scope.get()

    override val decisionTimeoutHold: DecisionTimeoutHold
        get() = scope.get()

    override val decisionTimerHold: DecisionTimerHold
        get() = scope.get()

    override val extensionFailurePolicy: ExtensionFailurePolicy
        get() = scope.get()

    override val extensionGameActionCommandFactoryRegistry: ExtensionGameActionCommandFactoryRegistry
        get() = scope.get()

    override val extensionGameCommandExecutorRegistry: ExtensionGameCommandExecutorRegistry
        get() = scope.get()

    override val gameAbortEffects: GameAbortEffects
        get() = scope.get()

    override val gameFailureDiagnosticsReporter: GameFailureDiagnosticsReporter
        get() = scope.get()

    override val gamePresentationBusyGate: GamePresentationBusyGate
        get() = scope.get()

    override val gamePresentationPublisher: GamePresentationPublisher
        get() = scope.get()

    override val gameplayAdmission: GameplayAdmission
        get() = scope.get()

    override val humanCommandObserver: HumanCommandObserver
        get() = scope.get()

    override val mahjongAiStrategyRegistry: MahjongAiStrategyRegistry
        get() = scope.get()

    override val mahjongModuleRegistry: MahjongModuleRegistry
        get() = scope.get()

    override val matchAbsenceSettings: MatchAbsenceSettings
        get() = scope.get()

    override val monotonicClock: MonotonicClock
        get() = scope.get()

    override val observerAudienceSource: ObserverAudienceSource
        get() = scope.get()

    override val observerDecisionPromptProjector: ObserverDecisionPromptProjector
        get() = scope.get()

    override val observerResultDeliveryListener: ObserverResultDeliveryListener
        get() = scope.get()

    override val observerResultSender: ObserverResultSender
        get() = scope.get()

    override val observerVenueSynchronizer: ObserverVenueSynchronizer
        get() = scope.get()

    override val observerViewProjectionFailureListener: ObserverViewProjectionFailureListener
        get() = scope.get()

    override val observerViewSender: ObserverViewSender
        get() = scope.get()

    override val playerPresence: PlayerPresence
        get() = scope.get()

    override val postActionExhaustiveDrawResolverRegistry: PostActionExhaustiveDrawResolverRegistry
        get() = scope.get()

    override val postReactionRoundOutcomeResolverRegistry: PostReactionRoundOutcomeResolverRegistry
        get() = scope.get()

    override val returnToRoomHold: ReturnToRoomHold
        get() = scope.get()

    override val roomRosterChangePolicy: RoomRosterChangePolicy
        get() = scope.get()

    override val roundRandomnessSource: RoundRandomnessSource
        get() = scope.get()

    override val ruleDecisionResolverRegistry: RuleDecisionResolverRegistry
        get() = scope.get()

    override val winCelebrationCueResolverRegistry: WinCelebrationCueResolverRegistry
        get() = scope.get()

    override val winRoundContinuationResolution: WinRoundContinuationResolution
        get() = scope.get()

    override val winSettlementDetailResolverRegistry: WinSettlementDetailResolverRegistry
        get() = scope.get()
}
