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
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionTimeouts
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AutomatedAdvanceFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AutomatedAdvanceFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.HumanCommandObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ReturnToRoomHold
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.WinRoundContinuationResolution
import com.doublemoon1119.mahjongcraft.flow.server.game.random.RoundRandomnessSource
import com.doublemoon1119.mahjongcraft.flow.server.game.service.DecisionTimerHold
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerPresence
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverDecisionPromptProjector
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDeliveryListener
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewProjectionFailureListener
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomRosterChangePolicy
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateFailureReporter
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.component.platform.AuthoritativeComponentValidator
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry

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
