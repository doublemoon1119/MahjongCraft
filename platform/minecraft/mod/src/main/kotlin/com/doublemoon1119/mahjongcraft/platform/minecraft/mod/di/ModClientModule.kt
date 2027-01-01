package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.di

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlRequestSender
import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlStateStore
import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlUpdateCoordinator
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterClientStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.flowClientModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlDisplayResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlSettingsOpener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlStatusHudClicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlStatusHudRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.ClientAutomaticControlCommandService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.ClientAutomaticControlRequestPacketSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character.ClientAiCharacterPreviewRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character.ClientAiCharacterPreviews
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character.NativeCharacterPreviewRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.concurrency.ClientCoroutineScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.concurrency.ClientThreadCoroutineDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.ClientConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.HudLayoutCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongHudPreviewRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MouseModeLayoutExampleRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.ThemeCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server.ClientServerConfigRequests
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server.ServerConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.development.ClientResultObservers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionTimerDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.HandReadinessRows
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.GuideScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.GuideScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRendererFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handbook.HandbookScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handbook.MahjongHandbookScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferencePacketSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryParticipantPresentationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryArchiveStatusCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryChatEntryStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryQueryCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryQuerySettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryRequestGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.HistoryArchiveStatusPacketSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.HistoryArchiveStatusSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.HistoryArchiveStatusTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.HistoryQueryPacketSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.HistoryQuerySender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.HistoryQueryTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ShadowPassProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeDicePopupRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeHudPositions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeInfoPanels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeInfoRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeLayoutExamples
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModePointer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModePopupRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeSettingsOpener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeWall
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.objectinfo.ClientObjectInfo
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.objectinfo.ClientObjectInfoText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerProfileResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorIconResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.RoundInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.TableStatusPanelPass
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.TableStatusPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementContinueClicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MouseModeDealInTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.TileFaceProjectionPass
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomConfigScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation.ClientRoomInvitationStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientDecisionPromptStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.ClientPlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.PlayerStatisticsPacketSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.PlayerStatisticsScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.PlayerStatisticsScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.PlayerStatisticsSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.ClientTableSpaceObstructionStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.TableSpaceObstructionRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.status.TableStatusPageController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tableprop.ClientTablePropPreviewRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tableprop.ClientTablePropPreviews
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.MinecraftResourcePackSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ResourcePackSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemePackFinder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientDiscardSettlementTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.DiscardSourceHudRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.HandSortCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.HandTileRenderProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.LatestDiscardHighlightController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.MatchingTileHighlightController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.TileLabelCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.PauseAwareClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.RealTimeClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ClientDisplayConfirmationObservers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ReportedClientVersion
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.iris.client.IrisShadowPassProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.LoaderPlatform
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

/**
 * Minecraft client 使用的 Koin 定義，與載入器無關。
 *
 * 此 module 只由 Minecraft client graph 載入，包含 HUD、renderer 與其他 client-only adapter。dedicated server graph 不載入此 module。
 */
val modClientModule = module {
    includes(flowClientModule, modCommonModule)

    single<ShadowPassProbe> { IrisShadowPassProbe(get()) }
    single<AutomaticControlDisplayResolver>()
    single<AutomaticControlStatusHudRenderer>()
    single<ClientAutoSortHandPreferenceService>()
    single<ClientAutomaticControlCommandService>()
    single {
        ClientAutomaticControlUpdateCoordinator(
            stateStore = get(),
            requestSender = get(),
            clock = get<PauseAwareClientMonotonicClock>(),
        )
    }
    single<AutomaticControlCommand>()
    single<AutomaticControlStatusHudClicks>()
    single<ClientAutoSortHandPreferencePacketSender>() bind ClientAutoSortHandPreferenceSender::class
    single<ClientAutomaticControlRequestPacketSender>() bind ClientAutomaticControlRequestSender::class

    single<ClientRoomInvitationStore>()
    single<RuleCatalogueScreenCommand>()
    single<RuleCatalogueScreenController>()

    single<ClientCoroutineScope>() bind CoroutineScope::class
    single<ClientThreadCoroutineDispatcher>() bind CoroutineDispatcher::class

    single<ClientConfigCommand>()
    single<HudLayoutCommand>()
    single<ThemeCommand>()
    single<MahjongClientConfigScreenController>() binds arrayOf(AutomaticControlSettingsOpener::class, MouseModeSettingsOpener::class)
    single<ServerConfigScreenController>()
    single {
        val json = get<NetworkJson>()
        val clock = get<RealTimeClientMonotonicClock>()
        ClientServerConfigRequests(send = { MahjongChannels.serverConfigRequest.sendToServer(json, it) }, now = clock::now)
    }
    single<HandbookScreenCommand>()
    single<MahjongHandbookScreenController>()
    single<GuideScreenCommand>()
    single<GuideScreenController>()
    single<PlayerStatisticsScreenCommand>()
    single<PlayerStatisticsScreenController>()
    single { MahjongClientConfigStore(get<LoaderPlatform>()) }
    single { ReportedClientVersion(get<LoaderPlatform>().modVersion) }
    single<MahjongHudPreviewRenderer>()

    single<MouseModeCamera>()
    single<MouseModeHudPositions>()
    single<HandReadinessRows>()
    single<MouseModeDealInTiles>()
    single<MouseModeInfoPanels>()
    single<MouseModeInfoRenderer>()
    single<MouseModeLayoutExampleRenderer>() bind MouseModeLayoutExamples::class
    single<MouseModePopupRenderer>()
    single<MouseModeDicePopupRenderer>()
    single<MouseModePointer>()
    single<MouseModeWall>()
    single<MouseModeController>()
    single<MouseModeCommand>()
    single<SettlementContinueClicks>()

    single<ClientDecisionPromptStore>()
    single<DecisionTextResolver>()
    single<DecisionTimerDisplay>()
    single<PlayerDecisionHudController>()

    single<ClientHistoryArchiveStatusCoordinator>() bind HistoryArchiveStatusTransport::class
    single<ClientHistoryChatEntryStore>()
    single<ClientHistoryQueryCoordinator>() bind HistoryQueryTransport::class
    single<ClientHistoryQuerySettings>()
    single<HistoryArchiveStatusPacketSender>() bind HistoryArchiveStatusSender::class
    single<HistoryQueryPacketSender>() bind HistoryQuerySender::class
    single<HistoryScreenCommand>()
    single<HistoryParticipantPresentationResolver>()
    single {
        val transport = get<HistoryQueryTransport>()
        val clock = get<RealTimeClientMonotonicClock>()
        ClientHistoryRequestGate(
            minimumInterval = { transport.minimumInterval.value },
            now = clock::now,
            sessionRevision = { transport.sessionRevision.value },
        )
    }
    single<PlayerStatisticsPacketSender>() bind PlayerStatisticsSender::class
    single {
        val clock = get<RealTimeClientMonotonicClock>()
        ClientPlayerStatisticsQuery(sender = get(), now = clock::now)
    }
    single<HistoryScreenController>()

    single<ClientPlayerDisplayNameResolver>()
    single<ClientPlayerProfileResolver>()

    single<ClientTileAppearanceResolver>()
    single<ClientDisplayConfirmationObservers>()
    single<ClientResultObservers>()
    single<HandTileRenderProbes>()
    single<MahjongTileFaceRenderer>()
    single<ClientAiCharacterPreviewRegistry>()
    single<NativeCharacterPreviewRenderer>()
    single<ClientAiCharacterPreviews>()
    single<ClientTablePropPreviewRegistry>()
    single<ClientTablePropPreviews>()
    single<PlayerPortraitRenderer>()
    single<PublicPlayerIndicatorTextResolver>()
    single { PublicPlayerIndicatorIconResolver(displays = get(), tableProps = get()) }
    single<RoundInfoPanelRenderer>()
    single<TableStatusPanelRenderer>()
    single<TableStatusPanelPass>()
    single<TileFaceProjectionPass>()
    single<TableStatusPageController>()
    single<PlayerInfoPanelRenderer>()
    single<GuideSceneRendererFactory>()

    single<RoomConfigScreenCommand>()

    single<ClientAutomaticControlStateStore>()
    // 客戶端的計時一律使用這個時鐘；伺服器的 tick 時鐘屬於每個存檔，連到專用伺服器時客戶端程序也沒有它。
    single<PauseAwareClientMonotonicClock>() bind MonotonicClock::class
    single<RealTimeClientMonotonicClock>()
    single<AiCharacterClientStateStore>()
    single<ClientMahjongStateStore>()
    single<ClientTableSpaceObstructionStore>()
    single<TableSpaceObstructionRenderer>()

    single<HandSortCommand>()
    single<TileLabelCommand>()
    single<ClientHandTileLayoutController>()
    single<MatchingTileHighlightController>()
    single<ClientDiscardSettlementTracker>()
    single<LatestDiscardHighlightController>()
    single<ThemePackFinder>()
    single<ResourcePackSelection> { MinecraftResourcePackSelection(get<ThemePackFinder>()) }
    single { ThemeSwitcher(get<ResourcePackSelection>()) }
    single<DiscardSourceHudRenderer>()

    single<ClientObjectInfoText>()
    single<ClientObjectInfo>()
}
