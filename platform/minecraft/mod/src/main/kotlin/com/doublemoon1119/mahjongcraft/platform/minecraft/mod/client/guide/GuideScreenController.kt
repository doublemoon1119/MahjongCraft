package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.BuiltInRuleCatalogueCategoryIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.guide.MinecraftGuideScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongHudPreviewRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRendererFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistry
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen

/**
 * 開啟「如何開始」畫面：麻將手冊入口、按鍵（預設未綁定）與指令。
 *
 * 記住上次看的頁籤，再次開啟時從同一頁開始。
 *
 * @property tileFaces 平面牌面的繪製。
 * @property sceneRenderers 建立示意場景的繪製器。
 * @property hudPreview 範例操作面板的繪製。
 * @property tileNames 牌名的查詢來源。
 * @property tileAssets 牌面素材鍵的查詢來源。
 * @property historyScreens 對局歷史畫面的開啟入口。
 * @property configScreens 客戶端設定畫面的開啟入口。
 * @property ruleCatalogueScreens 規則一覽畫面的開啟入口。
 */
class GuideScreenController internal constructor(
    private val tileFaces: MahjongTileFaceRenderer,
    private val sceneRenderers: GuideSceneRendererFactory,
    private val hudPreview: MahjongHudPreviewRenderer,
    private val tileNames: TileDisplayNameRegistry,
    private val tileAssets: MinecraftTileAssetRegistry,
    private val historyScreens: HistoryScreenController,
    private val configScreens: MahjongClientConfigScreenController,
    private val ruleCatalogueScreens: RuleCatalogueScreenController,
) {
    /** 開啟畫面的按鍵，預設未綁定。 */
    private lateinit var openKeyBinding: KeyMapping

    /** 是否已完成事件註冊。 */
    private var registered = false

    /** 指令要求開啟、等待下一個 client tick 開啟。 */
    private var openRequested = false

    /** 上次看的頁籤。 */
    private var lastTab = GuideTab.SETUP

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
                MinecraftGuideScreenKeys.OPEN_KEY,
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.value,
                MinecraftClientConfigScreenKeys.KEY_CATEGORY,
            ),
        )
        events.onClientTickEnd(::tick)
    }

    /**
     * 自動測試用：把攻略目前頁籤第一個可以轉動的場景捲進內容區。
     *
     * @return 場景可見部分中央的位置與所有場景的轉動角度總和。不在攻略畫面或目前頁籤沒有可轉動的場景時為 null。
     */
    @MahjongCraftPlatformApi
    fun automationRevealRotatableScene(): Triple<Double, Double, Float>? {
        val guide = Minecraft.getInstance().screen as? GuideScreen ?: return null
        val (x, y) = guide.revealRotatableScene() ?: return null
        return Triple(x, y, guide.totalSceneYaw)
    }

    /**
     * 自動測試用：攻略所有場景的轉動角度總和。
     *
     * @return 角度總和。不在攻略畫面時為 null。
     */
    @MahjongCraftPlatformApi
    fun automationSceneYaw(): Float? = (Minecraft.getInstance().screen as? GuideScreen)?.totalSceneYaw

    /**
     * 自動測試用：把攻略目前頁籤的滑鼠模式示意畫面捲進內容區。
     *
     * @return 示意畫面在畫面上的範圍。不在攻略畫面或目前頁籤沒有時為 null。
     */
    @MahjongCraftPlatformApi
    fun automationRevealMouseMode(): ScreenRectangle? = (Minecraft.getInstance().screen as? GuideScreen)?.revealMouseMode()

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
            if (client.level != null) open(client, returnScreen = null)
        }
        while (openKeyBinding.consumeClick()) {
            if (client.screen == null) open(client, returnScreen = null)
        }
    }

    /**
     * 開啟畫面。
     *
     * @param client 客戶端。
     * @param returnScreen 返回時回到的畫面。關回遊戲時為 null。
     */
    private fun open(client: Minecraft, returnScreen: Screen?) {
        client.setScreen(
            GuideScreen(
                tileFaces = tileFaces,
                sceneRenderers = sceneRenderers,
                hudPreview = hudPreview,
                tileNames = tileNames,
                tileAssets = tileAssets,
                openAction = ::openAction,
                returnScreen = returnScreen,
                tab = lastTab,
                onTabChanged = { lastTab = it },
            ),
        )
    }

    /**
     * 開啟按鈕對應的畫面，返回時回到「如何開始」。
     *
     * @param action 按鈕對應的畫面。
     * @param returnScreen 「如何開始」畫面。
     */
    private fun openAction(action: GuideAction, returnScreen: Screen) {
        when (action) {
            GuideAction.HISTORY -> historyScreens.openFrom(returnScreen)
            GuideAction.CLIENT_CONFIG -> configScreens.openFrom(returnScreen)
            GuideAction.RULE_BASICS -> ruleCatalogueScreens.openFrom(returnScreen = returnScreen, categoryId = BuiltInRuleCatalogueCategoryIds.BASICS)
        }
    }
}
