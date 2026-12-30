package com.doublemoon1119.mahjongcraft.extension

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventPublicMarkerResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueFailureReporter
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistryImpl
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.action.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.TileTypeRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.guobiao.extension.GuobiaoMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.extension.HongKongMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongRuleModule
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.extension.SichuanMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.extension.TaiwanMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 驗證隨 MahjongCraft 發布的規則 extension 經由正式啟動流程登記各自的平台無關整合。 */
class BuiltInRuleExtensionsRegistrationTest {
    /** 隨 MahjongCraft 發布的規則 extension，依登記順序排列。 */
    private val ruleExtensions = listOf(RiichiMahjongExtension, TaiwanMahjongExtension, SichuanMahjongExtension, GuobiaoMahjongExtension, HongKongMahjongExtension)

    /** 日麻、台麻、四川麻將、國標麻將與香港麻將依序登記，各自的規則模組與牌種歸在自己名下，空的 registry 不會預先帶有任何規則。 */
    @Test
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    fun `each built-in rule registers under its own source`() {
        val registries = registries()

        val sources = MahjongExtensionBootstrap.registerAndFreeze(ruleExtensions, registries, failurePolicy = ExtensionFailurePolicy.Default)

        assertEquals(listOf(null) + ruleExtensions.map { it.id }, sources.map { it.extensionId })
        assertTrue(sources.first().ids("mahjongcraft:rule_module").isEmpty(), "Core registrations must not carry any built-in rule")
        assertEquals(listOf(RiichiRuleModuleIds.RIICHI, RiichiRuleModuleIds.THREE_PLAYER), sources[1].ids("mahjongcraft:rule_module"))
        assertEquals(listOf(TaiwanRuleModuleIds.TAIWAN), sources[2].ids("mahjongcraft:rule_module"))
        assertEquals(listOf(SichuanRuleModuleIds.SICHUAN), sources[3].ids("mahjongcraft:rule_module"))
        assertEquals(listOf(GuobiaoRuleModuleIds.GUOBIAO), sources[4].ids("mahjongcraft:rule_module"))
        assertEquals(listOf(HongKongRuleModuleIds.HONG_KONG), sources[5].ids("mahjongcraft:rule_module"))
        assertEquals(FlowerTiles.ALL.map { it.toString() }.sorted(), sources.first().ids("mahjongcraft:tile_type"))
        assertTrue(sources[1].ids("mahjongcraft:tile_type").isEmpty(), "Riichi red fives are ordinary fives with a tile feature")
        assertEquals(TaiwanTileTypes.ALL.map { it.toString() }.sorted(), sources[2].ids("mahjongcraft:tile_type"))
        assertTrue(sources[4].ids("mahjongcraft:tile_type").isEmpty(), "Guobiao mahjong uses the shared flower tiles")
        assertTrue(sources[5].ids("mahjongcraft:tile_type").isEmpty(), "Hong Kong mahjong uses the shared flower tiles")
        assertIs<RiichiRuleModule>(registries.moduleRegistry.getModule(RiichiRuleConfig()))
        assertIs<ThreePlayerRiichiRuleModule>(registries.moduleRegistry.getModule(ThreePlayerRiichiRuleConfig()))
        assertIs<TaiwanRuleModule>(registries.moduleRegistry.getModule(TaiwanRuleConfig()))
        assertIs<SichuanRuleModule>(registries.moduleRegistry.getModule(SichuanRuleConfig()))
        assertIs<GuobiaoRuleModule>(registries.moduleRegistry.getModule(GuobiaoRuleConfig()))
        assertIs<HongKongRuleModule>(registries.moduleRegistry.getModule(HongKongRuleConfig()))
    }

    /** 公開的啟動流程一律先登記規則中立的內建整合，例如內建 AI 策略，並把它們列為內建來源。 */
    @Test
    fun `rule neutral built-ins register first as the built-in source`() {
        val sources = MahjongExtensionBootstrap.registerAndFreeze(ruleExtensions, registries(), failurePolicy = ExtensionFailurePolicy.Default)

        assertEquals(null, sources.first().extensionId)
        assertEquals(
            expected = setOf(BuiltInAiStrategyKeys.BEGINNER, BuiltInAiStrategyKeys.INTERMEDIATE, BuiltInAiStrategyKeys.ADVANCED, RandomAiStrategy.KEY),
            actual = sources.first().ids(CoreExtensionRegistrationCategoryIds.AI_STRATEGY).toSet(),
        )
        assertTrue(sources.drop(1).all { it.ids(CoreExtensionRegistrationCategoryIds.AI_STRATEGY).isEmpty() })
    }

    /** 日麻的規則狀態、擴充動作、對手模型與結算整合都登記在日麻名下，其他規則只登記自己的格式。 */
    @Test
    fun `riichi integrations stay with riichi and the other rules register only their own formats`() {
        val registries = registries()
        val sources = MahjongExtensionBootstrap.registerAndFreeze(ruleExtensions, registries, failurePolicy = ExtensionFailurePolicy.Default)
        val riichi = sources[1]
        val taiwan = sources[2]

        listOf(
            "mahjongcraft:opponent_model",
            "mahjongcraft:game_command",
            "mahjongcraft:post_action_exhaustive_draw_resolver",
            "mahjongcraft:win_settlement_detail_resolver",
            "mahjongcraft:game_event_public_marker_resolver",
            "mahjongcraft:player_statistics_item",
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
        listOf("sichuan" to sources[3], "guobiao" to sources[4], "hongkong" to sources[5]).forEach { (rule, source) ->
            listOf("mahjongcraft:persistence_dto", "mahjongcraft:network_dto").forEach { categoryId ->
                val ids = source.ids(categoryId)
                assertTrue(ids.isNotEmpty() && ids.all { rule in it }, "$rule should register only its own $categoryId entries: $ids")
            }
        }
    }

    /** 日麻與台麻都有一局、東風戰、半莊與一般流局；兩者的封包格式以各自的命名空間名稱登記，同時載入不衝突。 */
    @Test
    fun `same-named riichi and taiwan formats register under their own namespaces`() {
        val sources = MahjongExtensionBootstrap.registerAndFreeze(ruleExtensions, registries(), failurePolicy = ExtensionFailurePolicy.Default)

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
        val ruleDecisionAiRegistry = RuleDecisionAiRegistry()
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
                    ruleDecisionAiRegistry = ruleDecisionAiRegistry,
                ),
            ),
            opponentModelRegistry = opponentModelRegistry,
            ruleDecisionAiRegistry = ruleDecisionAiRegistry,
            gameActionCommandFactoryRegistry = ExtensionGameActionCommandFactoryRegistry(),
            gameCommandRegistry = ExtensionGameCommandExecutorRegistry(),
            postReactionRoundOutcomeResolverRegistry = PostReactionRoundOutcomeResolverRegistry(),
            postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry(),
            ruleDecisionResolverRegistry = RuleDecisionResolverRegistry(),
            winRoundContinuationResolverRegistry = WinRoundContinuationResolverRegistry(),
            winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE),
            gameEventPublicMarkerResolverRegistry = GameEventPublicMarkerResolverRegistry(),
            playerStatisticsItemRegistry = PlayerStatisticsItemRegistry(),
        )
    }
}
