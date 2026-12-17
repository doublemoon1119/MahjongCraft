package com.doublemoon1119.mahjongcraft.flow.server.session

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
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateFailureReporter
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.AuthoritativeComponentValidator
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry

/**
 * [ServerSession] 需要、由承載平台提供的介面與凍結的登記表。
 *
 * 每個屬性在 session 建立用到它的服務時才讀取，所以實作可以延後解析，例如從依賴注入的 scope 取得。同一個屬性每次讀取
 * 都要回傳同一個實例。
 */
interface ServerSessionPorts {
    val aiDecisionObserver: AiDecisionObserver

    val aiDecisionReporter: AiDecisionReporter

    val aiDecisionTimeouts: AiDecisionTimeouts

    val applicationScope: AppCoroutineScope

    val authoritativeComponentValidator: AuthoritativeComponentValidator

    val authoritativeStateFailureReporter: AuthoritativeStateFailureReporter

    val automatedAdvanceFailureReporter: AutomatedAdvanceFailureReporter

    val automatedAdvanceFollowUp: AutomatedAdvanceFollowUp

    val componentRegistry: ComponentRegistry

    val coroutineDispatchers: CoroutineDispatchers

    val decisionTimeoutHold: DecisionTimeoutHold

    val decisionTimerHold: DecisionTimerHold

    val extensionFailurePolicy: ExtensionFailurePolicy

    val extensionGameActionCommandFactoryRegistry: ExtensionGameActionCommandFactoryRegistry

    val extensionGameCommandExecutorRegistry: ExtensionGameCommandExecutorRegistry

    val gameAbortEffects: GameAbortEffects

    val gameFailureDiagnosticsReporter: GameFailureDiagnosticsReporter

    val gamePresentationBusyGate: GamePresentationBusyGate

    val gamePresentationPublisher: GamePresentationPublisher

    val gameplayAdmission: GameplayAdmission

    val humanCommandObserver: HumanCommandObserver

    val mahjongAiStrategyRegistry: MahjongAiStrategyRegistry

    val mahjongModuleRegistry: MahjongModuleRegistry

    val matchAbsenceSettings: MatchAbsenceSettings

    val monotonicClock: MonotonicClock

    val observerAudienceSource: ObserverAudienceSource

    val observerDecisionPromptProjector: ObserverDecisionPromptProjector

    val observerResultDeliveryListener: ObserverResultDeliveryListener

    val observerResultSender: ObserverResultSender

    val observerVenueSynchronizer: ObserverVenueSynchronizer

    val observerViewProjectionFailureListener: ObserverViewProjectionFailureListener

    val observerViewSender: ObserverViewSender

    val playerPresence: PlayerPresence

    val postActionExhaustiveDrawResolverRegistry: PostActionExhaustiveDrawResolverRegistry

    val postReactionRoundOutcomeResolverRegistry: PostReactionRoundOutcomeResolverRegistry

    val returnToRoomHold: ReturnToRoomHold

    val roomRosterChangePolicy: RoomRosterChangePolicy

    val roundRandomnessSource: RoundRandomnessSource

    val ruleDecisionResolverRegistry: RuleDecisionResolverRegistry

    val winCelebrationCueResolverRegistry: WinCelebrationCueResolverRegistry

    val winRoundContinuationResolution: WinRoundContinuationResolution

    val winSettlementDetailResolverRegistry: WinSettlementDetailResolverRegistry
}
