package com.doublemoon1119.mahjongcraft.testing.flow.server

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RuleDecisionWinPresentationStager
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ScheduleRoundConclusionStepUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionAiDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.SubmitRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry

/**
 * 測試用的規則選擇流程元件：以同一組依賴建立開窗、提交、自動推進與 AI 提交，供組裝對局流程的測試直接傳入。
 *
 * @param gameRepository 對局存取。
 * @param moduleRegistry 規則模組。
 * @param presentationPublisher 呈現發布。
 * @param handSortPreferenceStore 手牌排序偏好。
 * @param winPresentationHandoff 胡牌呈現交接。
 * @param winSettlementDetailResolverRegistry 胡牌詳情。
 * @param aiStrategyRegistry AI 策略。
 * @param visibilityPolicy AI 視角的快照政策。
 * @property resolverRegistry 規則選擇流程；預設為沒有任何規則選擇的已凍結 registry。開局與換局的用例也用它開窗。
 * @property abortGameHandler 規則選擇違反契約時的中止處理；預設不中止。換局的用例也用它。
 * @param decisionExecutor 呼叫 AI 策略的執行器。
 * @property begin 開啟規則選擇視窗。
 * @property submit 提交規則選擇。
 * @property advanceAutomatic 收斂不需玩家輸入的步驟。
 * @property aiDriver 解析 AI 的規則選擇提交。
 */
class RuleDecisionTestUseCases(
    gameRepository: GameRepository,
    moduleRegistry: MahjongModuleRegistry,
    presentationPublisher: GamePresentationPublisher,
    handSortPreferenceStore: HandSortPreferenceStore,
    winPresentationHandoff: WinPresentationHandoff,
    winSettlementDetailResolverRegistry: WinSettlementDetailResolverRegistry,
    aiStrategyRegistry: MahjongAiStrategyRegistry,
    visibilityPolicy: GameVisibilityPolicy,
    val resolverRegistry: RuleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
    val abortGameHandler: GameAbortHandler = GameAbortHandler { _, _, _ -> false },
    decisionExecutor: AiDecisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
) {
    private val winPresentationStager = RuleDecisionWinPresentationStager(winPresentationHandoff, winSettlementDetailResolverRegistry)

    val begin: BeginRuleDecisionUseCase = BeginRuleDecisionUseCase(
        gameRepository = gameRepository,
        moduleRegistry = moduleRegistry,
        resolverRegistry = resolverRegistry,
        abortGameHandler = abortGameHandler,
    )

    val scheduleRoundConclusionStep: ScheduleRoundConclusionStepUseCase = ScheduleRoundConclusionStepUseCase(
        gameRepository = gameRepository,
        moduleRegistry = moduleRegistry,
        resolverRegistry = resolverRegistry,
        abortGameHandler = abortGameHandler,
        failurePolicy = ExtensionFailurePolicy.Default,
    )

    val submit: SubmitRuleDecisionUseCase = SubmitRuleDecisionUseCase(
        gameRepository = gameRepository,
        moduleRegistry = moduleRegistry,
        resolverRegistry = resolverRegistry,
        presentationPublisher = presentationPublisher,
        winPresentationStager = winPresentationStager,
        handSortPreferenceStore = handSortPreferenceStore,
    )

    val advanceAutomatic: AdvanceAutomaticRuleDecisionUseCase = AdvanceAutomaticRuleDecisionUseCase(
        gameRepository = gameRepository,
        moduleRegistry = moduleRegistry,
        resolverRegistry = resolverRegistry,
        presentationPublisher = presentationPublisher,
        winPresentationStager = winPresentationStager,
        handSortPreferenceStore = handSortPreferenceStore,
    )

    val aiDriver: RuleDecisionAiDriver = RuleDecisionAiDriver(
        moduleRegistry = moduleRegistry,
        resolverRegistry = resolverRegistry,
        aiStrategyRegistry = aiStrategyRegistry,
        visibilityPolicy = visibilityPolicy,
        decisionExecutor = decisionExecutor,
    )
}

/**
 * 沒有任何規則選擇的已凍結 registry。
 *
 * @return 空的規則選擇 registry。
 */
fun emptyRuleDecisionResolverRegistry(): RuleDecisionResolverRegistry = RuleDecisionResolverRegistry().apply { freeze() }
