package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayerRowDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingActionDto
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryDiscardMarkerDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.concurrency.ClientThreadCoroutineDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryTileGroupRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsItemDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistry
import com.mojang.blaze3d.platform.InputConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import kotlin.time.Duration
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 開啟對局數據畫面：麻將手冊入口、按鍵（預設未綁定）、指令與聊天室的分享。
 *
 * @property query 對局數據的查詢。
 * @property ruleNames 規則名稱來源。
 * @property portraits 玩家頭像的繪製。
 * @property itemDisplays 規則登記的統計項目的名稱與格式。
 * @param settlementTemplates 和牌詳情欄位登記的結算文字。
 * @param tileFaces 牌面的繪製。
 * @property tileAssets 牌種素材與規則指定的牌組外觀。
 * @param discardMarkers 牌河公開標記的提示文字來源。
 * @param tileDisplayNames 提示中牌名的查詢來源。
 * @param networkRegistries 牌面特徵的網路轉換。
 * @param dispatcher 客戶端主執行緒排程。
 */
class PlayerStatisticsScreenController internal constructor(
    private val query: ClientPlayerStatisticsQuery,
    private val ruleNames: RuleModuleDisplayNameRegistry,
    private val portraits: PlayerPortraitRenderer,
    private val itemDisplays: PlayerStatisticsItemDisplayRegistry,
    settlementTemplates: WinSettlementPresentationTemplateRegistry,
    tileFaces: MahjongTileFaceRenderer,
    private val tileAssets: MinecraftTileAssetRegistry,
    discardMarkers: HistoryDiscardMarkerDisplayRegistry,
    tileDisplayNames: TileDisplayNameRegistry,
    networkRegistries: NetworkDtoRegistries,
    dispatcher: ClientThreadCoroutineDispatcher,
) {
    /** 和牌的文字。 */
    private val winText = StatisticsWinText(displays = itemDisplays, templates = settlementTemplates)

    /** 近期最大和牌的牌面繪製。 */
    private val winTiles = HistoryTileGroupRenderer(
        faces = tileFaces,
        assets = tileAssets,
        markerDisplays = discardMarkers,
        displayNames = tileDisplayNames,
        networkRegistries = networkRegistries,
    )

    /** 等待查詢回覆的工作。每次查詢都有等待上限，關閉畫面後自行結束。 */
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    /** 開啟畫面的按鍵，預設未綁定。 */
    private lateinit var openKeyBinding: KeyMapping

    /** 是否已完成事件註冊。 */
    private var registered = false

    /** 指令要求的開啟動作，在下一個 client tick 執行。沒有時為 null。 */
    private var requested: ((Minecraft) -> Unit)? = null

    /**
     * 註冊按鍵與 client tick。只能在 client entrypoint 呼叫一次。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        if (registered) return
        registered = true
        openKeyBinding = events.registerKeyMapping(
            mapping = KeyMapping(
                MinecraftStatisticsScreenKeys.OPEN_KEY,
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.value,
                MinecraftClientConfigScreenKeys.KEY_CATEGORY,
            ),
        )
        events.onClientTickEnd(::tick)
    }

    /** 從指令開啟畫面。延到下一個 client tick，避免指令執行後關閉聊天畫面時一併關掉此畫面。 */
    fun openFromCommand() {
        requested = { openOwn(it, returnScreen = null) }
    }

    /**
     * 從聊天室的分享開啟一位玩家的對局數據。自己的分享開啟自己的畫面。
     *
     * @param playerId 分享的玩家。
     * @param conditions 分享的條件。
     */
    internal fun openShared(playerId: Uuid, conditions: PlayerStatisticsConditions) {
        requested = { client ->
            val self = client.player
            when (playerId) {
                self?.uuid?.toKotlinUuid() -> openOwn(client, returnScreen = null, conditions = conditions)
                else -> open(client, playerId = playerId, playerName = null, conditions = conditions, openedFromShare = true, returnScreen = null)
            }
        }
    }

    /**
     * 從其他畫面開啟，返回時回到該畫面。
     *
     * @param returnScreen 返回時回到的畫面。
     */
    fun openFrom(returnScreen: Screen) {
        openOwn(Minecraft.getInstance(), returnScreen)
    }

    /**
     * 開啟指令要求的畫面，並消耗按鍵事件。其他畫面開啟時按鍵不搶占使用者輸入。
     *
     * @param client 本次 tick 的客戶端。
     */
    private fun tick(client: Minecraft) {
        requested?.let { open ->
            requested = null
            open(client)
        }
        while (openKeyBinding.consumeClick()) {
            if (client.screen == null) openOwn(client, returnScreen = null)
        }
    }

    /**
     * 開啟自己的對局數據。不在世界中時不做事。
     *
     * @param client 客戶端。
     * @param returnScreen 返回時回到的畫面。關回遊戲時為 null。
     * @param conditions 一開始的條件。
     */
    private fun openOwn(client: Minecraft, returnScreen: Screen?, conditions: PlayerStatisticsConditions = PlayerStatisticsConditions()) {
        open(client, playerId = null, playerName = null, conditions = conditions, openedFromShare = false, returnScreen = returnScreen)
    }

    /**
     * 開啟一位玩家的對局數據並開始查詢。不在世界中時不做事。
     *
     * @param client 客戶端。
     * @param playerId 其他玩家。查看自己時為 null。
     * @param playerName 玩家名稱。查看自己或還不知道時為 null。
     * @param conditions 一開始的條件。
     * @param openedFromShare 是否由聊天室的分享開啟。
     * @param returnScreen 返回時回到的畫面。關回遊戲時為 null。
     */
    private fun open(client: Minecraft, playerId: Uuid?, playerName: String?, conditions: PlayerStatisticsConditions, openedFromShare: Boolean, returnScreen: Screen?) {
        val self = client.player ?: return
        val controller = PlayerStatisticsController(query = query, scope = scope, playerId = playerId, conditions = conditions)
        client.setScreen(
            PlayerStatisticsScreen(
                controller = controller,
                playerId = playerId ?: self.uuid.toKotlinUuid(),
                playerName = if (playerId == null) self.gameProfile.name else playerName,
                openedFromShare = openedFromShare,
                ruleName = { HistoryScreenText.rule(it, ruleNames) },
                portraits = portraits,
                itemDisplays = itemDisplays,
                winCards = { font -> StatisticsWinCards(font = font, texts = winText, tiles = winTiles, tileAssets = tileAssets) },
                now = query.now,
                browsePlayers = { parent -> openPlayers(client, parent) },
                returnScreen = returnScreen,
            ),
        )
        controller.refresh()
    }

    /**
     * 開啟玩家清單。
     *
     * @param client 客戶端。
     * @param parent 返回時回到的畫面。
     */
    private fun openPlayers(client: Minecraft, parent: Screen) {
        client.setScreen(
            StatisticsPlayersScreen(
                parent = parent,
                controller = StatisticsPlayersController(query = query, scope = scope),
                face = { context, id, x, y, size -> portraits.renderGui(playerId = id, isAi = false, context = context, x = x, y = y, size = size) },
                view = { player ->
                    open(
                        client = client,
                        playerId = Uuid.parse(player.playerId),
                        playerName = player.name,
                        conditions = PlayerStatisticsConditions(),
                        openedFromShare = false,
                        returnScreen = client.screen,
                    )
                },
            ),
        )
    }

    /**
     * 自動測試用：改變畫面的條件，與按下畫面上的按鈕相同。
     *
     * @param ruleModuleId 規則模組 ID。
     * @param humans 對手篩選。
     * @param recentOnly 是否只計算最近的對局。
     * @return 畫面沒有開啟時為 false。
     */
    @MahjongCraftPlatformApi
    fun automationFilter(ruleModuleId: String, humans: StatisticsHumanFilterDto, recentOnly: Boolean): Boolean {
        val screen = Minecraft.getInstance().screen as? PlayerStatisticsScreen ?: return false
        screen.controller.select(PlayerStatisticsConditions(ruleModuleId = ruleModuleId, humans = humans, recentOnly = recentOnly))
        return true
    }

    /**
     * 自動測試用：畫面目前條件的回覆。
     *
     * @return 回覆。畫面沒有開啟、還在查詢或查詢失敗時為 null。
     */
    @MahjongCraftPlatformApi
    fun automationResponse(): PlayerStatisticsResponseDto? {
        val state = (Minecraft.getInstance().screen as? PlayerStatisticsScreen)?.controller?.state ?: return null
        return state.response.takeIf { state.status == HistoryBrowseStatus.Ready }
    }

    /**
     * 自動測試用：畫面目前的徽章。
     *
     * @return 徽章的識別碼，依顯示順序排列，包含收合時沒有顯示的。畫面沒有開啟或還在查詢時為 null。
     */
    @MahjongCraftPlatformApi
    fun automationBadges(): List<String>? = (Minecraft.getInstance().screen as? PlayerStatisticsScreen)?.controller?.state?.takeIf { it.status == HistoryBrowseStatus.Ready }?.badges?.map { it.id }

    /**
     * 自動測試用：徽章或「+N」目前的位置與說明。
     *
     * @param badgeId 進度的識別碼。null 時為「+N」或收合按鈕。
     * @return 位置與說明。畫面沒有開啟或沒有顯示時為 null。
     */
    @MahjongCraftPlatformApi
    fun automationBadge(badgeId: String?): AutomationBadge? = (Minecraft.getInstance().screen as? PlayerStatisticsScreen)?.automationBadge(badgeId)

    /** 自動測試用：展開和牌條目達成次數並捲到最下方。畫面沒有開啟時不做事。 */
    @MahjongCraftPlatformApi
    fun automationShowPatterns() {
        (Minecraft.getInstance().screen as? PlayerStatisticsScreen)?.automationShowPatterns()
    }

    /**
     * 自動測試用：畫面目前的查詢是否失敗，例如伺服器關閉查閱。
     *
     * @return 查詢失敗時為 true。畫面沒有開啟時為 false。
     */
    @MahjongCraftPlatformApi
    fun automationFailed(): Boolean = (Minecraft.getInstance().screen as? PlayerStatisticsScreen)?.controller?.state?.status is HistoryBrowseStatus.Failed

    /**
     * 自動測試用：改變公開或分享狀態，與按下畫面上的按鈕相同。畫面沒有開啟時不做事。
     *
     * @param action 動作。
     */
    @MahjongCraftPlatformApi
    fun automationChangeSharing(action: StatisticsSharingActionDto) {
        (Minecraft.getInstance().screen as? PlayerStatisticsScreen)?.controller?.changeSharing(action)
    }

    /**
     * 自動測試用：畫面目前的公開與分享狀態。
     *
     * @return 狀態。畫面沒有開啟、還在等待回覆或沒有這些狀態時為 null。
     */
    @MahjongCraftPlatformApi
    fun automationSharing(): AutomationSharing? {
        val state = (Minecraft.getInstance().screen as? PlayerStatisticsScreen)?.controller?.state?.takeUnless { it.isChangingSharing }
        return state?.sharing?.let { AutomationSharing(isPublic = it.isPublic, remainingShare = it.remaining(query.now())) }
    }

    /**
     * 自動測試用：開啟玩家清單並輸入名稱。
     *
     * @param nameQuery 名稱的一部分。
     */
    @MahjongCraftPlatformApi
    fun automationSearch(nameQuery: String) {
        val client = Minecraft.getInstance()
        openOwn(client, returnScreen = null)
        client.screen?.let { openPlayers(client, it) }
        (client.screen as? StatisticsPlayersScreen)?.automationSearch(nameQuery)
    }

    /**
     * 自動測試用：玩家清單目前的內容。
     *
     * @return 玩家。清單沒有開啟或還在查詢時為 null。
     */
    @MahjongCraftPlatformApi
    fun automationPlayers(): List<StatisticsPlayerRowDto>? = (Minecraft.getInstance().screen as? StatisticsPlayersScreen)?.automationPlayers()

    /**
     * 自動測試用：與點擊聊天室的分享相同。
     *
     * @param playerId 分享的玩家。
     * @param ruleModuleId 分享的規則。
     */
    @MahjongCraftPlatformApi
    fun automationOpenShared(playerId: Uuid, ruleModuleId: String) = openShared(playerId, PlayerStatisticsConditions(ruleModuleId = ruleModuleId))

    /**
     * 自動測試用：畫面上的一個徽章或「+N」。
     *
     * @property x 中心的水平座標。
     * @property y 中心的垂直座標。
     * @property tooltip 游標停留時的說明。
     */
    @MahjongCraftPlatformApi
    data class AutomationBadge(val x: Int, val y: Int, val tooltip: List<String>)

    /**
     * 自動測試用：公開與分享狀態。
     *
     * @property isPublic 是否所有玩家都能查看。
     * @property remainingShare 分享的剩餘時間。沒有正在分享時為 null。
     */
    @MahjongCraftPlatformApi
    data class AutomationSharing(val isPublic: Boolean, val remainingShare: Duration?)
}
