package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.bootstrap

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlUpdateCoordinator
import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerStateStore
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDomainOrNull
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.ai.AiStrategyDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterClientStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSyncPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.toCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.toSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.MahjongCraftBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.ClientSessionLifecycleOwner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlStatusHudClicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.InterfaceBackgroundImages
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character.ClientAiCharacterPreviews
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character.ClientAiSeatInteraction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.ClientConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.HudLayoutCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.ThemeCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server.ClientServerConfigRequests
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server.ServerConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.development.ClientResultObservers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.ClientResultInbox
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.buildMatchResultChatMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.buildRoundResultChatMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.GuideScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.GuideScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handbook.HandbookScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handbook.MahjongHandbookScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryArchiveStatusCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryChatEntryStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryQueryCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryQuerySettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.HistoryQueryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.item.toModelPredicateValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.model.MahjongTileModelLoadingPlugin
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.registerClientReceiver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.registerConnectionReceiver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerProfileResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.SceneEntityTranslucency
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.WinCelebrationEffectEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.WinCelebrationShowcaseEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.MahjongLobbyInfoEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.MahjongPlayerInfoEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.MahjongRoundInfoEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorIconResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.RoundInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.TableStatusPanelPass
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.ExhaustiveDrawSettlementPresentationEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.MatchSettlementPresentationEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementBackdropRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementContinueClicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.WinSettlementPresentationEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.DiceRollPresentationEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongBotEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongDiceEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongRulerEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongRulerTint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongScoringStickEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongSoundTimelineEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongStoolSeatEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileItemRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileSelectionConfirmEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.TablePropTileEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.TileFaceProjectionPass
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomConfigScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation.ClientRoomInvitationPreferenceSync
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation.ClientRoomInvitationStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.isShowingRoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.isShowingRoomForTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientDecisionPromptStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientDecisionReceiver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTableScreens
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTableViewReceiver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.ClientPlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.PlayerStatisticsScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.PlayerStatisticsScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.ClientTableSpaceObstructionStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.TableSpaceObstructionRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.status.TableStatusPageController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tableprop.ClientTablePropPreviews
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientDiscardSettlementTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutBridge
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.HandSortCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.LatestDiscardHighlightController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.MatchingTileHighlightController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.TileLabelCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.PauseAwareClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.MahjongScoringStickItem
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.toCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PlayerIdentityPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomMemberAppearanceSourceRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundOutcomeDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.NoopRenderer
import org.koin.core.Koin
import kotlin.uuid.Uuid

/**
 * 與載入器無關的 client 初始化流程：註冊 client-only 命令、網路接收器、繪製器與客戶端事件。
 *
 * 載入器進入點先安裝自己的收送方式與模型查詢，並完成預覽擴充登記，再呼叫 [initialize]。
 *
 * @property koin 目前執行環境的依賴容器。
 * @property events 載入器提供的客戶端事件。
 * @property registrar 載入器提供的 client 內容註冊方式。
 */
class MahjongCraftClientBootstrap(
    private val koin: Koin,
    private val events: ClientEvents,
    private val registrar: ClientRegistrar,
) {
    /** Client 初始化與網路處理的記錄器。 */
    private val logger = mahjongCraftLogger(MahjongCraftClientBootstrap::class)

    /** 註冊所有 client 內容並掛上客戶端事件。 */
    fun initialize() {
        SceneEntityTranslucency.registerShader(events)
        val characterPreviews = koin.get<ClientAiCharacterPreviews>()
        characterPreviews.initialize(events)
        koin.get<ClientTablePropPreviews>().initialize(events)
        val portraits = koin.get<PlayerPortraitRenderer>()
        events.onClientResourceReload(resourceId("mahjongcraft", "character_portrait_resources")) {
            Minecraft.getInstance().execute { portraits.clearResources() }
        }
        ClientAiSeatInteraction.register(
            registry = koin.get(),
            failures = koin.get(),
            json = koin.get(),
            events = events,
        )

        registrar.registerModelLoading(MahjongTileModelLoadingPlugin)
        registrar.registerItemRenderer(ModItems.MAHJONG_TILE, MahjongTileItemRenderer)
        registrar.registerItemProperty(
            item = ModItems.MAHJONG_SCORING_STICK,
            id = resourceId(MinecraftModMetadata.MOD_ID, "denomination"),
        ) { stack, _, _, _ -> MahjongScoringStickItem.readDenomination(stack).toModelPredicateValue() }
        ModItems.MAHJONG_RULERS.forEach { (color, item) ->
            registrar.registerItemColor(color = { _, _ -> MahjongRulerTint.itemTint(color) }, items = listOf(item))
        }
        val clientConfigStore = koin.get<MahjongClientConfigStore>()
        koin.get<RoomConfigScreenCommand>().register(events)
        initializeClientConfig(clientConfigStore)
        koin.get<MahjongClientConfigScreenController>().register(events)
        koin.get<ServerConfigScreenController>().register(events)
        koin.get<TileLabelCommand>().register(events)
        koin.get<HandSortCommand>().register(events)
        koin.get<AutomaticControlCommand>().register(events)
        koin.get<AutomaticControlStatusHudClicks>().register(events)
        koin.get<ClientConfigCommand>().register(events)
        koin.get<HudLayoutCommand>().register(events)
        koin.get<ThemeCommand>().register(events)
        koin.get<HistoryScreenController>().register(events)
        koin.get<HistoryScreenCommand>().register(events)
        val ruleCatalogueController = koin.get<RuleCatalogueScreenController>().also { it.register(events) }
        koin.get<RuleCatalogueScreenCommand>().register(events)
        koin.get<MahjongHandbookScreenController>().register(events)
        koin.get<HandbookScreenCommand>().register(events)
        koin.get<PlayerStatisticsScreenController>().register(events)
        koin.get<GuideScreenController>().register(events)
        koin.get<MouseModeController>().register(events)
        koin.get<MouseModeCommand>().register(events)
        koin.get<GuideScreenCommand>().register(events)
        koin.get<PlayerStatisticsScreenCommand>().register(events)
        // 點桌子中央的牌算是點面板，要比選牌的操作先處理。
        koin.get<TableStatusPageController>().register(events)
        val decisionHudController = koin.get<PlayerDecisionHudController>()
        decisionHudController.registerEvents(events)
        koin.get<MatchingTileHighlightController>().register(events)
        koin.get<ClientDiscardSettlementTracker>().register(events)
        koin.get<LatestDiscardHighlightController>().register(events)
        koin.get<ThemeSwitcher>().register(events)

        val json = koin.get<NetworkJson>()
        val historyQueries = koin.get<ClientHistoryQueryCoordinator>()
        val historyQuerySettings = koin.get<ClientHistoryQuerySettings>()
        MahjongChannels.historyQuerySettings.registerClientReceiver(json, historyQuerySettings::apply)
        val historyArchiveStatus = koin.get<ClientHistoryArchiveStatusCoordinator>()
        val historyChatEntries = koin.get<ClientHistoryChatEntryStore>()
        MahjongChannels.historyListResponse.registerClientReceiver(
            json = json,
            onRejected = { reply -> historyQueries.rejectResponse(HistoryQueryKind.LIST, reply) },
            handler = historyQueries::applyList,
        )
        MahjongChannels.historySummaryResponse.registerClientReceiver(
            json = json,
            onRejected = { reply -> historyQueries.rejectResponse(HistoryQueryKind.SUMMARY, reply) },
            handler = historyQueries::applySummary,
        )
        MahjongChannels.aiCharacterHistory.registerClientReceiver(json) { payload ->
            if (!historyQueries.acceptsCharacterAppearance(payload.requestId, payload.matchId) || payload.players.size > AiCharacterSyncPayload.MAX_PLAYERS) return@registerClientReceiver
            try {
                val players = payload.players.map { parseCanonicalUuid(it.playerId) to it.toCharacterSnapshot() }
                require(players.distinctBy { it.first }.size == players.size) { "Duplicate historical character player" }
                koin.get<AiCharacterClientStateStore>().rememberHistory(parseCanonicalUuid(payload.matchId), players.toMap())
            } catch (cause: IllegalArgumentException) {
                logger.warn("Rejected invalid historical character appearance", cause)
            }
        }
        MahjongChannels.historyRuleSettingsResponse.registerClientReceiver(
            json = json,
            onRejected = { reply -> historyQueries.rejectResponse(HistoryQueryKind.RULE_SETTINGS, reply) },
            handler = historyQueries::applyRuleSettings,
        )
        MahjongChannels.historyRoundEventsResponse.registerClientReceiver(
            json = json,
            onRejected = { reply -> historyQueries.rejectResponse(HistoryQueryKind.ROUND_EVENTS, reply) },
            handler = historyQueries::applyRoundEvents,
        )
        MahjongChannels.historyRoundStateResponse.registerClientReceiver(
            json = json,
            onRejected = { reply -> historyQueries.rejectResponse(HistoryQueryKind.ROUND_STATE, reply) },
            handler = historyQueries::applyRoundState,
        )
        MahjongChannels.historyArchiveStatusResponse.registerClientReceiver(json, historyArchiveStatus::apply)
        val playerStatistics = koin.get<ClientPlayerStatisticsQuery>()
        MahjongChannels.playerStatisticsResponse.registerClientReceiver(json) { response -> playerStatistics.apply(response) }
        MahjongChannels.statisticsSharingResponse.registerClientReceiver(json) { response -> playerStatistics.apply(response) }
        MahjongChannels.statisticsBadgePinsResponse.registerClientReceiver(json) { response -> playerStatistics.apply(response) }
        MahjongChannels.statisticsPlayersResponse.registerClientReceiver(json) { response -> playerStatistics.apply(response) }
        MahjongChannels.statisticsQuerySettings.registerClientReceiver(json, playerStatistics.settings::apply)
        val serverConfigRequests = koin.get<ClientServerConfigRequests>()
        MahjongChannels.serverConfigResponse.registerClientReceiver(json, serverConfigRequests::receive)
        val networkRegistries = koin.get<NetworkDtoRegistries>()
        val stateStore = koin.get<ClientMahjongStateStore>()
        val characterState = koin.get<AiCharacterClientStateStore>()
        val tableSpaceObstructions = koin.get<ClientTableSpaceObstructionStore>()
        koin.get<TableSpaceObstructionRenderer>().registerEvents(events)
        InterfaceBackgroundImages.register(events)
        WorldPanelDeferral.register(events)
        SettlementBackdropRenderer.register(events)
        koin.get<TableStatusPanelPass>().register(events)
        koin.get<TileFaceProjectionPass>().register(events)
        val handTileLayoutController = koin.get<ClientHandTileLayoutController>()
        ClientHandTileLayoutBridge.activate(handTileLayoutController)
        val automaticControlUpdateCoordinator = koin.get<ClientAutomaticControlUpdateCoordinator>()
        val autoSortHandPreferenceService = koin.get<ClientAutoSortHandPreferenceService>()
        val decisionTimerStore = koin.get<ClientDecisionTimerStateStore>()
        val decisionPromptStore = koin.get<ClientDecisionPromptStore>()
        val tileAssetRegistry = koin.get<MinecraftTileAssetRegistry>()
        val tileFaceRenderer = koin.get<MahjongTileFaceRenderer>()
        val tileAppearanceResolver = koin.get<ClientTileAppearanceResolver>()
        val actionVocabulary = koin.get<GameActionVocabularyRegistry>()
        val moduleRegistry = koin.get<MahjongModuleRegistry>()
        val showcaseRegistry = koin.get<WinCelebrationShowcaseRegistry>()
        val exhaustiveDrawReasonDisplayNames = koin.get<ExhaustiveDrawReasonDisplayNameRegistry>()
        val roundOutcomeDisplayNames = koin.get<RoundOutcomeDisplayNameRegistry>()
        val winSettlementTemplates = koin.get<WinSettlementPresentationTemplateRegistry>()
        val matchSettlementTemplates = koin.get<MatchSettlementPresentationTemplateRegistry>()
        val portraitRenderer = koin.get<PlayerPortraitRenderer>()
        val indicatorTextResolver = koin.get<PublicPlayerIndicatorTextResolver>()
        val indicatorIconResolver = koin.get<PublicPlayerIndicatorIconResolver>()
        val configPresentations = koin.get<GameConfigPresentationRegistry>()
        val configResolver = koin.get<GameConfigPresentationResolver>()
        val ruleNames = koin.get<RuleModuleDisplayNameRegistry>()
        val aiStrategies = koin.get<MahjongAiStrategyRegistry>()
        val aiStrategyNames = koin.get<AiStrategyDisplayNameRegistry>()
        val appearanceSources = koin.get<RoomMemberAppearanceSourceRegistry>()
        val playerNames = koin.get<ClientPlayerDisplayNameResolver>()
        val profileResolver = koin.get<ClientPlayerProfileResolver>()
        val resultInbox = ClientResultInbox()
        val resultObservers = koin.get<ClientResultObservers>()
        val sessionLifecycle = ClientSessionLifecycleOwner(
            clearHistoryQueries = historyQueries::clear,
            clearHistoryArchiveStatus = historyArchiveStatus::clear,
            clearPlayerStatistics = playerStatistics::clear,
            clearServerConfigRequests = serverConfigRequests::clear,
            clearProfiles = profileResolver::clearSession,
            clearHistoryChatEntries = historyChatEntries::clear,
            clearResults = resultInbox::clear,
            clearGameState = {
                stateStore.clear()
                characterState.clear()
                characterPreviews.clear()
                portraits.clearResources()
            },
            clearAutomaticControl = automaticControlUpdateCoordinator::clear,
            clearDecisionTimer = decisionTimerStore::clear,
            clearDecisionPrompt = decisionPromptStore::clear,
            clearDecisionHud = decisionHudController::clear,
            clearTileAppearance = tileAppearanceResolver::clear,
            clearHandTileLayout = ClientHandTileLayoutBridge::clear,
            clearTableSpaceObstruction = tableSpaceObstructions::clear,
        )
        MahjongChannels.aiCharacterSnapshot.registerClientReceiver(json) { payload ->
            try {
                characterState.receive(payload.toSnapshot())
            } catch (cause: IllegalArgumentException) {
                logger.warn("Rejected invalid public character snapshot", cause)
            }
        }
        // 伺服器送來格式錯誤的資料時只記錄第一次，之後同樣的錯誤不再記錄。
        var reportedInvalidIdentity = false
        MahjongChannels.playerIdentity.registerClientReceiver(json) { payload ->
            if (payload.entries.size > PlayerIdentityPayload.MAX_ENTRIES) return@registerClientReceiver
            payload.entries.forEach { entry ->
                val id = parseCanonicalUuidOrNull(entry.playerId)
                if (id == null) {
                    if (!reportedInvalidIdentity) logger.debug("Ignored a player name from the server with an invalid player ID: {}", entry.playerId)
                    reportedInvalidIdentity = true
                    return@forEach
                }
                profileResolver.rememberServerName(id, entry.name)
            }
        }
        MahjongChannels.beginEpoch.registerClientReceiver(json) { payload ->
            if (stateStore.beginEpoch(payload.epoch) == null) return@registerClientReceiver
            characterState.clear()
            automaticControlUpdateCoordinator.clear()
            decisionTimerStore.clear()
            decisionPromptStore.clear()
            decisionHudController.clear()
            handTileLayoutController.beginEpoch()
        }
        val tableScreens = object : ClientTableScreens {
            override fun openRoom(tableId: Uuid) {
                val client = Minecraft.getInstance()
                if (isShowingRoom(client.screen)) return
                client.setScreen(
                    RoomScreen(
                        stateStore = stateStore,
                        characters = characterState,
                        displayNames = koin.get(),
                        clock = koin.get<PauseAwareClientMonotonicClock>(),
                        tableId = tableId,
                        configPresentations = configPresentations,
                        configResolver = configResolver,
                        ruleNames = ruleNames,
                        portraitRenderer = portraitRenderer,
                        aiStrategies = aiStrategies,
                        aiStrategyNames = aiStrategyNames,
                        appearanceSources = appearanceSources,
                        indicatorTextResolver = indicatorTextResolver,
                        indicatorIconResolver = indicatorIconResolver,
                        tileFaces = tileFaceRenderer,
                        json = json,
                        networkRegistries = networkRegistries,
                        profileResolver = profileResolver,
                        ruleCatalogue = ruleCatalogueController,
                        tableSpaceObstructions = tableSpaceObstructions,
                        tableLayoutFit = koin.get(),
                        invitations = koin.get(),
                    ),
                )
            }

            override fun closeFor(tableId: Uuid) {
                val client = Minecraft.getInstance()
                if (isShowingRoomForTable(client.screen, tableId)) client.setScreen(null)
            }
        }
        val tableViews = ClientTableViewReceiver(
            stateStore = stateStore,
            characters = characterState,
            obstructions = tableSpaceObstructions,
            tileAppearances = tileAppearanceResolver,
            automaticControl = automaticControlUpdateCoordinator,
            decisionTimers = decisionTimerStore,
            decisionPrompts = decisionPromptStore,
            screens = tableScreens,
        )
        MahjongChannels.observerView.registerClientReceiver(json, tableViews::receive)
        val decisions = ClientDecisionReceiver(currentEpoch = { stateStore.currentEpoch }, timers = decisionTimerStore, prompts = decisionPromptStore)
        MahjongChannels.observerDecision.registerClientReceiver(json, decisions::receive)
        MahjongChannels.resultNames.registerClientReceiver(json) { connection, key, payload ->
            resultInbox.receiveNames(connection, key, payload)
        }
        MahjongChannels.roundResultIdentity.registerClientReceiver { connection, key ->
            resultObservers.roundIdentityReceived(connection, key)
            resultInbox.receiveRoundIdentity(connection, key)
        }
        MahjongChannels.roundResult.registerConnectionReceiver(json) { connection, payload ->
            val key = resultInbox.receiveRoundBody(connection)
            resultObservers.roundBodyReceived(connection, key, payload)
            if (key == null) return@registerConnectionReceiver
            val player = Minecraft.getInstance().player ?: return@registerConnectionReceiver
            val message = buildRoundResultChatMessage(
                result = payload,
                actionVocabularyRegistry = actionVocabulary,
                roundOutcomeDisplayNameRegistry = roundOutcomeDisplayNames,
                exhaustiveDrawReasonDisplayNameRegistry = exhaustiveDrawReasonDisplayNames,
                playerDisplayName = resultPlayerNames(playerNames, resultInbox, parseCanonicalUuid(payload.gameId), key.match),
            )
            player.sendSystemMessage(message)
            resultObservers.roundLineShown(connection, key)
        }
        MahjongChannels.matchResult.registerClientReceiver(json) { connection, key, payload ->
            if (!resultInbox.receiveMatch(connection, key)) return@registerClientReceiver
            val player = Minecraft.getInstance().player ?: return@registerClientReceiver
            val message = buildMatchResultChatMessage(
                result = payload,
                historyCommand = historyChatEntries.createCommand(key.matchId.toString()),
                playerDisplayName = resultPlayerNames(playerNames, resultInbox, parseCanonicalUuid(payload.gameId), key),
            )
            player.sendSystemMessage(message)
        }
        MahjongChannels.tableOccupancy.registerClientReceiver(json, tableViews::receive)
        MahjongChannels.tableSpaceObstruction.registerClientReceiver(json, tableSpaceObstructions::apply)
        MahjongChannels.handOrderReset.registerClientReceiver(json) { payload -> handTileLayoutController.receive(payload) }
        MahjongChannels.handOrderEntry.registerClientReceiver(json) { payload -> handTileLayoutController.receive(payload) }
        MahjongChannels.automaticControlResyncReply.registerClientReceiver(json) { reply ->
            val domain = reply.toDomainOrNull()
            if (domain == null) {
                logger.warn("Ignored an automatic control resync reply with an invalid ID")
            } else {
                automaticControlUpdateCoordinator.applyResyncReply(domain)
            }
        }
        MahjongChannels.automaticControlUpdateResult.registerClientReceiver(json) { result ->
            val domain = result.toDomainOrNull()
            if (domain == null) {
                logger.warn("Ignored an automatic control update result with an invalid ID")
            } else {
                automaticControlUpdateCoordinator.applyResult(domain)
            }
        }
        koin.get<PauseAwareClientMonotonicClock>().registerEvents(events)
        events.onClientTickEnd { automaticControlUpdateCoordinator.checkTimeout() }
        registrar.registerEntityRenderer(ModEntities.mahjongBot, ::MahjongBotEntityRenderer)
        registrar.registerEntityRenderer(ModEntities.mahjongDice, ::MahjongDiceEntityRenderer)
        registrar.registerEntityRenderer(ModEntities.mahjongSoundTimeline, ::MahjongSoundTimelineEntityRenderer)
        registrar.registerEntityRenderer(ModEntities.mahjongStoolSeat, ::MahjongStoolSeatEntityRenderer)
        registrar.registerEntityRenderer(ModEntities.diceRollPresentation) { context -> DiceRollPresentationEntityRenderer(context, clientConfigStore) }
        registrar.registerEntityRenderer(ModEntities.mahjongScoringStick, ::MahjongScoringStickEntityRenderer)
        registrar.registerEntityRenderer(ModEntities.mahjongRuler, ::MahjongRulerEntityRenderer)
        registrar.registerEntityRenderer(ModEntities.mahjongTileSelectionConfirm, ::MahjongTileSelectionConfirmEntityRenderer)
        registrar.registerEntityRenderer(ModEntities.mahjongRoundInfo) { context ->
            MahjongRoundInfoEntityRenderer(context, koin.get<RoundInfoPanelRenderer>())
        }
        // 面板由 TableStatusPanelPass 在所有實體之前畫，實體本身不畫任何東西。
        registrar.registerEntityRenderer(ModEntities.mahjongTableStatus, ::NoopRenderer)
        registrar.registerEntityRenderer(ModEntities.mahjongPlayerInfo) { context ->
            MahjongPlayerInfoEntityRenderer(context, koin.get<PlayerInfoPanelRenderer>())
        }
        registrar.registerEntityRenderer(ModEntities.mahjongLobbyInfo) { context ->
            MahjongLobbyInfoEntityRenderer(context, ruleNames, clientConfigStore)
        }
        registrar.registerEntityRenderer(ModEntities.winCelebrationEffect, ::WinCelebrationEffectEntityRenderer)
        registrar.registerEntityRenderer(ModEntities.winCelebrationShowcase) { context ->
            WinCelebrationShowcaseEntityRenderer(context, showcaseRegistry, tileFaceRenderer, tileAppearanceResolver)
        }
        val continueClicks = koin.get<SettlementContinueClicks>()
        registrar.registerEntityRenderer(ModEntities.exhaustiveDrawSettlementPresentation) { context ->
            ExhaustiveDrawSettlementPresentationEntityRenderer(context, exhaustiveDrawReasonDisplayNames, portraitRenderer, tileFaceRenderer, playerNames, clientConfigStore, tileAppearanceResolver, indicatorTextResolver, continueClicks)
        }
        registrar.registerEntityRenderer(ModEntities.winSettlementPresentation) { context ->
            WinSettlementPresentationEntityRenderer(context, winSettlementTemplates, portraitRenderer, tileFaceRenderer, playerNames, clientConfigStore, indicatorTextResolver, tileAppearanceResolver, tileAssetRegistry, continueClicks)
        }
        registrar.registerEntityRenderer(ModEntities.matchSettlementPresentation) { context ->
            MatchSettlementPresentationEntityRenderer(context, matchSettlementTemplates, portraitRenderer, playerNames, clientConfigStore, continueClicks)
        }
        registrar.registerEntityRenderer(ModEntities.tablePropTile) { context ->
            TablePropTileEntityRenderer(context, tileFaceRenderer)
        }
        registrar.registerEntityRenderer(ModEntities.mahjongTile) { context ->
            MahjongTileEntityRenderer(
                context = context,
                stateStore = stateStore,
                tileAssetRegistry = tileAssetRegistry,
                tileFaceRenderer = tileFaceRenderer,
                tileAppearanceResolver = tileAppearanceResolver,
                moduleRegistry = moduleRegistry,
                decisionPromptStore = decisionPromptStore,
                configStore = clientConfigStore,
                dealInTiles = koin.get(),
                handTileLayoutController = handTileLayoutController,
                renderProbes = koin.get(),
            )
        }
        MahjongChannels.decisionPreview.registerClientReceiver(json, decisions::receivePreview)
        MahjongChannels.decisionSubmissionResult.registerClientReceiver(json, decisionHudController::handleSubmissionResult)
        val roomInvitations = koin.get<ClientRoomInvitationStore>()
        MahjongChannels.roomInvitationObstacles.registerClientReceiver(json, roomInvitations::receive)
        val invitationPreference = ClientRoomInvitationPreferenceSync(
            accepts = { clientConfigStore.current.roomInvitationsEnabled },
            send = { accepts -> MahjongChannels.acceptRoomInvitations.sendToServer(json, accepts) },
        )
        events.onClientJoin {
            sessionLifecycle.beginSession()
            MahjongChannels.requestSnapshot.sendToServer(json, Unit)
            // 伺服器端的自動整理手牌偏好純記憶體、不撐過伺服器重啟（見 HandSortPreferenceStore KDoc），
            // 每次加入世界都重送一次 client 本地記得的偏好，確保重啟後不需要玩家手動再切一次。
            autoSortHandPreferenceService.restoreToServer()
            invitationPreference.begin()
        }
        events.onClientTickEnd { invitationPreference.tick() }
        events.onClientDisconnect {
            invitationPreference.end()
            roomInvitations.clear()
            sessionLifecycle.endSession()
        }
    }

    /**
     * 結果聊天的玩家名稱解析。有這一場的名稱描述時只用描述，沒有時（例如描述超過上限或已淘汰）改用目前的名稱解析。
     *
     * @param playerNames 玩家名稱解析。
     * @param inbox 收到的名稱描述。
     * @param venueId 對局所在的場地。
     * @param match 結果所屬的場次身分。
     * @return 以玩家與是否由 AI 操控解析名稱的函式。
     */
    private fun resultPlayerNames(
        playerNames: ClientPlayerDisplayNameResolver,
        inbox: ClientResultInbox,
        venueId: Uuid,
        match: ResultMatchKey,
    ): (Uuid, Boolean) -> String {
        val described = inbox.names(match) ?: return { id, isAi -> playerNames.resolve(venueId, id.toString(), isAi) }
        val aiOrder = described.aiPlayerIds.mapNotNull(::parseCanonicalUuidOrNull)
        val appearances = described.players.mapNotNull { character ->
            val id = parseCanonicalUuidOrNull(character.playerId) ?: return@mapNotNull null
            try {
                id to character.toCharacterSnapshot()
            } catch (_: IllegalArgumentException) {
                null
            }
        }.toMap()
        return { id, isAi -> playerNames.described(playerId = id, isAi = isAi, aiOrder = aiOrder, appearances = appearances) }
    }

    /**
     * 載入 client TOML。失敗時 store 會保留程式預設值並記錄詳細錯誤，對稱 [MahjongCraftBootstrap] 的 `initializeServerConfig`。
     *
     * @param configStore client 設定讀取與更新 store。
     */
    private fun initializeClientConfig(configStore: MahjongClientConfigStore) {
        when (val result = configStore.load()) {
            is MahjongClientConfigUpdateResult.Success -> {
                // 使用 SLF4J 參數化訊息，避免對應 log level 關閉時先建立字串。
                if (result.createdDefaultFile) {
                    logger.info("Created and loaded default client config at {}", configStore.path)
                } else {
                    logger.debug("Loaded client config from {}", configStore.path)
                }
            }
            is MahjongClientConfigUpdateResult.Failure -> {
                logger.warn("Using built-in MahjongCraft client config defaults because loading failed: {}", result.message)
            }
        }
    }
}
