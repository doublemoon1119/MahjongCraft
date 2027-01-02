package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerStateStore
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionTileOrientationDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ManagedTileClickDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSubmissionResultDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlStatusHudRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudPreviewScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.TableOperationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientDecisionPromptStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.TileSelectionConfirmability
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.promptTileId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.DiscardSourceHudRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.MatchingTileHighlightController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.PauseAwareClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileSelectionConfirmEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileClientClicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.showMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftHudKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 管理操作介面、精簡倒數與手牌分析 HUD 的共用客戶端生命週期。
 *
 * @property timerStore 權威決策倒數狀態。
 * @property timerDisplay 依本地時間產生的倒數顯示。
 * @property promptStore 玩家目前的操作提示。
 * @property tileFaceRenderer 共用牌面繪製器。
 * @property tileAssetRegistry 牌種對應的牌面素材。
 * @property configStore 客戶端呈現設定。
 * @property stateStore 玩家可見的房間與桌況。
 * @property automaticControlStatusHudRenderer 自動操作狀態繪製器。
 * @property discardSourceHudRenderer 準星下方的捨牌來源繪製器。
 * @property playerNames 共用真人普通名稱與 AI 名稱解析器。
 * @property decisionTexts 規則提供的動作文字解析器。
 * @property json 決策提交的封包序列化設定。
 * @param clock 判斷提交等待確認多久的客戶端時間。
 */
class PlayerDecisionHudController(
    private val timerStore: ClientDecisionTimerStateStore,
    private val timerDisplay: DecisionTimerDisplay,
    private val promptStore: ClientDecisionPromptStore,
    private val tileFaceRenderer: MahjongTileFaceRenderer,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
    private val configStore: MahjongClientConfigStore,
    private val stateStore: ClientMahjongStateStore,
    private val automaticControlStatusHudRenderer: AutomaticControlStatusHudRenderer,
    private val discardSourceHudRenderer: DiscardSourceHudRenderer,
    private val playerNames: ClientPlayerDisplayNameResolver,
    val decisionTexts: DecisionTextResolver,
    private val json: NetworkJson,
    clock: PauseAwareClientMonotonicClock,
) {
    /**
     * 使用共用名稱來源解析伺服器沒有附上名稱的觸發玩家，例如名稱需要本地翻譯的 AI 角色。不另行查詢外部服務。
     *
     * @param playerId 來源玩家的 UUID 字串。
     * @return AI 名稱、已知普通名稱或本地化未知玩家名稱。
     */
    fun resolveTriggerPlayerName(playerId: String): String = playerNames.decisionTrigger(Minecraft.getInstance().player?.uuid?.toKotlinUuid(), playerId)

    /**
     * 獨立的操作畫面開著時按下按鍵或滑鼠按鈕，讓其他操作方式先處理。
     *
     * 參數判斷按下的是不是指定的按鍵。已處理時回傳 true。
     */
    var onScreenInput: ((KeyMapping) -> Boolean) -> Boolean = { false }

    /** 玩家以 Esc 暫時收起的 decision key。 */
    private var dismissedDecisionKey: String? = null

    /** 最近已自動開啟過的 decision key。 */
    private var openedDecisionKey: String? = null

    /** 最近播放過提示音的 decision key。 */
    private var announcedDecisionKey: String? = null

    /** 以實體手牌選牌時的本機狀態。 */
    private val tileSelection = DecisionTileSelectionState()

    /** 尚待伺服器 ACK 或後續權威 timer 更新確認的最終提交。 */
    private val submissionTracker = DecisionSubmissionTracker(clock)

    /**
     * 註冊 client tick、實體互動及聊天層前方的 HUD renderer bridge。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun registerEvents(events: ClientEvents) {
        activeController = this
        TileSelectionConfirmability.install(::currentTileSelectionConfirmable)
        ManagedTileClientClicks.handler = ::sendManagedTileClick
        events.onClientTickEnd(::tick)
        events.onHudRenderBeforeChat(::renderBeforeChat)
        events.onClientUseEntity { _, _, _, entity -> useEntity(entity) }
    }

    /**
     * 本機玩家右鍵一個實體：手牌切換選取、打牌或重新開啟操作介面，確認面板送出已選的牌。
     *
     * @param entity 被右鍵的實體。
     * @return 已處理時不是 [InteractionResult.PASS]；不是這裡處理的實體，或要交給伺服器判斷時為 pass。
     */
    fun useEntity(entity: Entity): InteractionResult = if (entity is MahjongTileEntity && entity.managedByGame) {
        if (stateStore.snapshotTileId(entity) == null) {
            // 不屬於所在桌子目前這一場的牌交給伺服器判斷，不開啟或操作這一場的決策。
            InteractionResult.PASS
        } else if (submissionTracker.isPending()) {
            InteractionResult.SUCCESS
        } else if (toggleTile(entity)) {
            InteractionResult.SUCCESS
        } else if (canUsePhysicalTileDirectly()) {
            InteractionResult.PASS
        } else if (promptStore.prompt?.isInteractive == true) {
            reopen()
            InteractionResult.SUCCESS
        } else {
            InteractionResult.PASS
        }
    } else if (entity is MahjongTileSelectionConfirmEntity) {
        if (confirmTileSelection(entity)) InteractionResult.SUCCESS else InteractionResult.PASS
    } else {
        InteractionResult.PASS
    }

    /** 右鍵任意自己的實體手牌時重新開啟仍有效的操作介面。 */
    fun reopen() {
        val client = Minecraft.getInstance()
        val prompt = promptStore.prompt ?: return
        if (!prompt.isInteractive || client.screen != null || submissionTracker.isPending()) return
        dismissedDecisionKey = null
        client.setScreen(PlayerDecisionScreen(prompt, isReacting, this))
    }

    /**
     * 收起指定決策的操作面板，同一個決策不再自動打開。以 Esc 收起時保留提示，改顯示等待提醒。
     *
     * @param decisionKey 被收起的決策識別碼。
     */
    fun dismiss(decisionKey: String) {
        dismissedDecisionKey = decisionKey
        openedDecisionKey = decisionKey
        val client = Minecraft.getInstance()
        if (client.screen is PlayerDecisionScreen) client.setScreen(null)
    }

    /** 重新顯示以 Esc 收起的操作面板。已開始選牌或跳過時維持收起。 */
    fun restorePanel() {
        val prompt = promptStore.prompt ?: return
        if (isPhysicalSelectionActive(prompt)) return
        dismissedDecisionKey = null
        openedDecisionKey = null
    }

    /** 目前應該顯示在操作面板中的提示。沒有可以選擇的動作或已收起時為 null。 */
    internal fun shownPanelPrompt(): PlayerDecisionPromptDto? = promptStore.prompt?.takeIf { it.isInteractive && it.decisionKey != dismissedDecisionKey }

    /** 是否正在等本人回應別人的動作。 */
    internal val isReacting: Boolean
        get() = timerStore.state?.phase?.isReaction == true

    /** 目前決策的識別碼。沒有在等本人決定時為 null。 */
    val decisionKey: String?
        get() = promptStore.prompt?.decisionKey

    /**
     * 以左鍵點擊牌桌上的牌：正在選牌時切換選取，輪到自己時直接打出。
     *
     * 可以自摸時要先按跳過，避免誤點而錯過。其他動作不必先跳過。
     *
     * @param tile 被點的牌。
     * @return 處理的結果。
     */
    internal fun clickTile(tile: MahjongTileEntity): TableTileClick {
        if (stateStore.snapshotTileId(tile) == null) return TableTileClick.IGNORED
        if (submissionTracker.isPending() || toggleTile(tile)) return TableTileClick.HANDLED
        val prompt = promptStore.prompt ?: return TableTileClick.IGNORED
        val inHand = isOwnHandTile(tile)
        return when {
            !inHand || isReacting || prompt.ruleDecision != null -> TableTileClick.IGNORED
            prompt.offersSelfDrawWin() && !tileSelection.allowsDirectDiscard(prompt.decisionKey) -> TableTileClick.WIN_FIRST
            else -> {
                sendManagedTileClick(tile)
                TableTileClick.HANDLED
            }
        }
    }

    /**
     * 點這張牌是否會立刻打出或送出選擇，用來決定要不要先點一下選中。
     *
     * @param tile 牌桌上的牌。
     * @return 會立刻送出時為 true。點了沒有作用，或還要再選其他牌時為 false。
     */
    internal fun submitsOnClick(tile: MahjongTileEntity): Boolean {
        val prompt = promptStore.prompt ?: return false
        if (submissionTracker.isPending() || stateStore.snapshotTileId(tile) == null) return false
        val progress = currentTileSelectionProgress()
        return when {
            progress != null -> progress.validRange.last == 1 && promptStore.promptTileId(tile) in promptStore.selectableTileIds.orEmpty()
            !isOwnHandTile(tile) || isReacting || prompt.ruleDecision != null -> false
            promptStore.promptTileId(tile) in promptStore.undiscardableTileIds -> false
            else -> !prompt.offersSelfDrawWin() || tileSelection.allowsDirectDiscard(prompt.decisionKey)
        }
    }

    /**
     * 不點牌也不點按鈕，直接跳過或打出剛摸到的牌。可以和牌、正在選牌或規則另有選擇時沒有作用。
     *
     * @param passes 回應別人的動作時是否跳過。
     * @param discardsDrawn 輪到自己時是否打出剛摸到的牌。
     * @return 已送出時為 true。
     */
    internal fun quickSelect(passes: Boolean, discardsDrawn: Boolean): Boolean {
        val prompt = promptStore.prompt ?: return false
        if (submissionTracker.isPending() || prompt.ruleDecision != null || prompt.offersWin() || currentTileSelectionProgress() != null) return false
        if (isReacting) {
            val pass = prompt.actions.firstOrNull { it.actionId == BuiltInGameActionIds.PASS }
            if (!passes || pass == null) return false
            submit(prompt, PlayerDecisionSelectionKindDto.ACTION, pass.token)
            return true
        }
        val tile = if (discardsDrawn) drawnTile() else null
        if (tile == null || promptStore.promptTileId(tile) in promptStore.undiscardableTileIds) return false
        sendManagedTileClick(tile)
        return true
    }

    /** 本人剛摸到的牌。沒有時為 null。 */
    private fun drawnTile(): MahjongTileEntity? {
        val client = Minecraft.getInstance()
        val playerId = client.player?.uuid?.toKotlinUuid() ?: return null
        val tableId = promptStore.gameId ?: return null
        val drawnId = stateStore.gameSnapshot(tableId)?.players?.firstOrNull { it.id == playerId }?.hand?.lastDrawn?.id ?: return null
        return client.level?.entitiesForRendering()?.filterIsInstance<MahjongTileEntity>()
            ?.firstOrNull { it.managedTableId == tableId && stateStore.snapshotTileId(it) == drawnId }
    }

    /**
     * 牌是否在本人的手牌中。
     *
     * @param tile 要確認的牌。
     * @return 在本人手牌中時為 true。
     */
    private fun isOwnHandTile(tile: MahjongTileEntity): Boolean {
        val playerId = Minecraft.getInstance().player?.uuid?.toKotlinUuid() ?: return false
        val tileId = stateStore.snapshotTileId(tile) ?: return false
        val hand = tile.managedTableId?.let(stateStore::gameSnapshot)?.players?.firstOrNull { it.id == playerId }?.hand ?: return false
        return hand.lastDrawn?.id == tileId || hand.standingTiles.any { it.id == tileId }
    }

    /**
     * 讓操作畫面使用與其他 HUD 及牌面展示相同的繪製器。
     *
     * @param context 繪製環境。
     * @param assetKey 牌面素材識別碼。
     * @param x 牌面左界。
     * @param y 牌面上界。
     * @param tileWidth 牌面寬度。
     * @param tileHeight 牌面高度。
     * @param orientation 牌面朝向。
     */
    fun renderTileFace(
        context: GuiCanvas,
        assetKey: String,
        x: Int,
        y: Int,
        tileWidth: Int,
        tileHeight: Int,
        orientation: DecisionTileOrientationDto = DecisionTileOrientationDto.UPRIGHT,
    ) {
        tileFaceRenderer.renderGui(context, assetKey, x, y, tileWidth, tileHeight, orientation)
    }

    /** 取得目前已套用的 HUD 配置。 */
    fun hudLayout() = configStore.current.hudLayout

    /**
     * 傳送以決策識別碼約束的最終選擇。已有待確認提交時不重複送出。
     *
     * @param prompt 選擇所屬的權威決策提示。
     * @param kind 選擇種類。
     * @param token 動作或規則選擇選項的識別。不需要時為 null。
     */
    fun submit(prompt: PlayerDecisionPromptDto, kind: PlayerDecisionSelectionKindDto, token: String? = null) {
        sendFinalSelection(prompt, kind, token, emptyList())
    }

    /**
     * 明確點擊帶有選牌需求的動作卡片後，進入實體牌選取模式並啟用合法候選牌高亮。只有
     * `maxCount > 1` 才通知伺服器生成確認面板（[PlayerDecisionSelectionKindDto.BEGIN_TILE_SELECTION]）
     * ——`maxCount == 1` 維持右鍵合法牌直接自動送出，不需要面板。
     *
     * @param prompt 動作所屬的權威決策提示。
     * @param action 帶有選牌需求的動作。
     */
    fun beginActionTileSelection(prompt: PlayerDecisionPromptDto, action: PlayerDecisionActionDto) {
        val request = tileSelection.beginAction(action)
        promptStore.beginTileSelection(prompt.decisionKey, action.token)
        dismiss(prompt.decisionKey)
        if (request != null) sendBeginTileSelection(prompt, request)
    }

    /**
     * 玩家明確跳過自己回合的特殊動作後，進入普通實體出牌模式。
     *
     * @param prompt 目前自己回合的決策提示。
     */
    fun beginDirectDiscard(prompt: PlayerDecisionPromptDto) {
        tileSelection.beginDirectDiscard(prompt.decisionKey)
        dismiss(prompt.decisionKey)
    }

    /** 只有已明確選擇普通出牌時，右鍵才可傳到實體牌——選牌情境由 [toggleTile] 先行攔截。 */
    private fun canUsePhysicalTileDirectly(): Boolean {
        val decisionKey = promptStore.prompt?.decisionKey ?: return false
        return tileSelection.allowsDirectDiscard(decisionKey)
    }

    /**
     * 進入實體手牌 rule decision 選取模式。只有 `maxCount > 1` 才通知伺服器生成確認面板，理由同
     * [beginActionTileSelection]。
     *
     * @param prompt 帶有規則選擇選牌需求的決策提示。
     */
    fun beginRuleDecisionTileSelection(prompt: PlayerDecisionPromptDto) {
        val request = tileSelection.beginRuleDecision(prompt)
        dismiss(prompt.decisionKey)
        if (request != null) sendBeginTileSelection(prompt, request)
    }

    /**
     * 將右鍵牌面交給目前選牌狀態處理。
     *
     * @param entity 被右鍵的麻將牌實體。
     * @return 是否已處理此互動。沒有決策提示時為 false。
     */
    private fun toggleTile(entity: MahjongTileEntity): Boolean {
        val prompt = promptStore.prompt ?: return false
        val tileId = promptStore.promptTileId(entity) ?: return false
        return applyOutcome(prompt, tileSelection.toggle(prompt, tileId, promptStore.isTileSelectionActive()))
    }

    /** 目前選牌是否落在合法範圍內、右鍵確認面板會不會真的送出。沒有進行中的選牌時回傳 `null`。 */
    fun currentTileSelectionConfirmable(): Boolean? = currentTileSelectionProgress()?.let { it.selectedCount in it.validRange }

    /**
     * 取得目前選牌的說明：動作選牌時是動作說明，規則選擇選牌時是步驟名稱；規則選擇限定同一組的牌時加上同一花色的提示。
     *
     * @param prompt 用於尋找目前選牌動作的決策提示。
     * @return 說明。沒有對應動作或說明時為 null。
     */
    private fun activeActionDescription(prompt: PlayerDecisionPromptDto): Component? {
        val token = tileSelection.activeActionToken ?: return ruleDecisionDescription(prompt.ruleDecision)
        val action = prompt.actions.firstOrNull { it.token == token } ?: return null
        return decisionTexts.actionDescription(prompt.ruleModuleId, action.actionId)
    }

    /**
     * 規則選擇選牌的說明。
     *
     * @param decision 規則選擇的提示。
     * @return 步驟名稱，限定同一組的牌時加上同一花色的提示。沒有步驟名稱時為 null。
     */
    private fun ruleDecisionDescription(decision: RuleDecisionPromptDto?): Component? {
        val stepName = decision?.let { decisionTexts.ruleDecisionStepName(it.stepId) } ?: return null
        val grouped = (decision as? RuleDecisionPromptDto.TileSelection)?.groupByTileId?.isNotEmpty() == true
        return if (grouped) Component.translatable(MinecraftHudKeys.TILE_SELECTION_SAME_SUIT, stepName) else stepName
    }

    /** 目前進行中選牌情境的進度。沒有進行中的選牌時回傳 `null`。 */
    private fun currentTileSelectionProgress(): DecisionTileSelectionState.Progress? {
        val prompt = promptStore.prompt ?: return null
        return tileSelection.progress(prompt, promptStore.isTileSelectionActive())
    }

    /**
     * 處理右鍵多選確認面板。沒有待確認提交時，只處理屬於本機玩家的面板；面板不屬於提示的場次時不送出。
     *
     * @param entity 被右鍵的確認面板。
     * @return 是否消費互動。已有待確認提交或面板屬於別場時直接消費，其他未處理情況回傳 false 供事件繼續傳遞。
     */
    private fun confirmTileSelection(entity: MahjongTileSelectionConfirmEntity): Boolean {
        if (submissionTracker.isPending()) return true
        val prompt = promptStore.prompt ?: return false
        val localPlayerId = Minecraft.getInstance().player?.uuid?.toKotlinUuid() ?: return false
        if (entity.holderId != localPlayerId) return false
        // 別場或較早決策留下的面板不送出，也不讓它的點擊落到其他處理。
        if (entity.managedMatchId?.toString() != prompt.matchId || entity.decisionKey != prompt.decisionKey) return true
        return applyOutcome(prompt, tileSelection.confirm(prompt, promptStore.isTileSelectionActive()), panelMatchId = entity.managedMatchId)
    }

    /** 是否正在選好幾張牌，選完還要再確認才送出。 */
    internal val awaitsTileConfirmation: Boolean
        get() = (currentTileSelectionProgress()?.validRange?.last ?: 1) > 1

    /** 送出目前選好的牌，與右鍵自己的確認面板相同。張數不對或正在等伺服器回應時沒有作用。 */
    internal fun confirmTileSelection() {
        val prompt = promptStore.prompt ?: return
        if (submissionTracker.isPending()) return
        applyOutcome(
            prompt = prompt,
            outcome = tileSelection.confirm(prompt, promptStore.isTileSelectionActive()),
            panelMatchId = prompt.matchId?.let(::parseCanonicalUuidOrNull),
        )
    }

    /**
     * 送出選牌狀態機要求的最終選擇。
     *
     * @param prompt 選擇所屬的決策提示。
     * @param outcome 選牌狀態機的處理結果。
     * @param panelMatchId 經選牌確認面板送出時，面板所屬的場次。
     * @return 狀態機是否已消費互動，不代表封包已成功送出。
     */
    private fun applyOutcome(
        prompt: PlayerDecisionPromptDto,
        outcome: DecisionTileSelectionState.Outcome,
        panelMatchId: Uuid? = null,
    ): Boolean = when (outcome) {
        DecisionTileSelectionState.Outcome.Ignored -> false
        is DecisionTileSelectionState.Outcome.Consumed -> {
            outcome.selection?.let { sendFinalSelection(prompt, it.kind, it.token, it.tileIds, panelMatchId) }
            true
        }
    }

    /**
     * 送出操作介面沒有先處理的受管理牌右鍵，例如自己回合直接點手牌捨牌。帶著點擊當下這一桌的提示決策鍵，伺服器只在它仍是
     * 目前的決策時捨牌。沒有這一桌的提示時送空字串。
     *
     * @param entity 被點的牌。
     */
    private fun sendManagedTileClick(entity: MahjongTileEntity) {
        val tableId = entity.managedTableId ?: return
        val matchId = entity.managedMatchId ?: return
        val tileId = entity.logicalTileId ?: return
        val decisionKey = promptStore.prompt?.takeIf { promptStore.gameId == tableId }?.decisionKey.orEmpty()
        MahjongChannels.managedTileClick.sendToServer(
            json = json,
            value = ManagedTileClickDto(
                entityId = entity.uuid.toString(),
                tableId = tableId.toString(),
                matchId = matchId.toString(),
                tileId = tileId.toString(),
                decisionKey = decisionKey,
            ),
        )
    }

    /**
     * 通知伺服器為需要多選的情境生成確認面板。
     *
     * @param prompt 選牌所屬的決策提示。
     * @param request 選牌狀態機產生的開始要求。
     */
    private fun sendBeginTileSelection(prompt: PlayerDecisionPromptDto, request: DecisionTileSelectionState.BeginRequest) {
        sendSelection(prompt, PlayerDecisionSelectionKindDto.BEGIN_TILE_SELECTION, request.token, emptyList())
    }

    /**
     * 傳送不追蹤最終提交確認的選擇。沒有有效遊戲計時狀態時不送出。
     *
     * @param prompt 選擇所屬的決策提示。
     * @param kind 選擇種類。
     * @param token 動作識別。不需要時為 null。
     * @param tileIds 選取的牌實體 UUID 字串。
     */
    private fun sendSelection(prompt: PlayerDecisionPromptDto, kind: PlayerDecisionSelectionKindDto, token: String?, tileIds: List<String>) {
        val gameId = timerStore.state?.gameId ?: return
        MahjongChannels.decisionSelection.sendToServer(
            json = json,
            value = PlayerDecisionSelectionDto(gameId.toString(), prompt.decisionKey, kind, token, tileIds, submissionId = "", panelMatchId = null),
        )
    }

    /**
     * 傳送具有唯一識別碼的最終選擇，並保留選牌狀態等待伺服器確認或權威決策更新。
     * 已有待確認提交或沒有有效遊戲計時狀態時不送出。
     *
     * @param prompt 選擇所屬的決策提示。
     * @param kind 選擇種類。
     * @param token 動作或規則選擇選項識別。不需要時為 null。
     * @param tileIds 選取的牌實體 UUID 字串。
     * @param panelMatchId 經選牌確認面板送出時，面板所屬的場次。
     */
    private fun sendFinalSelection(
        prompt: PlayerDecisionPromptDto,
        kind: PlayerDecisionSelectionKindDto,
        token: String?,
        tileIds: List<String>,
        panelMatchId: Uuid? = null,
    ) {
        if (submissionTracker.isPending()) return
        val gameId = timerStore.state?.gameId ?: return
        val submissionId = Uuid.random().toString()
        if (!submissionTracker.begin(gameId.toString(), prompt.decisionKey, submissionId)) return
        MahjongChannels.decisionSelection.sendToServer(
            json = json,
            value = PlayerDecisionSelectionDto(gameId.toString(), prompt.decisionKey, kind, token, tileIds, submissionId, panelMatchId?.toString()),
        )
    }

    /**
     * 套用伺服器提交確認。過期或不屬於目前提交的回覆忽略。
     *
     * @param result 伺服器回傳的提交結果。
     */
    fun handleSubmissionResult(result: PlayerDecisionSubmissionResultDto) {
        submissionTracker.acknowledge(result)
    }

    /** 世界離線或開始新的同步輪次時，清除提交鎖、選牌資料與提示畫面的開關記錄，並關閉決策畫面。 */
    fun clear() {
        submissionTracker.clear()
        dismissedDecisionKey = null
        openedDecisionKey = null
        clearLocalDecisionState()
        val client = Minecraft.getInstance()
        if (client.screen is PlayerDecisionScreen) client.setScreen(null)
    }

    /**
     * 判斷指定決策是否仍在等待最終提交結果。
     *
     * @param decisionKey 要查詢的決策識別碼。
     * @return 是否有屬於該決策的待確認提交。
     */
    fun isSubmissionPending(decisionKey: String): Boolean = submissionTracker.isPending(decisionKey)

    /**
     * 同步選牌與提交狀態，並在新的可互動提示首次出現且沒有其他畫面時自動開啟。
     *
     * @param client 目前客戶端。
     */
    private fun tick(client: Minecraft) {
        syncSelectionHighlights(client)
        val prompt = promptStore.prompt
        if (prompt == null) {
            if (client.screen is PlayerDecisionScreen) client.setScreen(null)
            submissionTracker.applyAuthoritativeDecision(null, promptStore.updateSequence)
            dismissedDecisionKey = null
            openedDecisionKey = null
            clearLocalDecisionState()
            return
        }
        announceChoice(client, prompt)
        val pendingForOtherDecision = submissionTracker.isPending() && !submissionTracker.isPending(prompt.decisionKey)
        submissionTracker.applyAuthoritativeDecision(prompt.decisionKey, promptStore.updateSequence)
        if (pendingForOtherDecision) clearLocalDecisionState()
        applySubmissionTimeout(client)
        tileSelection.syncTo(prompt.decisionKey, promptStore.isTileSelectionActive())
        val openScreen = client.screen as? PlayerDecisionScreen
        if (openScreen != null && openScreen.decisionKey != prompt.decisionKey) {
            client.setScreen(null)
            openedDecisionKey = null
            tileSelection.clearSelections()
        }
        if (!prompt.isInteractive || client.screen != null || prompt.decisionKey == openedDecisionKey) return
        openedDecisionKey = prompt.decisionKey
        dismissedDecisionKey = null
        client.setScreen(PlayerDecisionScreen(prompt, isReacting, this))
    }

    /**
     * 出現可以選擇的動作時播放提示音，同一個決策只播放一次。只是輪到自己出牌時沒有可以選擇的動作，不播放。
     *
     * @param client 目前客戶端。
     * @param prompt 目前的決策提示。
     */
    private fun announceChoice(client: Minecraft, prompt: PlayerDecisionPromptDto) {
        if (!prompt.isInteractive || prompt.decisionKey == announcedDecisionKey) return
        announcedDecisionKey = prompt.decisionKey
        if (!configStore.current.presentationVisibility.choiceSoundEnabled) return
        client.soundManager.play(SimpleSoundInstance.forUI(ModSounds.choiceOffered, 1f, CHOICE_SOUND_VOLUME))
    }

    /**
     * 提交一直沒有收到確認時提示玩家。解除鎖定後讓操作介面恢復可選。
     *
     * @param client 目前客戶端。
     */
    private fun applySubmissionTimeout(client: Minecraft) {
        val messageKey = when (submissionTracker.checkTimeout()) {
            TimeoutEffect.NONE -> return
            TimeoutEffect.RESYNCING -> MinecraftMessageKeys.DECISION_CONFIRMATION_RESYNCING
            TimeoutEffect.UNLOCKED -> MinecraftMessageKeys.DECISION_CONFIRMATION_RETRY
        }
        client.player?.showMessage(Component.translatable(messageKey), true)
    }

    /** 清除只屬於上一個 decision 的本機互動狀態。 */
    private fun clearLocalDecisionState() {
        tileSelection.clear()
        promptStore.endTileSelection()
    }

    /**
     * 每個客戶端 tick 重新核對世界中的麻將牌實體：選取集合內套用描邊，其餘清除選取描邊；並發布目前還能點選的牌，讓其他手牌調暗。
     *
     * @param client 提供目前世界與牌實體的客戶端。
     */
    private fun syncSelectionHighlights(client: Minecraft) {
        promptStore.publishSelectableTileIds(tileSelection.selectableTileIds(promptStore.prompt, promptStore.isTileSelectionActive()))
        val selectedIds = tileSelection.highlightedTileIds()
        val tiles = client.level?.entitiesForRendering()?.filterIsInstance<MahjongTileEntity>().orEmpty()
        tiles.forEach { tile ->
            if (promptStore.promptTileId(tile) in selectedIds) {
                tile.setSelectionHighlight(SELECTION_HIGHLIGHT_COLOR)
            } else {
                tile.clearSelectionHighlight()
            }
        }
    }

    /**
     * 在遊戲畫面的聊天欄之前繪製被動提示。隱藏 HUD 或編輯 HUD 位置時不繪製。
     *
     * @param context 本幀繪製環境。
     */
    private fun renderBeforeChat(context: GuiCanvas) {
        val client = Minecraft.getInstance()
        if (client.options.hideGui) return
        if (client.screen is MahjongHudPreviewScreen) return
        automaticControlStatusHudRenderer.render(context)
        val tableScreen = client.screen as? TableOperationScreen
        val operatingTable = tableScreen != null
        // 以游標操作牌桌的畫面自己顯示按鈕與倒數。
        if (client.screen !is PlayerDecisionScreen && !operatingTable) renderCompactDecisionHud(context)
        if (client.screen == null || operatingTable) {
            if (tableScreen?.showsHandAnalysis ?: configStore.current.presentationVisibility.discardAnalysisEnabled) renderHandAnalysis(context, promptStore.prompt, client.hitResult)
            discardSourceHudRenderer.render(context)
        }
    }

    /**
     * 繪製共用的等待提示及倒數。正在選牌時改顯示選牌進度。
     *
     * @param context 本幀繪製環境。
     */
    private fun renderCompactDecisionHud(context: GuiCanvas) {
        val client = Minecraft.getInstance()
        if (!configStore.current.presentationVisibility.compactPromptEnabled) return
        if (client.options.hideGui) return
        val timerParts = currentTimerParts() ?: return
        val content = compactContent()
        val hudLayout = configStore.current.hudLayout
        renderCompactHud(
            context = context,
            content = content,
            timerParts = timerParts,
            ratioX = hudLayout.compactPromptX,
            ratioY = hudLayout.compactPromptY,
        )
    }

    /** 一般倒數上方現在要顯示的提示。 */
    internal fun compactContent(): CompactDecisionHudContent {
        val prompt = promptStore.prompt
        return compactDecisionHudContent(
            prompt = prompt,
            dismissedDecisionKey = dismissedDecisionKey,
            isPhysicalSelectionActive = prompt != null && isPhysicalSelectionActive(prompt),
            tileSelectionProgress = currentTileSelectionProgress(),
            tileSelectionDescription = prompt?.let(::activeActionDescription),
        )
    }

    /**
     * 在指定位置畫出精簡 HUD。HUD 位置編輯器的預覽也使用此方法。
     *
     * @param context 繪製環境。
     * @param content 精簡提示內容。
     * @param timerParts 倒數文字片段。
     * @param ratioX 水平位置比例。
     * @param ratioY 垂直位置比例。
     */
    internal fun renderCompactHud(
        context: GuiCanvas,
        content: CompactDecisionHudContent,
        timerParts: List<DecisionTimerPart>,
        ratioX: Double,
        ratioY: Double,
    ) {
        val renderer = Minecraft.getInstance().font
        val descriptionLines = compactDescriptionLines(content, context.guiWidth())
        val layout = compactHudLayout(
            screenWidth = context.guiWidth(),
            screenHeight = context.guiHeight(),
            content = content,
            ratioX = ratioX,
            ratioY = ratioY,
        )
        context.drawDecisionTimer(renderer, timerParts, layout.timerTop, layout.centerX, TIMER_SCALE)
        when (content) {
            CompactDecisionHudContent.TimerOnly -> Unit
            is CompactDecisionHudContent.TileSelection -> {
                renderCompactLines(
                    context = context,
                    layout = layout,
                    title = Component.translatable(MinecraftHudKeys.TILE_SELECTION_IN_PROGRESS),
                    detail = tileSelectionDetailText(content.progress),
                )
                descriptionLines.forEachIndexed { index, line ->
                    context.drawCenteredString(renderer, line, layout.centerX, layout.descriptionLineTop(index), COMPACT_HUD_DETAIL_COLOR)
                }
            }
            CompactDecisionHudContent.ReopenReminder -> renderCompactLines(
                context = context,
                layout = layout,
                title = Component.translatable(MinecraftHudKeys.WAITING_FOR_ACTION),
                detail = Component.translatable(MinecraftHudKeys.REOPEN_ACTION),
            )
        }
    }

    /**
     * 計算精簡 HUD 版位。說明行數依實際換行結果計算。
     *
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @param content 精簡提示內容。
     * @param ratioX 水平位置比例。
     * @param ratioY 垂直位置比例。
     * @return 精簡 HUD 的版面資訊。
     */
    internal fun compactHudLayout(
        screenWidth: Int,
        screenHeight: Int,
        content: CompactDecisionHudContent,
        ratioX: Double,
        ratioY: Double,
    ): CompactDecisionHudLayout {
        val renderer = Minecraft.getInstance().font
        val descriptionLines = compactDescriptionLines(content, screenWidth)
        val headingWidths = when (content) {
            CompactDecisionHudContent.TimerOnly -> emptyList()
            CompactDecisionHudContent.ReopenReminder -> listOf(
                renderer.width(Component.translatable(MinecraftHudKeys.WAITING_FOR_ACTION)),
                renderer.width(Component.translatable(MinecraftHudKeys.REOPEN_ACTION)),
            )
            is CompactDecisionHudContent.TileSelection -> listOf(
                renderer.width(Component.translatable(MinecraftHudKeys.TILE_SELECTION_IN_PROGRESS)),
                renderer.width(tileSelectionDetailText(content.progress)),
            )
        }
        val textWidth = maxOf(descriptionLines.maxOfOrNull(renderer::width) ?: 0, headingWidths.maxOrNull() ?: 0)
        return CompactDecisionHudLayout(
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            ratioX = ratioX,
            ratioY = ratioY,
            expanded = content != CompactDecisionHudContent.TimerOnly,
            descriptionLineCount = descriptionLines.size,
            contentWidth = textWidth + CompactDecisionHudLayout.TEXT_MARGIN * 2,
        )
    }

    /**
     * 保留動作說明自行指定的分段，只有文字超過畫面可用寬度時才自動換行。
     *
     * @param content 精簡提示內容。
     * @param screenWidth 畫面寬度，用於限制換行寬度。
     * @return 說明文字行。非選牌進度或沒有說明時為空清單。
     */
    private fun compactDescriptionLines(content: CompactDecisionHudContent, screenWidth: Int) = (content as? CompactDecisionHudContent.TileSelection)?.description
        ?.let {
            Minecraft.getInstance().font.split(it, compactDescriptionMaximumWidth(screenWidth))
        }
        .orEmpty()

    /**
     * 繪製精簡 HUD 倒數上方的兩行提示。
     *
     * @param context 繪製環境。
     * @param layout 精簡 HUD 的版面資訊。
     * @param title 第一行提示。
     * @param detail 第二行提示。
     */
    private fun renderCompactLines(context: GuiCanvas, layout: CompactDecisionHudLayout, title: Component, detail: Component) {
        val renderer = Minecraft.getInstance().font
        context.drawCenteredString(renderer, title, layout.centerX, layout.groupTop, COMPACT_HUD_TITLE_COLOR)
        context.drawCenteredString(renderer, detail, layout.centerX, layout.detailTextTop, COMPACT_HUD_DETAIL_COLOR)
    }

    /**
     * 判斷玩家是否已進入目前決策的實體選牌階段。
     *
     * @param prompt 目前決策提示。
     * @return 是否處於實體選牌階段，供呼叫端決定是否隱藏重新開啟提醒。
     */
    private fun isPhysicalSelectionActive(prompt: PlayerDecisionPromptDto): Boolean = tileSelection.isPhysicalSelectionActive(prompt.decisionKey, promptStore.isTileSelectionActive())

    /**
     * 在一般 HUD 或操作畫面的最上層繪製同一份權威倒數，避免被 Screen 背景遮住。
     *
     * @param context 繪製環境。
     * @param y 倒數文字上界。
     * @param centerX 倒數文字水平中心。
     * @param scale 文字縮放。單獨顯示的精簡倒數放大以便辨識，操作面板標題列內與標題同尺寸。
     */
    fun renderTimerOverlay(
        context: GuiCanvas,
        y: Int,
        centerX: Int = context.guiWidth() / 2,
        scale: Float = TIMER_SCALE,
    ) {
        val parts = currentTimerParts() ?: return
        context.drawDecisionTimer(Minecraft.getInstance().font, parts, y, centerX, scale)
    }

    /**
     * 量測目前倒數文字縮放後的寬度。
     *
     * @param scale 文字縮放比例。
     * @return 倒數寬度。沒有有效計時時為 null。
     */
    fun timerOverlayWidth(scale: Float = TIMER_SCALE): Int? = currentTimerParts()?.let { parts ->
        decisionTimerWidth(Minecraft.getInstance().font, parts, scale)
    }

    /**
     * 目前倒數的文字片段。
     *
     * @param warnsAtEnd 剩下的時間全部加起來不多時，是否整段變成紅色。
     * @return 文字片段。沒有有效計時時為 null，兩段時間都已用完時為空清單。
     */
    internal fun currentTimerParts(warnsAtEnd: Boolean = false): List<DecisionTimerPart>? {
        val reading = timerDisplay.reading() ?: return null
        return decisionTimerParts(
            base = reading.baseRemaining,
            reserve = reading.reserveRemaining,
            warnsAtEnd = warnsAtEnd,
        )
    }

    /**
     * 優先依準星指向的手牌 UUID 顯示捨牌後預測，沒有合法候選時顯示目前手牌的權威分析。
     *
     * @param context 繪製環境。
     * @param prompt 目前決策提示，沒有時為 null。
     * @param hit 準星命中結果，沒有時為 null。
     */
    private fun renderHandAnalysis(context: GuiCanvas, prompt: PlayerDecisionPromptDto?, hit: HitResult?) {
        val pointedTile = (hit as? EntityHitResult)?.entity as? MahjongTileEntity
        val client = Minecraft.getInstance()
        val playerId = client.player?.uuid?.toKotlinUuid()
        val tableId = playerId?.let(stateStore::findTableWhereSeated)
        val selection = selectHandAnalysis(
            prompt = prompt,
            activeActionToken = tileSelection.activeActionToken,
            pointedTileId = pointedTile?.let { promptStore.promptTileId(it) },
            currentAnalysis = tableId?.let(stateStore::handReadinessAnalysis),
        ) ?: return
        val content = when (selection) {
            is HandAnalysisSelection.AfterDiscard ->
                discardAnalysisContent(decisionTexts, selection.ruleModuleId, selection.analysis)
            is HandAnalysisSelection.Current -> handAnalysisContent(decisionTexts, selection.analysis)
        }
        if (content.cells.isEmpty()) return
        val layout = analysisLayout(context.guiWidth(), context.guiHeight(), content, configStore.current.hudLayout.discardAnalysisY)
        // 以游標操作牌桌的畫面自己決定位置，不擋住手牌與按鈕。
        val area = (client.screen as? TableOperationScreen)?.analysisArea(layout.panelWidth, layout.panelHeight)
        renderAnalysisPanel(context, content, if (area == null) layout else layout.copy(fixedLeft = area.left(), fixedTop = area.top()))
    }

    /**
     * [content] 在指定畫面上的手牌分析面板版位。
     *
     * 欄寬與狀態列寬度都依實際文字寬度動態計算：前者避免不同語系下的剩餘張數與和牌資格文字互相碰撞，
     * 後者讓較長的狀態列不會超出面板背景。
     *
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @param content 手牌分析內容。
     * @param ratioY 垂直位置比例。
     * @return 手牌分析面板的版面資訊。
     */
    internal fun analysisLayout(
        screenWidth: Int,
        screenHeight: Int,
        content: DiscardAnalysisContent,
        ratioY: Double,
    ): DiscardAnalysisLayout {
        val renderer = Minecraft.getInstance().font
        return DiscardAnalysisLayout(
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            cellCount = content.cells.size,
            statusLineCount = content.statusTexts.size,
            widestCellContentWidth = content.cells.maxOfOrNull { cell ->
                maxOf(
                    a = DiscardAnalysisLayout.TILE_WIDTH,
                    b = renderer.width(cell.countText),
                    c = cell.availabilityText?.let(renderer::width) ?: 0,
                )
            } ?: DiscardAnalysisLayout.TILE_WIDTH,
            widestStatusTextWidth = content.statusTexts.maxOfOrNull(renderer::width) ?: 0,
            hasAvailabilityRow = content.hasAvailabilityRow,
            ratioY = ratioY,
        )
    }

    /**
     * 在指定位置畫出手牌分析面板。HUD 位置編輯器的預覽也使用此方法。
     *
     * @param context 繪製環境。
     * @param content 手牌分析內容。
     * @param layout 由 [analysisLayout] 依相同內容計算的版位。
     */
    internal fun renderAnalysisPanel(context: GuiCanvas, content: DiscardAnalysisContent, layout: DiscardAnalysisLayout) {
        val renderer = Minecraft.getInstance().font
        context.fillBackground(
            background = InterfaceBackground.HUD_ANALYSIS,
            left = layout.panelLeft,
            top = layout.panelTop,
            right = layout.panelLeft + layout.panelWidth,
            bottom = layout.panelTop + layout.panelHeight,
            color = ANALYSIS_PANEL_BACKGROUND,
        )
        content.statusTexts.forEachIndexed { index, text ->
            context.drawCenteredString(renderer, text, layout.panelCenterX, layout.statusTextTop(index), ANALYSIS_STATUS_COLOR)
        }
        if (content.statusTexts.isNotEmpty()) {
            context.fill(
                left = layout.panelLeft + DiscardAnalysisLayout.PADDING,
                top = layout.dividerTop,
                right = layout.panelLeft + layout.panelWidth - DiscardAnalysisLayout.PADDING,
                bottom = layout.dividerTop + 1,
                color = ANALYSIS_DIVIDER_COLOR,
            )
        }
        content.cells.forEachIndexed { index, cell ->
            val bounds = layout.tileBounds(index)
            tileFaceRenderer.renderGui(context, cell.tile.toDomain().toAssetKey(tileAssetRegistry), bounds.x, bounds.y, bounds.width, bounds.height)
            val centerX = layout.cellCenterX(index)
            context.drawCenteredString(renderer, cell.countText, centerX, layout.countTextTop(index), cell.countColor)
            cell.availabilityText?.let { text ->
                context.drawCenteredString(renderer, text, centerX, layout.availabilityTextTop(index), ANALYSIS_AVAILABILITY_COLOR)
            }
        }
    }

    /** 提供 HUD 橋接入口與共用繪製常數。 */
    companion object {
        /** 出現可以選擇的動作時，提示音的音量。 */
        private const val CHOICE_SOUND_VOLUME: Float = 0.3f

        /** 由客戶端初始化後提供給版本限定 mixin 的唯一 controller。 */
        @Volatile
        private var activeController: PlayerDecisionHudController? = null

        /** 單獨顯示倒數時的文字縮放比例。 */
        private const val TIMER_SCALE = 1.5f

        /** 精簡提示標題的 RGB 色值。 */
        private const val COMPACT_HUD_TITLE_COLOR = 0xFFD54F

        /** 精簡提示細節的 RGB 色值。 */
        private const val COMPACT_HUD_DETAIL_COLOR = 0xFFFFFF

        /** 手牌分析面板背景的 ARGB 色值。 */
        private const val ANALYSIS_PANEL_BACKGROUND = 0xCC101820.toInt()

        /** 手牌分析狀態文字的 RGB 色值。 */
        private const val ANALYSIS_STATUS_COLOR = 0xFF6B6B

        /** 和牌資格文字的 RGB 色值。 */
        private const val ANALYSIS_AVAILABILITY_COLOR = 0xFFB05A

        /** 手牌分析分隔線的 ARGB 色值。 */
        private const val ANALYSIS_DIVIDER_COLOR = 0x66708088

        /**
         * 多選選牌中已選取手牌的本地描邊色，跟 [MatchingTileHighlightController] 的青（準星目標）／
         * 橘黃（其他同種牌）刻意區隔開，選紫色系避免混淆。
         */
        private const val SELECTION_HIGHLIGHT_COLOR = 0x9D5DE8
    }
}

/**
 * 取得指定動作的捨牌分析。動作不存在或沒有專屬分析時，沿用提示的一般分析。
 * 此函式不判斷目前是否仍在選牌情境。
 *
 * @param actionToken 要尋找的動作識別。null 時使用一般分析。
 * @return 動作專屬分析或一般分析清單。
 */
internal fun PlayerDecisionPromptDto.discardAnalysesForAction(actionToken: String?) = actionToken
    ?.let { token -> actions.firstOrNull { it.token == token } }
    ?.tileSelection
    ?.discardAnalyses
    .orEmpty()
    .ifEmpty { discardAnalyses }

/** 只有他家捨牌與搶和視窗的跳過會提交正式 Pass。 */
private val PlayerDecisionPhase.isReaction: Boolean
    get() = this == PlayerDecisionPhase.DISCARD_REACTION || this == PlayerDecisionPhase.ROBBING_REACTION
