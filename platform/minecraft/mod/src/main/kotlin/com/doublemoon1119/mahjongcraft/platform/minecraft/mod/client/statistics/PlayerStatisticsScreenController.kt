package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.concurrency.ClientThreadCoroutineDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsItemDisplayRegistry
import com.mojang.blaze3d.platform.InputConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import kotlin.uuid.toKotlinUuid

/**
 * 開啟對局數據畫面：麻將手冊入口、按鍵（預設未綁定）與指令。
 *
 * @property query 對局數據的查詢。
 * @property ruleNames 規則名稱來源。
 * @property portraits 玩家頭像的繪製。
 * @property itemDisplays 規則登記的統計項目的名稱與格式。
 * @param dispatcher 客戶端主執行緒排程。
 */
class PlayerStatisticsScreenController internal constructor(
    private val query: ClientPlayerStatisticsQuery,
    private val ruleNames: RuleModuleDisplayNameRegistry,
    private val portraits: PlayerPortraitRenderer,
    private val itemDisplays: PlayerStatisticsItemDisplayRegistry,
    dispatcher: ClientThreadCoroutineDispatcher,
) {
    /** 等待查詢回覆的工作。每次查詢都有等待上限，關閉畫面後自行結束。 */
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    /** 開啟畫面的按鍵，預設未綁定。 */
    private lateinit var openKeyBinding: KeyMapping

    /** 是否已完成事件註冊。 */
    private var registered = false

    /** 指令要求開啟、等待下一個 client tick 開啟。 */
    private var openRequested = false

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
        openRequested = true
    }

    /**
     * 從其他畫面開啟，返回時回到該畫面。
     *
     * @param returnScreen 返回時回到的畫面。
     */
    fun openFrom(returnScreen: Screen) {
        open(Minecraft.getInstance(), returnScreen)
    }

    /**
     * 開啟指令要求的畫面，並消耗按鍵事件。其他畫面開啟時按鍵不搶占使用者輸入。
     *
     * @param client 本次 tick 的客戶端。
     */
    private fun tick(client: Minecraft) {
        if (openRequested) {
            openRequested = false
            open(client, returnScreen = null)
        }
        while (openKeyBinding.consumeClick()) {
            if (client.screen == null) open(client, returnScreen = null)
        }
    }

    /**
     * 開啟自己的對局數據並開始查詢。不在世界中時不做事。
     *
     * @param client 客戶端。
     * @param returnScreen 返回時回到的畫面。關回遊戲時為 null。
     */
    private fun open(client: Minecraft, returnScreen: Screen?) {
        val player = client.player ?: return
        val controller = PlayerStatisticsController(query = query, scope = scope)
        client.setScreen(
            PlayerStatisticsScreen(
                controller = controller,
                playerId = player.uuid.toKotlinUuid(),
                playerName = player.gameProfile.name,
                ruleName = { HistoryScreenText.rule(it, ruleNames) },
                portraits = portraits,
                itemDisplays = itemDisplays,
                returnScreen = returnScreen,
            ),
        )
        controller.refresh()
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
}
