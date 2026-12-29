package com.doublemoon1119.mahjongcraft.rules.testing

import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.command.DefaultExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameActionRouter
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareKanUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareTsumoUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToRobbingUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.round.DeclareAbortiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.SubmitRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DiscardTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DrawTileUseCase
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.testing.flow.server.emptyRuleDecisionResolverRegistry

/**
 * 測試用的命令路由：以傳入的依賴建立各命令的用例，規則元件使用內建擴充登記的內容。
 *
 * @param gameRepository 對局存取。
 * @param moduleRegistry 規則模組。
 * @param presentationPublisher 呈現發布。
 * @param handSortPreferenceStore 手牌排序偏好。
 * @param winPresentationHandoff 胡牌呈現交接。
 * @param winSettlementDetailResolverRegistry 胡牌詳情。
 * @param postActionExhaustiveDrawResolverRegistry 動作後的途中流局。
 * @param extensionCommandExecutor 執行擴充命令的元件。
 * @param submitRuleDecisionUseCase 提交規則選擇。
 * @param ruleDecisionResolverRegistry 摸牌時查詢的規則選擇流程；預設為沒有任何規則選擇。
 * @param winCelebrationCueResolverRegistry 和牌展示理由；預設為內建擴充登記的內容。
 * @return 命令路由。
 */
fun bundledGameActionRouter(
    gameRepository: GameRepository,
    moduleRegistry: MahjongModuleRegistry,
    presentationPublisher: GamePresentationPublisher,
    handSortPreferenceStore: HandSortPreferenceStore,
    winPresentationHandoff: WinPresentationHandoff,
    winSettlementDetailResolverRegistry: WinSettlementDetailResolverRegistry,
    postActionExhaustiveDrawResolverRegistry: PostActionExhaustiveDrawResolverRegistry,
    extensionCommandExecutor: ExtensionGameCommandExecutor,
    submitRuleDecisionUseCase: SubmitRuleDecisionUseCase,
    ruleDecisionResolverRegistry: RuleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
    winCelebrationCueResolverRegistry: WinCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
): GameActionRouter {
    val componentRegistry = bundledCoreExtensionRegistries().componentRegistry
    return GameActionRouter(
        drawTileUseCase = DrawTileUseCase(gameRepository, moduleRegistry, ruleDecisionResolverRegistry, presentationPublisher, componentRegistry = componentRegistry),
        discardTileUseCase = DiscardTileUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            presentationPublisher = presentationPublisher,
            componentRegistry = componentRegistry,
        ),
        declareTsumoUseCase = DeclareTsumoUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            presentationPublisher = presentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = winCelebrationCueResolverRegistry,
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            componentRegistry = componentRegistry,
        ),
        declareKanUseCase = DeclareKanUseCase(gameRepository, moduleRegistry, presentationPublisher, componentRegistry = componentRegistry),
        respondToDiscardUseCase = RespondToDiscardUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = presentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = winCelebrationCueResolverRegistry,
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            componentRegistry = componentRegistry,
        ),
        respondToRobbingUseCase = RespondToRobbingUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            presentationPublisher = presentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = winCelebrationCueResolverRegistry,
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            componentRegistry = componentRegistry,
        ),
        declareAbortiveDrawUseCase = DeclareAbortiveDrawUseCase(gameRepository, moduleRegistry, presentationPublisher, ExhaustiveDrawSettlementPresentationService(presentationPublisher, moduleRegistry)),
        extensionCommandExecutor = extensionCommandExecutor,
        submitRuleDecisionUseCase = submitRuleDecisionUseCase,
    )
}

/**
 * 測試用的擴充命令執行器，規則元件使用內建擴充登記的內容。
 *
 * @param gameRepository 對局存取。
 * @param moduleRegistry 規則模組。
 * @param presentationPublisher 呈現發布。
 * @param handSortPreferenceStore 手牌排序偏好。
 * @param postActionExhaustiveDrawResolverRegistry 動作後的途中流局。
 * @param registerHandlers 登記擴充命令；預設只有日麻的命令。
 * @return 擴充命令執行器。
 */
fun bundledExtensionGameCommandExecutor(
    gameRepository: GameRepository,
    moduleRegistry: MahjongModuleRegistry,
    presentationPublisher: GamePresentationPublisher,
    handSortPreferenceStore: HandSortPreferenceStore,
    postActionExhaustiveDrawResolverRegistry: PostActionExhaustiveDrawResolverRegistry,
    registerHandlers: (ExtensionGameCommandExecutorRegistry) -> Unit = RiichiMahjongExtension::registerGameCommandHandlers,
): ExtensionGameCommandExecutor = ExtensionGameCommandExecutor(
    registry = ExtensionGameCommandExecutorRegistry().apply {
        registerHandlers(this)
        freeze()
    },
    context = DefaultExtensionGameCommandContext(
        gameRepository = gameRepository,
        moduleRegistry = moduleRegistry,
        handSortPreferenceStore = handSortPreferenceStore,
        postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
        presentationPublisher = presentationPublisher,
        componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
    ),
)
