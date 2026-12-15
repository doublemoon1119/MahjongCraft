package com.doublemoon1119.mahjongcraft.bundled

import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.extension.ExtensionRegistrationSource
import com.doublemoon1119.mahjongcraft.extension.MahjongExtensionBootstrap
import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventPublicMarkerResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueFailureReporter
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistryImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.rule.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.module.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.tile.platform.TileTypeRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.extension.TaiwanMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 驗證內建規則 extension 經由正式啟動流程登記各自的平台無關整合。 */
class BundledMahjongExtensionsTest {
    /** 日麻與台麻依序登記，各自的規則模組與牌種歸在自己名下，空的 registry 不會預先帶有任何規則。 */
    @Test
    fun `bundled extensions register each rule under its own source`() {
        val registries = registries()

        val sources = MahjongExtensionBootstrap.registerAndFreeze(BundledMahjongExtensions.all, registries, builtIn = BuiltInMahjongExtension(), failurePolicy = ExtensionFailurePolicy.Default)

        assertEquals(listOf(null, RiichiMahjongExtension.id, TaiwanMahjongExtension.id), sources.map { it.extensionId })
        assertTrue(sources.first().ids("mahjongcraft:rule_module").isEmpty(), "Core registrations must not carry any bundled rule")
        assertEquals(listOf(RiichiRuleModuleIds.RIICHI, RiichiRuleModuleIds.THREE_PLAYER), sources[1].ids("mahjongcraft:rule_module"))
        assertEquals(listOf(TaiwanRuleModuleIds.TAIWAN), sources[2].ids("mahjongcraft:rule_module"))
        assertTrue(sources[1].ids("mahjongcraft:tile_type").isEmpty(), "Riichi red fives are ordinary fives with a tile feature")
        assertEquals(TaiwanTileTypes.ALL.map { it.toString() }.sorted(), sources[2].ids("mahjongcraft:tile_type"))
        assertIs<RiichiRuleModule>(registries.moduleRegistry.getModule(RiichiRuleConfig()))
        assertIs<ThreePlayerRiichiRuleModule>(registries.moduleRegistry.getModule(ThreePlayerRiichiRuleConfig()))
        assertIs<TaiwanRuleModule>(registries.moduleRegistry.getModule(TaiwanRuleConfig()))
    }

    /** 日麻的規則狀態、擴充動作、對手模型與結算整合都登記在日麻名下，台麻只登記自己的規則設定與牌河。 */
    @Test
    fun `riichi integrations stay with riichi and taiwan registers only its own formats`() {
        val registries = registries()
        val sources = MahjongExtensionBootstrap.registerAndFreeze(BundledMahjongExtensions.all, registries, builtIn = BuiltInMahjongExtension(), failurePolicy = ExtensionFailurePolicy.Default)
        val riichi = sources[1]
        val taiwan = sources[2]

        listOf(
            "mahjongcraft:opponent_model",
            "mahjongcraft:game_command",
            "mahjongcraft:post_action_exhaustive_draw_resolver",
            "mahjongcraft:win_settlement_detail_resolver",
            "mahjongcraft:game_event_public_marker_resolver",
            "mahjongcraft:win_celebration_cue_resolver",
        ).forEach { categoryId -> assertTrue(riichi.ids(categoryId).isNotEmpty(), "Riichi should register $categoryId") }
        assertEquals(
            expected = listOf(RiichiRuleModuleIds.RIICHI, RiichiRuleModuleIds.THREE_PLAYER),
            actual = riichi.ids("mahjongcraft:game_event_public_marker_resolver"),
        )
        assertTrue(riichi.ids("mahjongcraft:persistence_dto").any { "riichi/player/declaration" in it })
        assertTrue(riichi.ids("mahjongcraft:persistence_dto").none { "riichi/player_state" in it })
        assertTrue(
            actual = riichi.ids("mahjongcraft:component").containsAll(
                elements = listOf(
                    "value:mahjongcraft:riichi/player/declaration",
                    "value:mahjongcraft:riichi/player/permanent_furiten",
                    "value:mahjongcraft:riichi/player/pao_liability",
                ),
            ),
        )
        assertTrue(taiwan.ids("mahjongcraft:persistence_dto").all { "taiwan" in it })
        assertTrue(taiwan.ids("mahjongcraft:network_dto").all { "taiwan" in it })
    }

    /** 日麻與台麻都有一局、東風戰、半莊與一般流局；兩者的封包格式以各自的命名空間名稱登記，同時載入不衝突。 */
    @Test
    fun `same-named riichi and taiwan formats register under their own namespaces`() {
        val sources = MahjongExtensionBootstrap.registerAndFreeze(BundledMahjongExtensions.all, registries(), builtIn = BuiltInMahjongExtension(), failurePolicy = ExtensionFailurePolicy.Default)

        listOf(sources[1] to "riichi", sources[2] to "taiwan").forEach { (source, rule) ->
            val expected = listOf("one_game", "east", "two_winds").map { "game_length:mahjongcraft:$rule/game_length/$it" } +
                "exhaustive_draw_reason:mahjongcraft:$rule/exhaustive_draw_reason/normal" +
                "rule_config:mahjongcraft:$rule/rule_config" +
                "score_config:mahjongcraft:$rule/score_config"
            val actual = source.ids("mahjongcraft:network_dto")
            assertTrue(actual.containsAll(expected), "Missing ${expected - actual.toSet()} in $actual")
        }
    }

    /**
     * 取得這個來源在指定分類中登記的 ID。沒有登記時為空清單。
     *
     * @param categoryId 要查詢的登記分類 ID。
     * @return 該分類登記的 ID 清單。
     */
    private fun ExtensionRegistrationSource.ids(categoryId: String): List<String> = categories.firstOrNull { it.id == categoryId }?.registrationIds.orEmpty()

    /** 所有子 registry 皆為空的測試集合。 */
    private fun registries(): CoreExtensionRegistries {
        val moduleRegistry = MahjongModuleRegistryImpl()
        val componentRegistry = ComponentRegistryImpl()
        val gameActionAiRegistry = ExtensionGameActionAiRegistry(moduleRegistry)
        val opponentModelRegistry = OpponentModelRegistry()
        return CoreExtensionRegistries(
            moduleRegistry = moduleRegistry,
            tileTypeRegistry = TileTypeRegistryImpl(),
            componentRegistry = componentRegistry,
            networkRegistries = DefaultNetworkDtoRegistries(),
            persistenceRegistries = emptyPersistenceRegistries(),
            winCelebrationCueResolverRegistry = WinCelebrationCueResolverRegistryImpl(ExtensionFailurePolicy.Default, WinCelebrationCueFailureReporter.NONE),
            gameActionAiRegistry = gameActionAiRegistry,
            aiStrategyRegistry = MahjongAiStrategyRegistryImpl(
                defaultKey = RandomAiStrategy.KEY,
                services = RegisteredAiStrategyServices(
                    moduleRegistry = moduleRegistry,
                    extensionActionRegistry = gameActionAiRegistry,
                    opponentModelRegistry = opponentModelRegistry,
                ),
            ),
            opponentModelRegistry = opponentModelRegistry,
            gameActionCommandFactoryRegistry = ExtensionGameActionCommandFactoryRegistry(),
            gameCommandRegistry = ExtensionGameCommandExecutorRegistry(),
            postReactionRoundOutcomeResolverRegistry = PostReactionRoundOutcomeResolverRegistry(),
            postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry(),
            ruleDecisionResolverRegistry = RuleDecisionResolverRegistry(),
            winRoundContinuationResolverRegistry = WinRoundContinuationResolverRegistry(),
            winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE),
            gameEventPublicMarkerResolverRegistry = GameEventPublicMarkerResolverRegistry(),
        )
    }
}
