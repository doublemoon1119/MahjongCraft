package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryScopeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundPositionDto
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryDiscardMarkerDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayCallVoices
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryTileSetAsideDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character.ClientAiCharacterPreviews
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.concurrency.ClientThreadCoroutineDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.HandReadinessRows
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRendererFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowsePage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryParticipantPresentationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryRoundEventPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryRequestGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.HistoryArchiveStatusTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.HistoryQueryTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayDrawnTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySeatViewState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySoundCategory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySpeed
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeInfoPanels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerProfileResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.RoundInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tableprop.ClientTablePropPreviews
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.SittingHeightRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundOutcomeDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.sound.GameActionSoundPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleWordingRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import kotlin.uuid.Uuid

/**
 * 歷史快捷鍵、聊天及指令共用的延後開啟入口。
 *
 * @property transport 歷史連線配對與工作階段版本。
 * @property participants 玩家名稱與頭像解析。
 * @property ruleNames 規則名稱 registry。
 * @property configResolver 將歷史開局設定轉為唯讀欄位的呈現解析器。
 * @property networkRegistries 解碼歷史規則設定的正式網路註冊表。
 * @property moduleRegistry 解析歷史規則的牌面顯示順序。
 * @param actionVocabulary 歷史動作的規則專屬名稱來源。
 * @param exhaustiveDrawReasons 流局原因名稱與玩家結算身分用語來源。
 * @param roundOutcomes 規則特殊本局結果名稱來源。
 * @property discardMarkers 牌河公開標記的呈現方式來源。
 * @property settlementTemplates 結算明細欄位的規則專屬標題來源。
 * @property tileFaces 共用 GUI 牌面 renderer。
 * @property sceneRenderers 建立牌桌場景的繪製器。
 * @property roundInfoPanel 本局資訊的文字來源。
 * @property infoPanels 回放中某一家的視角固定在畫面上的資訊的繪製器。
 * @property readinessRows 排出回放中各家聽的牌。
 * @property tileAssets 牌種與 Minecraft 素材的映射來源。
 * @param ruleDecisionNames 規則選擇選項的顯示名稱來源。
 * @property setAsideDisplays 移出牌區標題與換牌用語來源。
 * @param ruleWordings 依規則選擇共用文字說法的來源。
 * @param indicatorTexts 規則自訂的玩家結算狀態與收付原因的文字來源。
 * @property tileDisplayNames 牌面提示中牌名的查詢來源。
 * @property ruleCatalogue 從規則設定頁開啟規則一覽。
 * @property archiveStatus 保存狀態查詢。
 * @property dispatcher 客戶端主執行緒排程。
 * @property tileLayoutProfiles 規則的桌面牌位配置，供牌桌場景擺牌。
 * @property playerProfiles 牌桌場景中真人玩家模型的皮膚來源。
 * @property characterPreviews 牌桌場景中 AI 角色預覽模型的來源。
 * @property sittingHeights 各種實體的坐姿高度，決定牌桌場景中 AI 角色坐在凳子上的位置。
 * @property tablePropPreviews 牌桌場景中桌上物件的實體來源。
 * @property clientConfig 玩家的顯示設定，例如牌桌場景的最新捨牌與同種牌提示。
 * @property actionSounds 規則動作的宣告語音，供回放播放。
 * @property requestGate 同一 client 連線共用的歷史查詢送出 gate。
 * @property clock 查詢節流、保存狀態冷卻與畫面提示計時的時鐘。
 */
class HistoryScreenController internal constructor(
    private val transport: HistoryQueryTransport,
    private val participants: HistoryParticipantPresentationResolver,
    private val ruleNames: RuleModuleDisplayNameRegistry,
    private val configResolver: GameConfigPresentationResolver,
    private val networkRegistries: NetworkDtoRegistries,
    private val moduleRegistry: MahjongModuleRegistry,
    actionVocabulary: GameActionVocabularyRegistry,
    exhaustiveDrawReasons: ExhaustiveDrawReasonDisplayNameRegistry,
    roundOutcomes: RoundOutcomeDisplayNameRegistry,
    private val discardMarkers: HistoryDiscardMarkerDisplayRegistry,
    private val settlementTemplates: WinSettlementPresentationTemplateRegistry,
    private val tileFaces: MahjongTileFaceRenderer,
    private val sceneRenderers: GuideSceneRendererFactory,
    private val roundInfoPanel: RoundInfoPanelRenderer,
    private val infoPanels: MouseModeInfoPanels,
    private val readinessRows: HandReadinessRows,
    private val tileAssets: MinecraftTileAssetRegistry,
    ruleDecisionNames: RuleDecisionDisplayNameRegistry,
    private val setAsideDisplays: HistoryTileSetAsideDisplayRegistry,
    ruleWordings: RuleWordingRegistry,
    indicatorTexts: PublicPlayerIndicatorTextResolver,
    private val tileDisplayNames: TileDisplayNameRegistry,
    private val ruleCatalogue: RuleCatalogueScreenController,
    private val archiveStatus: HistoryArchiveStatusTransport,
    private val dispatcher: ClientThreadCoroutineDispatcher,
    private val tileLayoutProfiles: TableTileLayoutProfileRegistry,
    private val playerProfiles: ClientPlayerProfileResolver,
    private val characterPreviews: ClientAiCharacterPreviews,
    private val sittingHeights: SittingHeightRegistry,
    private val tablePropPreviews: ClientTablePropPreviews,
    private val clientConfig: MahjongClientConfigStore,
    private val actionSounds: GameActionSoundPresentationRegistry,
    private val requestGate: ClientHistoryRequestGate,
    private val clock: MonotonicClock,
) : HistoryScreenAutomation {

    /** 單局事件頁與牌面頁共用的事件文字呈現。 */
    private val eventPresenter = HistoryRoundEventPresenter(
        actionVocabulary = actionVocabulary,
        exhaustiveDrawReasons = exhaustiveDrawReasons,
        roundOutcomes = roundOutcomes,
        ruleDecisionNames = ruleDecisionNames,
        setAsideDisplays = setAsideDisplays,
        ruleWordings = ruleWordings,
        indicatorTexts = indicatorTexts,
    )

    /** 等待下一個 tick 的單一開啟要求。 */
    private var pending: OpenRequest? = null

    /** 目前唯一的瀏覽 session。 */
    private var active: HistoryBrowseSession? = null

    /** 避免重複註冊事件。 */
    private var registered = false

    /**
     * 在客戶端初始化時註冊一次延後開啟與失效檢查。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        if (registered) return
        registered = true
        events.onClientTickEnd(::tick)
    }

    /** 指令或快捷鍵入口不保留聊天畫面。 */
    fun openFromCommand() = requestOpen(null)

    /**
     * 開啟歷史列表，關閉時回到 [returnScreen]。
     *
     * @param returnScreen 開啟歷史列表的畫面。開啟前已被其他畫面取代時不開啟。
     */
    fun openFrom(returnScreen: Screen) = requestOpen(returnScreen)

    /**
     * 從結算排名聊天入口開啟歷史列表。無效或缺少對局識別碼時仍開啟一般列表。
     *
     * @param matchId 欲優先查找的對局 UUID。無效值會被忽略。
     */
    fun openFromMatchResult(matchId: String?) {
        val validatedMatchId = matchId?.let { runCatching { Uuid.parse(it).toString() }.getOrNull() }
        active?.let {
            it.openMatchResult(validatedMatchId)
            return
        }
        requestOpen(null, validatedMatchId)
    }

    /**
     * 接受目前連線的一項開啟意圖，不在輸入 callback 內替換 Screen。
     *
     * @param parent 關閉後返回的畫面。指令、快捷鍵與聊天入口為 null。
     * @param matchId 已驗證的對局識別碼。一般列表為 null。
     */
    private fun requestOpen(parent: Screen?, matchId: String? = null) {
        val client = Minecraft.getInstance()
        val connection = client.connection ?: return
        if (client.level == null || client.player == null || active != null) return
        pending = OpenRequest(parent, connection, transport.sessionRevision.value, matchId)
    }

    /**
     * 下一 tick 才開啟，並拒絕原連線或原設定頁已失效的要求。
     *
     * @param client 客戶端執行環境。
     */
    private fun tick(client: Minecraft) {
        active?.tick()
        val request = pending ?: return
        pending = null
        if (!request.isValid(client.connection, transport.sessionRevision.value)) return
        if (client.level == null || client.player == null || active != null) return
        if (request.parent != null && client.screen !== request.parent) return
        val session = HistoryBrowseSession(
            transport = transport,
            archiveStatus = archiveStatus,
            participants = participants,
            ruleNames = ruleNames,
            configResolver = configResolver,
            networkRegistries = networkRegistries,
            moduleRegistry = moduleRegistry,
            eventPresenter = eventPresenter,
            setAsideDisplays = setAsideDisplays,
            discardMarkers = discardMarkers,
            settlementTemplates = settlementTemplates,
            tileFaces = tileFaces,
            sceneRenderers = sceneRenderers,
            roundInfoPanel = roundInfoPanel,
            infoPanels = infoPanels,
            readinessRows = readinessRows,
            tileAssets = tileAssets,
            tileDisplayNames = tileDisplayNames,
            ruleCatalogue = ruleCatalogue,
            tileLayoutProfiles = tileLayoutProfiles,
            playerProfiles = playerProfiles,
            characterPreviews = characterPreviews,
            sittingHeights = sittingHeights,
            tablePropPreviews = tablePropPreviews,
            clientConfig = clientConfig,
            callVoices = HistoryReplayCallVoices(actionSounds),
            dispatcher = dispatcher,
            parent = request.parent,
            initialMatchId = request.matchId,
            onClosed = { active = null },
            requestGate = requestGate,
            clock = clock,
        )
        active = session
        session.open()
    }

    override fun automationOpenPending(): Boolean = pending != null

    override fun automationSnapshot(): HistoryScreenAutomationSnapshot? {
        val session = active?.takeIf { it.isOpen } ?: return null
        val state = session.controller.state.value
        val round = state.selectedRoundNumber?.let(state.rounds::get)
        val replay = state.replay
        val status = when (state.page) {
            HistoryBrowsePage.LIST, HistoryBrowsePage.FILTERS -> state.list.status
            HistoryBrowsePage.SUMMARY -> state.summary?.status
            HistoryBrowsePage.RULE_SETTINGS -> state.ruleSettings?.status
            HistoryBrowsePage.ROUND_EVENTS -> round?.eventsStatus
            HistoryBrowsePage.ROUND_STATE -> round?.stateStatus
            HistoryBrowsePage.ROUND_REPLAY -> replay?.status
        }
        return HistoryScreenAutomationSnapshot(
            page = HistoryScreenAutomationPage.valueOf(state.page.name),
            loading = status == HistoryBrowseStatus.Loading || (replay != null && replay.eventsStatus == HistoryBrowseStatus.Loading),
            failed = status is HistoryBrowseStatus.Failed || replay?.eventsStatus is HistoryBrowseStatus.Failed,
            listedMatchIds = state.list.entries.map { it.matchId },
            participantIds = state.summary?.detail?.summary?.participants.orEmpty().map { it.playerId },
            roundCount = state.summary?.detail?.rounds?.size,
            replayStep = replay?.step,
            replayStepReady = replay?.state != null && replay.status == HistoryBrowseStatus.Ready,
            replayTransactions = if (replay?.eventsStatus == HistoryBrowseStatus.Ready) replay.eventPages.flatMap { it.transactions } else null,
            replayStepFrames = replay?.state?.stepFrames?.size,
            replaySettledStep = (Minecraft.getInstance().screen as? HistoryReplayScreen)?.settledStep,
        )
    }

    override fun automationShowAllMatches(): Boolean {
        val controller = active?.controller ?: return false
        val state = controller.state.value
        return state.allowAll && controller.updateQuery(state.query.copy(scope = HistoryQueryScopeDto.ALL))
    }

    override fun automationNextPage(): Boolean = active?.controller?.nextPage() == true

    override fun automationOpenSummary(matchId: String): Boolean = active?.openSummary(matchId) == true

    override fun automationOpenRuleSettings(): Boolean = active?.openRuleSettings() == true

    override fun automationBackToSummary(): Boolean = active?.backToSummary() == true

    override fun automationOpenRound(roundNumber: Int): Boolean = active?.openRound(roundNumber) == true

    override fun automationOpenRoundState(transactionIndex: Int?): Boolean = active?.openRoundState(transactionIndex?.let(HistoryRoundPositionDto::AfterTransaction) ?: HistoryRoundPositionDto.Initial) == true

    override fun automationBackToRound(): Boolean {
        val session = active ?: return false
        return if (session.controller.state.value.page == HistoryBrowsePage.ROUND_REPLAY) session.backFromReplay() else session.backToRound()
    }

    override fun automationOpenReplay(step: Int): Boolean = active?.openReplay(step) == true

    override fun automationReplayTo(step: Int): Boolean = active?.controller?.replayTo(step) == true

    override fun automationReplayNext(): Boolean {
        val replay = Minecraft.getInstance().screen as? HistoryReplayScreen ?: return false
        replay.next()
        return true
    }

    override fun automationReplaySpeed(fastest: Boolean): Boolean {
        val session = active ?: return false
        session.replayPlayback.speed = if (fastest) HistoryReplaySpeed.entries.maxBy { it.multiplier } else HistoryReplaySpeed.NORMAL
        return true
    }

    override fun automationOpenReplayVisibility(): Boolean {
        val replay = Minecraft.getInstance().screen as? HistoryReplayScreen ?: return false
        replay.openVisibility()
        return Minecraft.getInstance().screen is HistoryReplayVisibilityScreen
    }

    override fun automationOpenReplaySounds(): Boolean {
        val replay = Minecraft.getInstance().screen as? HistoryReplayScreen ?: return false
        return active?.openReplaySounds(replay) == true
    }

    override fun automationPlayReplayCalls(on: Boolean): Boolean {
        val session = active ?: return false
        session.replaySounds.set(HistoryReplaySoundCategory.CALLS, on)
        return true
    }

    override fun automationShowReplayPanels(shown: Boolean): Boolean {
        val session = active ?: return false
        if (Minecraft.getInstance().screen !is HistoryReplayScreen) return false
        val players = session.controller.state.value.replay?.state?.players ?: return false
        listOf(session.replayVisibility.freePanels, session.replayVisibility.seatPanels).forEach { panels ->
            panels.roundInfo = shown
            players.forEach { player -> panels.setPlayerInfo(player.initialSeatIndex, shown) }
        }
        return true
    }

    override fun automationShowReplayTiles(wall: Boolean, projection: Boolean): Boolean {
        val session = active ?: return false
        if (Minecraft.getInstance().screen !is HistoryReplayScreen) return false
        session.replayVisibility.wall = wall
        session.replayVisibility.tileProjection = projection
        return true
    }

    override fun automationShowReplayHandAnalysis(waits: Boolean, dealInTiles: Boolean): Boolean {
        val session = active ?: return false
        if (Minecraft.getInstance().screen !is HistoryReplayScreen) return false
        session.replayVisibility.waits = waits
        session.replayVisibility.dealInTiles = dealInTiles
        return true
    }

    override fun automationReplayWaitingSeats(): Set<Int> = (Minecraft.getInstance().screen as? HistoryReplayScreen)?.waitingSeats.orEmpty()

    override fun automationReplayDrawnTiles(): HistoryReplayDrawnTiles? = (Minecraft.getInstance().screen as? HistoryReplayScreen)?.drawnTiles

    override fun automationViewReplaySeat(seat: Int?): Boolean {
        val replay = Minecraft.getInstance().screen as? HistoryReplayScreen ?: return false
        replay.viewSeat(seat)
        return true
    }

    override fun automationReplaySeatView(): HistoryReplaySeatViewState? = (Minecraft.getInstance().screen as? HistoryReplayScreen)?.seatView

    override fun automationReplayViewedSeat(): Int? = (Minecraft.getInstance().screen as? HistoryReplayScreen)?.viewedSeat

    override fun automationReplaySeatPanelAreas(): List<ScreenRectangle> = (Minecraft.getInstance().screen as? HistoryReplayScreen)?.seatPanelAreas.orEmpty()

    override fun automationReplayPlayerPanelPoint(seat: Int): Pair<Double, Double>? = (Minecraft.getInstance().screen as? HistoryReplayScreen)?.playerPanelPoint(seat)

    override fun automationReplayProgressPoint(step: Int): Pair<Double, Double>? = (Minecraft.getInstance().screen as? HistoryReplayScreen)?.progressPoint(step)

    override fun automationReplayScene(): Triple<Double, Double, Float>? {
        val replay = Minecraft.getInstance().screen as? HistoryReplayScreen ?: return null
        val (x, y) = replay.sceneDragPoint() ?: return null
        return Triple(x, y, replay.sceneYawOffset)
    }

    override fun automationExpandRoundStateWall(expanded: Boolean): Boolean {
        val state = Minecraft.getInstance().screen as? HistoryRoundStateScreen ?: return false
        state.setWallExpanded(expanded)
        return true
    }

    override fun automationRoundStateScrollbar(): Triple<Double, Double, Double>? {
        val state = Minecraft.getInstance().screen as? HistoryRoundStateScreen ?: return null
        val (x, y) = state.scrollbarThumbPoint() ?: return null
        return Triple(x, y, state.scrollOffset)
    }

    override fun automationShowReplaySettlement(shown: Boolean): Boolean {
        val replay = Minecraft.getInstance().screen as? HistoryReplayScreen ?: return false
        replay.setSettlementShown(shown)
        return true
    }

    override fun automationReplaySettlementPageCount(): Int = (Minecraft.getInstance().screen as? HistoryReplayScreen)?.settlementPageCount() ?: 0

    override fun automationShowReplaySettlementPage(page: Int): Boolean = (Minecraft.getInstance().screen as? HistoryReplayScreen)?.showSettlementPage(page) == true

    override fun automationScrollRoundEventsTo(transactionIndex: Int): Boolean = (Minecraft.getInstance().screen as? HistoryRoundEventsScreen)?.scrollToTransaction(transactionIndex) == true

    override fun automationClose() {
        active?.close()
    }
}

/**
 * 延後開啟要求的連線身分，避免舊指令在新世界開啟。
 *
 * @property parent 返回畫面。
 * @property connection 執行指令時的網路 handler 身分。
 * @property revision 執行指令時的工作階段版本。
 * @property matchId 聊天入口指定的對局 UUID。一般入口為 null。
 */
internal data class OpenRequest(val parent: Screen?, val connection: Any, val revision: Long, val matchId: String? = null) {
    /**
     * 判斷目前仍是建立要求時的同一連線。
     *
     * @param currentConnection 現在的網路 handler。
     * @param currentRevision 現在的工作階段版本。
     * @return 是否仍可執行此開啟要求。
     */
    fun isValid(currentConnection: Any?, currentRevision: Long): Boolean = connection === currentConnection && revision == currentRevision
}
