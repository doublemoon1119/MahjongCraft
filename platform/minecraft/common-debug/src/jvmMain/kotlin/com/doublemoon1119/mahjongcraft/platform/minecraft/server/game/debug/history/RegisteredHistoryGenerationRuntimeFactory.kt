package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiStrategyServices
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.action.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessFlowHistoryRuntime
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryMatchRuntime
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryScenario
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessStepTimer
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixture
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixtureRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixtureRuntimeFactory

/**
 * 使用 extension 初始化完成後的 registry 建立隔離生成環境，讓生成的對局與正式對局使用同一套規則登記。
 *
 * @property moduleRegistry 規則模組。
 * @property componentRegistry 正式啟動已完成登記的組件規格。
 * @property aiStrategies AI 策略。
 * @property winCelebrationCueResolvers 胡牌演出提示。
 * @property postActionExhaustiveDrawResolvers 動作後的途中流局判定。
 * @property postReactionRoundOutcomeResolvers 回應結束後的本局結果判定。
 * @property winRoundContinuationResolvers 胡牌後本局是否繼續。
 * @property winSettlementDetailResolvers 胡牌詳情。
 * @property gameCommands 擴充命令 handler。
 * @property gameActionCommands 把擴充動作轉成擴充命令的方式。
 * @property ruleDecisionResolvers 規則選擇流程，例如補花。
 * @property failurePolicy 判斷 AI 策略丟出的失敗能否改用固定結果。
 * @property aiStrategyServices 測試牌譜的腳本 AI 把立直等規則擴充動作轉成命令時使用的服務。
 */
class RegisteredHistoryGenerationRuntimeFactory(
    private val moduleRegistry: MahjongModuleRegistry,
    private val componentRegistry: ComponentRegistry,
    private val aiStrategies: MahjongAiStrategyRegistry,
    private val winCelebrationCueResolvers: WinCelebrationCueResolverRegistry,
    private val postActionExhaustiveDrawResolvers: PostActionExhaustiveDrawResolverRegistry,
    private val postReactionRoundOutcomeResolvers: PostReactionRoundOutcomeResolverRegistry,
    private val winRoundContinuationResolvers: WinRoundContinuationResolverRegistry,
    private val winSettlementDetailResolvers: WinSettlementDetailResolverRegistry,
    private val gameCommands: ExtensionGameCommandExecutorRegistry,
    private val gameActionCommands: ExtensionGameActionCommandFactoryRegistry,
    private val ruleDecisionResolvers: RuleDecisionResolverRegistry,
    private val failurePolicy: ExtensionFailurePolicy,
    private val aiStrategyServices: AiStrategyServices,
) : HistoryGenerationRuntimeFactory,
    HistoryFixtureRuntimeFactory {
    /**
     * 建立照腳本進行的測試牌譜對局：每個座位都使用照腳本做決定的 AI，種子固定。
     *
     * @param fixture 測試牌譜。
     * @return 可檢查腳本是否照順序執行完的對局環境。
     */
    override suspend fun createFixture(fixture: HistoryFixture): HistoryFixtureRuntime = HistoryFixtureRuntime.create(
        fixture = fixture,
        registries = registries(),
        aiStrategyServices = aiStrategyServices,
        failurePolicy = failurePolicy,
    )

    /**
     * 建立全部座位都是真 AI 的完整對局。
     *
     * @param scenario 規則與場長情境。
     * @return 不產生世界實體的隔離環境。
     */
    override suspend fun create(scenario: HeadlessHistoryScenario): HeadlessHistoryMatchRuntime = HeadlessFlowHistoryRuntime.create(
        scenario = scenario,
        registries = registries(),
        decisionExecutor = AiDecisionExecutor.direct(failurePolicy = failurePolicy),
    )

    /**
     * 在 [store] 中建立全部座位都是真 AI 的完整對局。多場共用同一個權威來源，如同正式伺服器上同時進行的多桌。
     *
     * @param scenario 規則與場長情境。
     * @param store 承載對局的共用權威來源。
     * @param stepTimer 這一桌的分項計時器。
     * @param decisionExecutor 呼叫 AI 策略的執行器。
     * @param matchSeed 這場對局的種子。同一個種子重現同一場對局。
     * @return 不產生世界實體的對局環境。
     */
    suspend fun createIn(
        scenario: HeadlessHistoryScenario,
        store: AuthoritativeStateStore,
        stepTimer: HeadlessStepTimer,
        decisionExecutor: AiDecisionExecutor,
        matchSeed: MatchSeed,
    ): HeadlessHistoryMatchRuntime = HeadlessFlowHistoryRuntime.create(
        scenario = scenario,
        registries = registries(),
        store = store,
        stepTimer = stepTimer,
        decisionExecutor = decisionExecutor,
        matchSeed = matchSeed,
    )

    /**
     * 組合隔離對局所需、與正式環境相同的規則與擴充 registry。
     *
     * @return 提供給無世界生成環境的 registry 集合。
     */
    private fun registries() = HeadlessFlowRegistries(
        moduleRegistry = moduleRegistry,
        componentRegistry = componentRegistry,
        aiStrategyRegistry = aiStrategies,
        winCelebrationCueResolverRegistry = winCelebrationCueResolvers,
        postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolvers,
        postReactionRoundOutcomeResolverRegistry = postReactionRoundOutcomeResolvers,
        winRoundContinuationResolverRegistry = winRoundContinuationResolvers,
        winSettlementDetailResolverRegistry = winSettlementDetailResolvers,
        gameCommandRegistry = gameCommands,
        gameActionCommandFactoryRegistry = gameActionCommands,
        ruleDecisionResolverRegistry = ruleDecisionResolvers,
    )
}
