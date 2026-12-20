package com.doublemoon1119.mahjongcraft.platform.minecraft.di

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.action.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.random.RoundRandomnessSource
import com.doublemoon1119.mahjongcraft.flow.server.game.round.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomRosterChangePolicy
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

/**
 * 平台為 `:mahjong-flow-server` 組裝的程序層 Koin 定義。
 *
 * - 這裡只放不保存存檔資料的定義：擴充登記的 registry、預設亂數來源與房間成員變更政策。
 * - 屬於每次開啟存檔的 flow 定義寫在 mod 模組的存檔 scope 區塊。它們依賴平台提供的介面，與提供者寫在同一個編譯單元，
 *   Koin 的編譯期檢查才能比對 scope 內的依賴。
 *
 * 各 registry 的內容由 extension bootstrap 登記。`:mahjong-ai` 比照 `:mahjong-logic` 不依賴 Koin，其 registry 在這裡明確建立：
 *
 * - AI 策略 registry 在未知或未指定策略時退回初級。內建策略由 extension bootstrap 登記。
 * - 策略建立時收到的執行期服務由規則模組、擴充動作 AI、對手模型與規則選擇四個 registry 提供。
 * - 對手模型 registry 在規則沒有登記時使用不具規則知識的對手模型。
 */
val flowServerModule = module {
    includes(flowCommonModule)

    single<ExtensionGameActionAiRegistry>()
    single<AiStrategyServices> { RegisteredAiStrategyServices(moduleRegistry = get(), extensionActionRegistry = get(), opponentModelRegistry = get(), ruleDecisionAiRegistry = get()) }
    single<MahjongAiStrategyRegistry> { MahjongAiStrategyRegistryImpl(defaultKey = BuiltInAiStrategyKeys.BEGINNER, services = get()) }
    single<OpponentModelRegistry>()
    single<RuleDecisionAiRegistry>()
    single<ExtensionGameActionCommandFactoryRegistry>()
    single<ExtensionGameCommandExecutorRegistry>()
    single<PostActionExhaustiveDrawResolverRegistry>()
    single<PostReactionRoundOutcomeResolverRegistry>()
    single<WinRoundContinuationResolverRegistry>()
    single<WinSettlementDetailResolverRegistry>()
    single<RoundRandomnessSource> { RoundRandomnessSource.SEEDED }
    single<RoomRosterChangePolicy> { RoomRosterChangePolicy.UNRESTRICTED }
}
