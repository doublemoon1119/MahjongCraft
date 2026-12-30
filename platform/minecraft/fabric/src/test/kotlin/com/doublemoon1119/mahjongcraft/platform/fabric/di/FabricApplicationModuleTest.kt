package com.doublemoon1119.mahjongcraft.platform.fabric.di

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModelDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ReadingDepth
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.MahjongAiStrategyRegistrar
import com.doublemoon1119.mahjongcraft.ai.expectation.NeutralOpponentModel
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerStateStore
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventPublicMarkerResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.service.DefaultGameConfigProvider
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.action.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.command.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameDecisionTimeoutService
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerHold
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerSampleSource
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetPlayerDecisionOptionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.round.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolution
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.ResolvedWinContinuation
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverDecisionProjector
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDelivery
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSession
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionAuthority
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.TileTypeRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.GameAchievementResolverRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.ai.AiStrategyDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.ai.AiStrategyDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.ai.v0.AiStrategyDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AiStrategyDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.RegisteredSeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInTablePropKinds
import com.doublemoon1119.mahjongcraft.platform.minecraft.automatic.AutomaticControlDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.catalogue.RuleCatalogueRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionStatusDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.WorldScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.environment.MinecraftEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.MinecraftPresentationRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryDiscardMarkerDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryTileSetAsideDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldStopTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.concurrency.ClientCoroutineScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.concurrency.ClientThreadCoroutineDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ShadowPassProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.PauseAwareClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.DecisionTimerHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.di.modClientModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.LinkageIsolatingExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.MahjongCraftExtensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeExtensionRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.iris.client.IrisShadowPassProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.metadata.RuntimeMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerLifecycleAppCoroutineScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigManager
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.MahjongTileCollisionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.ObserverResultPublication
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.MahjongTableGameActionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.DecisionTimerScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.GameActionCandidateResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.PlayerDecisionPromptFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.AutomaticControlResyncReplySender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.TableLocationPersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.PlayerConnectionLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.BuiltInDefaultGameConfigProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongTableRoomService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomMemberCandidateResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.isSingletonCreated
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.BuiltInSeatProviderIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolSeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolSeatService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.SeatProviderRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.OrphanedTableCleanupService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableLocationValidationService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropKindRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.TickMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldScopeSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PlayerPortraitSourceRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PublicPlayerIndicatorDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomMemberAppearanceSourceRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundOutcomeDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.sound.GameActionSoundPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsItemDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropDescriberRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileEmojiRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileLabelRegistry
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiGameCommand
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.server.dedicated.DedicatedServer
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.scope.Scope
import sun.misc.Unsafe
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證獨立伺服器與客戶端的 Koin 依賴完整、互相隔離，且擴充登記完成後凍結。 */
class FabricApplicationModuleTest {
    /** 每個測試結束後清除全域 Koin 容器，避免依賴登記互相影響。 */
    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    /** 第三方策略與其 Minecraft 顯示名稱由同一個 extension 完成登記，並進入正式使用的 registry。 */
    @Test
    fun `third party ai strategy registers through fabric bootstrap`() {
        val koin = startKoin {
            allowOverride(false)
            modules(fabricServerModule)
        }.koin
        val strategyRegistry = koin.get<MahjongAiStrategyRegistry>()
        val displayNames = koin.get<AiStrategyDisplayNameRegistry>()
        val extension = object : MahjongExtension, MinecraftMahjongExtension {
            /** 測試擴充的識別碼。 */
            override val id: String = "example:ai_strategy"

            /**
             * 此測試不登記規則模組。
             *
             * @param registry 規則模組登記表。
             */
            override fun registerRuleModules(registry: MahjongModuleRegistrar) = Unit

            /**
             * 此測試不登記網路 DTO。
             *
             * @param registries 網路 DTO 登記集合。
             */
            override fun registerNetworkDtos(registries: NetworkDtoRegistrars) = Unit

            /**
             * 此測試不登記持久化 DTO。
             *
             * @param registries 持久化 DTO 登記集合。
             */
            override fun registerPersistenceDtos(registries: PersistenceRegistrars) = Unit

            /**
             * 登記測試用 AI 策略。
             *
             * @param registry AI 策略登記表。
             */
            override fun registerAiStrategies(registry: MahjongAiStrategyRegistrar) {
                registry.register(
                    definition = MahjongAiStrategyDefinition("example:custom_strategy") {
                        RandomAiStrategy(it)
                    },
                )
            }

            /**
             * 登記測試用 AI 策略顯示名稱。
             *
             * @param registry AI 策略顯示名稱登記表。
             */
            override fun registerAiStrategyDisplayNames(registry: AiStrategyDisplayNameRegistrar) {
                registry.register(AiStrategyDisplayNameDefinition("example:custom_strategy", "example.ai.custom_strategy"))
            }
        }

        val result = MahjongCraftExtensions.initialize(
            coreRegistries = koin.get<CoreExtensionRegistries>(),
            presentationRegistries = koin.get<MinecraftPresentationRegistries>(),
            nativeRegistries = koin.get<NativeExtensionRegistries>(),
            mahjongStoolSeatProvider = koin.get<MahjongStoolSeatProvider>(),
            failurePolicy = LinkageIsolatingExtensionFailurePolicy(),
            extensions = listOf(extension),
        )

        // 擴充登記在程序啟動時進行，還沒有開啟中的存檔，不能建立每次開啟存檔才需要的服務。
        assertFalse(koin.isSingletonCreated(WorldEntryServices::class))
        assertFalse(koin.isSingletonCreated(MahjongStoolSeatService::class))
        assertTrue("example:custom_strategy" in strategyRegistry.getAllStrategyKeys())
        assertIs<RandomAiStrategy>(strategyRegistry.resolve("example:custom_strategy", "example:rule"))
        assertEquals("example.ai.custom_strategy", displayNames.find("example:custom_strategy"))
        val extensionSource = result.sources.single { it.extensionId == "example:ai_strategy" }
        assertTrue(extensionSource.categories.any { it.id == "mahjongcraft:ai_strategy" && "example:custom_strategy" in it.registrationIds })
        assertTrue(extensionSource.categories.any { it.id == "mahjongcraft:ai_strategy_display_name" && "example:custom_strategy" in it.registrationIds })
        assertFailsWith<IllegalStateException> {
            strategyRegistry.register(
                definition = MahjongAiStrategyDefinition("example:late") {
                    RandomAiStrategy(it)
                },
            )
        }
    }

    /** 驗證伺服器服務與內建擴充可解析，且不包含客戶端狀態儲存。 */
    @Test
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    fun `server graph resolves gameplay services without client stores`() {
        val koin = startKoin {
            allowOverride(false)
            modules(fabricServerModule)
        }.koin
        val moduleRegistry = koin.get<MahjongModuleRegistry>()
        val networkRegistries = koin.get<NetworkDtoRegistries>()
        val persistenceRegistries = koin.get<PersistenceRegistries>()
        val tileTypeRegistry = koin.get<TileTypeRegistry>()
        val minecraftTileAssetRegistry = koin.get<MinecraftTileAssetRegistry>()
        val aiStrategyDisplayNameRegistry = koin.get<AiStrategyDisplayNameRegistry>()
        val tileDisplayNameRegistry = koin.get<TileDisplayNameRegistry>()
        val ruleModuleDisplayNameRegistry = koin.get<RuleModuleDisplayNameRegistry>()
        val tileEmojiRegistry = koin.get<TileEmojiRegistry>()
        val tileLabelRegistry = koin.get<TileLabelRegistry>()
        val gameActionAiRegistry = koin.get<ExtensionGameActionAiRegistry>()
        val gameActionCommandFactoryRegistry = koin.get<ExtensionGameActionCommandFactoryRegistry>()
        val gameCommandRegistry = koin.get<ExtensionGameCommandExecutorRegistry>()
        val actionVocabularyRegistry = koin.get<GameActionVocabularyRegistry>()
        val automaticControlDisplayRegistry = koin.get<AutomaticControlDisplayRegistry>()
        val decisionStatusDisplayNameRegistry = koin.get<DecisionStatusDisplayNameRegistry>()
        val coreRegistries = koin.get<CoreExtensionRegistries>()
        val presentationRegistries = koin.get<MinecraftPresentationRegistries>()
        val aiStrategyRegistry = koin.get<MahjongAiStrategyRegistry>()
        assertSame(aiStrategyRegistry, coreRegistries.aiStrategyRegistry)
        assertTrue(aiStrategyRegistry.getAllStrategyKeys().isEmpty())
        val opponentModelRegistry = koin.get<OpponentModelRegistry>()
        assertSame(opponentModelRegistry, coreRegistries.opponentModelRegistry)
        assertTrue(opponentModelRegistry.registrationKeys.isEmpty())
        assertSame(koin.get<RuleDecisionAiRegistry>(), coreRegistries.ruleDecisionAiRegistry)
        assertFalse(gameActionAiRegistry.isRegistered(RiichiGameAction.Riichi::class))
        assertFalse(gameActionCommandFactoryRegistry.isRegistered(RiichiGameAction.Riichi::class))
        assertFalse(gameCommandRegistry.isRegistered(RiichiGameCommand::class))
        val result = MahjongCraftExtensions.initialize(
            coreRegistries = coreRegistries,
            presentationRegistries = presentationRegistries,
            nativeRegistries = koin.get<NativeExtensionRegistries>(),
            mahjongStoolSeatProvider = koin.get<MahjongStoolSeatProvider>(),
            failurePolicy = LinkageIsolatingExtensionFailurePolicy(),
            extensions = emptyList(),
        )

        val seatProviders = koin.get<SeatProviderRegistryImpl>()
        val nativeRegistries = koin.get<NativeExtensionRegistries>()
        assertSame(koin.get<TablePropKindRegistry>(), nativeRegistries.tablePropKindRegistry)
        assertSame(seatProviders, nativeRegistries.seatProviderRegistry)
        assertSame(nativeRegistries, koin.get<NativeExtensionRegistries>())
        assertTrue(seatProviders.isFrozen)
        assertSame(
            expected = koin.get<MahjongStoolSeatProvider>(),
            actual = seatProviders.entries().single { it.id == BuiltInSeatProviderIds.MAHJONG_STOOL }.provider,
        )
        assertFailsWith<IllegalStateException> {
            seatProviders.register(RegisteredSeatProvider("example:late", koin.get<MahjongStoolSeatProvider>()))
        }
        assertSame(moduleRegistry, koin.get<MahjongModuleRegistry>())
        assertSame(networkRegistries, koin.get<NetworkDtoRegistries>())
        assertSame(persistenceRegistries, koin.get<PersistenceRegistries>())
        assertSame(tileTypeRegistry, koin.get<TileTypeRegistry>())
        assertSame(minecraftTileAssetRegistry, koin.get<MinecraftTileAssetRegistry>())
        assertSame(aiStrategyDisplayNameRegistry, koin.get<AiStrategyDisplayNameRegistry>())
        assertSame(tileDisplayNameRegistry, koin.get<TileDisplayNameRegistry>())
        assertSame(ruleModuleDisplayNameRegistry, koin.get<RuleModuleDisplayNameRegistry>())
        assertSame(tileEmojiRegistry, koin.get<TileEmojiRegistry>())
        assertSame(tileLabelRegistry, koin.get<TileLabelRegistry>())
        assertSame(moduleRegistry, coreRegistries.moduleRegistry)
        assertSame(tileTypeRegistry, coreRegistries.tileTypeRegistry)
        assertSame(networkRegistries, coreRegistries.networkRegistries)
        assertSame(persistenceRegistries, coreRegistries.persistenceRegistries)
        assertSame(minecraftTileAssetRegistry, presentationRegistries.tileAssetRegistry)
        assertSame(tileDisplayNameRegistry, presentationRegistries.tileDisplayNameRegistry)
        assertSame(automaticControlDisplayRegistry, presentationRegistries.automaticControlDisplayRegistry)
        assertSame(koin.get<RuleCatalogueRegistry>(), presentationRegistries.ruleCatalogueRegistry)
        assertTrue(presentationRegistries.ruleCatalogueRegistry.isFrozen)
        assertSame(koin.get<GameAchievementResolverRegistry>(), presentationRegistries.gameAchievementResolverRegistry)
        assertTrue(presentationRegistries.gameAchievementResolverRegistry.isFrozen)
        assertEquals(FlowerTiles.ALL + TaiwanTileTypes.ALL, tileTypeRegistry.getAll().map { it.id })
        assertTrue(minecraftTileAssetRegistry.isFrozen)
        assertTrue(aiStrategyDisplayNameRegistry.isFrozen)
        assertTrue(tileDisplayNameRegistry.isFrozen)
        assertTrue(ruleModuleDisplayNameRegistry.isFrozen)
        assertTrue(tileEmojiRegistry.isFrozen)
        assertTrue(tileLabelRegistry.isFrozen)
        assertTrue(gameActionAiRegistry.isRegistered(RiichiGameAction.Riichi::class))
        assertTrue(gameActionAiRegistry.isRegistered(RiichiGameAction.PullNorth::class))
        assertEquals(
            expected = setOf(
                RiichiRuleModuleIds.RIICHI,
                RiichiRuleModuleIds.THREE_PLAYER,
                TaiwanRuleModuleIds.TAIWAN,
                SichuanRuleModuleIds.SICHUAN,
                GuobiaoRuleModuleIds.GUOBIAO,
                HongKongRuleModuleIds.HONG_KONG,
            ),
            actual = opponentModelRegistry.registrationKeys,
        )
        assertEquals(setOf(SichuanRuleModuleIds.SICHUAN, GuobiaoRuleModuleIds.GUOBIAO, HongKongRuleModuleIds.HONG_KONG), koin.get<RuleDecisionAiRegistry>().registrationKeys)
        assertEquals(
            expected = listOf(null, "mahjongcraft:riichi", "mahjongcraft:taiwan", "mahjongcraft:sichuan", "mahjongcraft:guobiao", "mahjongcraft:hongkong"),
            actual = result.sources.map { it.extensionId },
        )
        assertTrue(result.sources[0].categories.none { it.id == "mahjongcraft:rule_module" }, "Rule modules must come from their bundled extensions")
        assertTrue(result.sources[0].categories.any { it.id == "mahjongcraft:ai_strategy" })
        assertTrue(result.sources[0].categories.any { it.id == "mahjongcraft:table_prop_kind" })
        assertTrue(result.sources[1].categories.any { it.id == "mahjongcraft:rule_module" && RiichiRuleModuleIds.RIICHI in it.registrationIds })
        assertTrue(result.sources[1].categories.any { it.id == "mahjongcraft:opponent_model" && RiichiRuleModuleIds.RIICHI in it.registrationIds })
        assertTrue(result.sources[2].categories.any { it.id == "mahjongcraft:rule_module" && TaiwanRuleModuleIds.TAIWAN in it.registrationIds })
        assertEquals(
            expected = listOf(BuiltInAiStrategyKeys.BEGINNER, BuiltInAiStrategyKeys.INTERMEDIATE, BuiltInAiStrategyKeys.ADVANCED, RandomAiStrategy.KEY),
            actual = aiStrategyRegistry.getAllStrategyKeys().toList(),
        )
        assertFailsWith<IllegalStateException> {
            aiStrategyRegistry.register(MahjongAiStrategyDefinition("example:late") { error("Late strategies are never created") })
        }
        val riichiOpponentModel = opponentModelRegistry.create(moduleRegistry.getModule(RiichiRuleConfig()), ReadingDepth.BASIC)
        assertFalse(riichiOpponentModel is NeutralOpponentModel, "Riichi must use its registered opponent model")
        assertEquals(ReadingDepth.BASIC, riichiOpponentModel.readingDepth)
        assertFailsWith<IllegalStateException> {
            opponentModelRegistry.register(OpponentModelDefinition("example:late") { _, depth -> NeutralOpponentModel(depth) })
        }
        assertTrue(gameActionCommandFactoryRegistry.isRegistered(RiichiGameAction.Riichi::class))
        assertTrue(gameCommandRegistry.isRegistered(RiichiGameCommand::class))
        assertEquals(
            expected = RiichiTranslationKeys.ACTION_RIICHI,
            actual = actionVocabularyRegistry.find(RiichiRuleModuleIds.RIICHI, RiichiGameAction.Riichi.id)?.labelKey,
        )
        assertTrue(actionVocabularyRegistry.isFrozen)
        assertTrue(automaticControlDisplayRegistry.isFrozen)
        assertTrue(decisionStatusDisplayNameRegistry.find(RiichiRuleModuleIds.RIICHI, WaitingTileAvailabilityIds.WIN_AVAILABLE) != null)
        assertTrue(
            actual = decisionStatusDisplayNameRegistry.find(
                ruleModuleId = RiichiRuleModuleIds.RIICHI,
                statusId = RiichiDiscardReadinessAnalyzer.StatusIds.DISCARD_FURITEN,
            ) != null,
        )
        assertTrue(decisionStatusDisplayNameRegistry.isFrozen)
        assertTrue(presentationRegistries.tablePropDescriberRegistry.find(RiichiRuleModuleIds.RIICHI) != null)
        assertTrue(presentationRegistries.tablePropDescriberRegistry.isFrozen)
        val tablePropKindRegistry = koin.get<TablePropKindRegistry>()
        assertTrue(tablePropKindRegistry.find(BuiltInTablePropKinds.SCORING_STICK) != null)
        assertTrue(tablePropKindRegistry.isFrozen)
        val world = worldScope(koin)
        world.get<TablePropPresenter>()
        world.get<GameFlowCoordinator>()
        world.get<ObserverResultPublication>()
        world.get<ObserverResultDelivery>()
        world.get<DecisionTimerSampleSource>()
        world.get<ObserverDecisionProjector>()
        world.get<AutomaticControlResyncReplySender>()
        assertTrue(world.get<DefaultGameConfigProvider>() is BuiltInDefaultGameConfigProvider)
        world.get<MahjongTableRoomService>()
        assertSame(world.get<ServerSession>().authority, world.get<ServerSessionAuthority>())
        assertSame(world.get<ServerSessionAuthority>().store, world.get<AuthoritativeStateStore>())
        world.get<AuthoritativeStatePersistenceCodec>()
        world.get<AuthoritativeStatePersistence>()
        world.get<TableLocationRegistry>()
        world.get<TableLocationPersistence>()
        world.get<OrphanedTableCleanupService>()
        world.get<TableLifecycleService>()
        world.get<TableLocationValidationService>()
        world.get<ServerLifecycleAppCoroutineScope>()
        world.get<DecisionTimerScheduler>()
        world.get<GetPlayerDecisionOptionsUseCase>()
        world.get<GameActionCandidateResolver>()
        world.get<PlayerDecisionPromptFactory>()
        world.get<MahjongTileCollisionService>()
        world.get<MahjongDiceRollPresenter>()
        world.get<MinecraftServerConfigState>()
        world.get<ServerConfigManager>()
        world.get<ServerConfigCommand>()
        assertNull(koin.getOrNull<ClientMahjongStateStore>())
        assertNull(koin.getOrNull<ClientDecisionTimerStateStore>())
    }

    /** 驗證 registry 集合只包裝既有 single；存檔的服務在同一個存檔內是同一份，不同存檔各自一份。 */
    @Test
    fun `server graph preserves registry identity and service lifetimes`() {
        val koin = startKoin {
            allowOverride(false)
            modules(fabricServerModule)
        }.koin
        val core = koin.get<CoreExtensionRegistries>()
        val presentation = koin.get<MinecraftPresentationRegistries>()

        assertSame(koin.get<MahjongModuleRegistry>(), core.moduleRegistry)
        assertSame(koin.get<TileTypeRegistry>(), core.tileTypeRegistry)
        assertSame(koin.get<NetworkDtoRegistries>(), core.networkRegistries)
        assertSame(koin.get<PersistenceRegistries>(), core.persistenceRegistries)
        assertSame(koin.get<WinCelebrationCueResolverRegistry>(), core.winCelebrationCueResolverRegistry)
        assertSame(koin.get<ExtensionGameActionAiRegistry>(), core.gameActionAiRegistry)
        assertSame(koin.get<MahjongAiStrategyRegistry>(), core.aiStrategyRegistry)
        assertSame(koin.get<OpponentModelRegistry>(), core.opponentModelRegistry)
        assertSame(koin.get<ExtensionGameActionCommandFactoryRegistry>(), core.gameActionCommandFactoryRegistry)
        assertSame(koin.get<ExtensionGameCommandExecutorRegistry>(), core.gameCommandRegistry)
        assertSame(koin.get<PostReactionRoundOutcomeResolverRegistry>(), core.postReactionRoundOutcomeResolverRegistry)
        assertSame(koin.get<PostActionExhaustiveDrawResolverRegistry>(), core.postActionExhaustiveDrawResolverRegistry)
        assertSame(koin.get<RuleDecisionResolverRegistry>(), core.ruleDecisionResolverRegistry)
        assertSame(koin.get<WinRoundContinuationResolverRegistry>(), core.winRoundContinuationResolverRegistry)
        assertSame(koin.get<WinSettlementDetailResolverRegistry>(), core.winSettlementDetailResolverRegistry)
        assertSame(koin.get<GameEventPublicMarkerResolverRegistry>(), core.gameEventPublicMarkerResolverRegistry)
        assertSame(koin.get<PlayerStatisticsItemRegistry>(), core.playerStatisticsItemRegistry)

        assertSame(koin.get<MinecraftTileAssetRegistry>(), presentation.tileAssetRegistry)
        assertSame(koin.get<RuleCatalogueRegistry>(), presentation.ruleCatalogueRegistry)
        assertSame(koin.get<TileDisplayNameRegistry>(), presentation.tileDisplayNameRegistry)
        assertSame(koin.get<TileEmojiRegistry>(), presentation.tileEmojiRegistry)
        assertSame(koin.get<TileLabelRegistry>(), presentation.tileLabelRegistry)
        assertSame(koin.get<GameActionVocabularyRegistry>(), presentation.gameActionVocabularyRegistry)
        assertSame(koin.get<AutomaticControlDisplayRegistry>(), presentation.automaticControlDisplayRegistry)
        assertSame(koin.get<DecisionStatusDisplayNameRegistry>(), presentation.decisionStatusDisplayNameRegistry)
        assertSame(koin.get<GameActionSoundPresentationRegistry>(), presentation.gameActionSoundPresentationRegistry)
        assertSame(koin.get<ExhaustiveDrawReasonDisplayNameRegistry>(), presentation.exhaustiveDrawReasonDisplayNameRegistry)
        assertSame(koin.get<RoundOutcomeDisplayNameRegistry>(), presentation.roundOutcomeDisplayNameRegistry)
        assertSame(koin.get<HistoryDiscardMarkerDisplayRegistry>(), presentation.historyDiscardMarkerDisplayRegistry)
        assertSame(koin.get<HistoryTileSetAsideDisplayRegistry>(), presentation.historyTileSetAsideDisplayRegistry)
        assertSame(koin.get<RuleDecisionDisplayNameRegistry>(), presentation.ruleDecisionDisplayNameRegistry)
        assertSame(koin.get<RoundInfoLineDisplayRegistry>(), presentation.roundInfoLineDisplayRegistry)
        assertSame(koin.get<TablePropDescriberRegistry>(), presentation.tablePropDescriberRegistry)
        assertSame(koin.get<WinCelebrationShowcaseRegistry>(), presentation.winCelebrationShowcaseRegistry)
        assertSame(koin.get<WinSettlementPresentationTemplateRegistry>(), presentation.winSettlementTemplateRegistry)
        assertSame(koin.get<MatchSettlementPresentationTemplateRegistry>(), presentation.matchSettlementTemplateRegistry)
        assertSame(koin.get<AiStrategyDisplayNameRegistry>(), presentation.aiStrategyDisplayNameRegistry)
        assertSame(koin.get<RuleModuleDisplayNameRegistry>(), presentation.ruleModuleDisplayNameRegistry)
        assertSame(koin.get<PlayerPortraitSourceRegistry>(), presentation.playerPortraitSourceRegistry)
        assertSame(koin.get<PublicPlayerIndicatorDisplayRegistry>(), presentation.publicPlayerIndicatorDisplayRegistry)
        assertSame(koin.get<PlayerStatisticsItemDisplayRegistry>(), presentation.playerStatisticsItemDisplayRegistry)
        assertSame(koin.get<RoomMemberAppearanceSourceRegistry>(), presentation.roomMemberAppearanceSourceRegistry)
        assertSame(koin.get<GameConfigPresentationRegistry>(), presentation.gameConfigPresentationRegistry)
        assertSame(koin.get<GameAchievementResolverRegistry>(), presentation.gameAchievementResolverRegistry)

        val world = worldScope(koin)
        assertSame(world.get<AiDecisionExecutor>(), world.get<AiDecisionExecutor>())
        assertSame(world.get<AutomatedAdvanceManager>(), world.get<AutomatedAdvanceManager>())
        assertSame(world.get<AuthoritativeStateStore>(), world.get<AuthoritativeStateStore>())
        assertSame(world.get<GameRepository>(), world.get<GameRepository>())
        assertSame(world.get<ServerLifecycleAppCoroutineScope>(), world.get<ServerLifecycleAppCoroutineScope>())
        assertSame(koin.get<RuntimeMetadata>(), koin.get<RuntimeMetadata>())
        assertSame(koin.get<MinecraftEnvironment>(), koin.get<MinecraftEnvironment>())
        assertSame(world.get<TableLocationRegistry>(), world.get<TableLocationRegistry>())
        assertSame(world.get<MinecraftServerConfigState>(), world.get<MinecraftServerConfigState>())
        assertSame(koin.get<GameConfigPresentationResolver>(), koin.get<GameConfigPresentationResolver>())
        assertSame(world.get<ServerHolder>(), world.get<ServerHolder>())
        assertIs<AiStrategyDisplayNameRegistryImpl>(koin.get<AiStrategyDisplayNameRegistry>())
        assertIs<RuleModuleDisplayNameRegistryImpl>(koin.get<RuleModuleDisplayNameRegistry>())
        assertIs<TileDisplayNameRegistryImpl>(koin.get<TileDisplayNameRegistry>())
        assertSame(world.get<GameFlowCoordinator>(), world.get<GameFlowCoordinator>())
        assertSame(world.get<GetPlayerDecisionOptionsUseCase>(), world.get<GetPlayerDecisionOptionsUseCase>())
        assertNotSame(world.get<GameRepository>(), worldScope(koin).get<GameRepository>())
    }

    /** 驗證客戶端依賴同時提供整合式伺服器服務與客戶端狀態儲存；客戶端的時鐘跟著客戶端，存檔的時鐘跟著伺服器 tick。 */
    @Test
    fun `client graph resolves integrated server services and client stores`() {
        val koin = startKoin {
            allowOverride(false)
            modules(fabricServerModule, modClientModule)
        }.koin

        worldScope(koin).get<GameFlowCoordinator>()
        assertIs<PauseAwareClientMonotonicClock>(koin.get<MonotonicClock>())
        assertIs<TickMonotonicClock>(worldScope(koin).get<MonotonicClock>())
        koin.get<ClientMahjongStateStore>()
        koin.get<ClientDecisionTimerStateStore>()
        assertIs<IrisShadowPassProbe>(koin.get<ShadowPassProbe>())
        assertSame(koin.get<ClientDecisionTimerStateStore>(), koin.get<ClientDecisionTimerStateStore>())
        assertSame(koin.get<RuntimeMetadata>(), koin.get<RuntimeMetadata>())
        assertSame(koin.get<MinecraftEnvironment>(), koin.get<MinecraftEnvironment>())
        val presentation = koin.get<MinecraftPresentationRegistries>()
        assertSame(koin.get<AiStrategyDisplayNameRegistry>(), presentation.aiStrategyDisplayNameRegistry)
        assertSame(koin.get<RuleModuleDisplayNameRegistry>(), presentation.ruleModuleDisplayNameRegistry)
        assertSame(koin.get<TileDisplayNameRegistry>(), presentation.tileDisplayNameRegistry)
        assertIs<AiStrategyDisplayNameRegistryImpl>(presentation.aiStrategyDisplayNameRegistry)
        assertIs<RuleModuleDisplayNameRegistryImpl>(presentation.ruleModuleDisplayNameRegistry)
        assertIs<TileDisplayNameRegistryImpl>(presentation.tileDisplayNameRegistry)
    }

    /** 只以介面取用的服務，在 client 依賴圖（含 integrated server）中解析到預期的實作，且與實作型別取得的是同一個 single。 */
    @Test
    fun `graphs bind services that consumers resolve by interface`() {
        val koin = startKoin {
            allowOverride(false)
            modules(fabricServerModule, modClientModule)
        }.koin

        val world = worldScope(koin)
        assertSame(world.get<BuiltInDefaultGameConfigProvider>(), world.get<DefaultGameConfigProvider>())
        assertSame(koin.get<MahjongStoolSeatProvider>(), koin.get<SeatProvider<*, *>>())
        assertSame(koin.get<ClientCoroutineScope>(), koin.get<CoroutineScope>())
        assertSame(koin.get<ClientThreadCoroutineDispatcher>(), koin.get<CoroutineDispatcher>())
    }

    /**
     * 存檔、玩家進出與旁觀同步等平台服務取用的 flow server 零件，都是這個存檔的 [ServerSession] 建立的那一份。
     *
     * - 只看型別和 session 的某個服務相同的欄位；這些欄位必須正是 session 裡的同一個物件，不能是另外組出來的一份。
     * - 沒有任何欄位的零件不帶 session 狀態，各自建立一份也一樣，不檢查。
     */
    @Test
    fun `platform services use the parts of their own session`() {
        val koin = startKoin {
            allowOverride(false)
            modules(fabricServerModule)
        }.koin
        val world = worldScope(koin)
        val session = world.get<ServerSession>()
        val sessionParts = ServerSession::class.java.methods
            .filter { it.parameterCount == 0 && it.name.startsWith("get") && it.declaringClass == ServerSession::class.java }
            .mapNotNull { it.invoke(session) }
            .filter { hasInstanceFields(it.javaClass) }
        val sessionClasses = sessionParts.mapTo(mutableSetOf()) { it.javaClass }
        val services = listOf(
            world.get<AuthoritativeStatePersistence>(),
            world.get<MahjongTableRoomService>(),
            world.get<PlayerConnectionLifecycleService>(),
            world.get<TableLifecycleService>(),
            world.get<OrphanedTableCleanupService>(),
            world.get<GameActionCandidateResolver>(),
            world.get<MahjongTableGameActionService>(),
            world.get<RoomMemberCandidateResolver>(),
        )

        for (service in services) {
            val parts = fieldValues(service).filter { it.javaClass in sessionClasses }
            assertTrue(parts.isNotEmpty(), "${service.javaClass.simpleName} uses no session part")
            for (part in parts) {
                assertTrue(
                    actual = sessionParts.any { it === part },
                    message = "${service.javaClass.simpleName} uses a ${part.javaClass.simpleName} from another session",
                )
            }
        }
    }

    /** 登記到存檔的決策計時停住條件，同時讓決策逾時與決策可用狀態兩邊看到。 */
    @Test
    fun `a registered decision timer hold reaches the timeout and availability services`() {
        val koin = startKoin {
            allowOverride(false)
            modules(fabricServerModule)
        }.koin
        val world = worldScope(koin)
        val venueId = Uuid.random()
        world.get<DecisionTimerHolds>().register { it == venueId }

        for (service in listOf(world.get<GameDecisionTimeoutService>(), world.get<GameDecisionAvailabilityService>())) {
            val hold = fieldValues(service).filterIsInstance<DecisionTimerHold>().single()
            assertTrue(hold.holds(venueId), "${service.javaClass.simpleName} does not see the registered hold")
            assertFalse(hold.holds(Uuid.random()))
        }
    }

    /**
     * 讀出物件自己與父類別宣告的所有欄位值。
     *
     * @param target 要讀的物件。
     * @return 不為 null 的欄位值。
     */
    private fun fieldValues(target: Any): List<Any> = instanceFields(target.javaClass)
        .mapNotNull { field -> field.apply { isAccessible = true }.get(target) }
        .toList()

    /**
     * 型別自己或父類別是否宣告了實例欄位。
     *
     * @param type 要檢查的型別。
     * @return 有實例欄位時為 true。
     */
    private fun hasInstanceFields(type: Class<*>): Boolean = instanceFields(type).any()

    /**
     * 列出型別自己與父類別宣告的實例欄位。
     *
     * @param type 要列的型別。
     * @return 非 static 的欄位。
     */
    private fun instanceFields(type: Class<*>): Sequence<Field> = generateSequence(type) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }
        .filterNot { Modifier.isStatic(it.modifiers) }

    /**
     * 建立一個存檔 scope，來源物件帶一個略過建構的伺服器與不判定任何情況的胡牌後續判定。
     *
     * @param koin 已啟動的 Koin。
     * @return 新的存檔 scope。
     */
    private fun worldScope(koin: Koin): Scope {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
        val unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe
        val source = WorldScopeSource(unsafe.allocateInstance(DedicatedServer::class.java) as DedicatedServer)
        source.completeWinRoundContinuation(
            resolution = object : WinRoundContinuationResolution {
                override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): ResolvedWinContinuation = ResolvedWinContinuation(directive = WinRoundDirective.EndRound, wonTileAreaId = null)
            },
        )
        // 開存檔流程在建立服務之前一定提供這次存檔的停止時限。
        source.prepare(WorldStopTimings::class, WorldStopTimings())
        return koin.createScope<WorldScope>(scopeId = "world-${Uuid.random()}", source = source)
    }
}
