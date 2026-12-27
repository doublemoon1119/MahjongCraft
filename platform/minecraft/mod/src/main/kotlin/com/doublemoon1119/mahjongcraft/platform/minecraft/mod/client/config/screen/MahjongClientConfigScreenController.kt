package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlUpdateCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlDisplayResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlSettingsOpener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRendererFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen.HistoryScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeSettingsOpener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen

/**
 * 集中註冊並處理 Client Config Screen 的快捷鍵與程式化開啟入口。
 *
 * @property configStore 本機客戶端設定儲存區。
 * @property automaticCoordinator 本局自動操作更新協調器。
 * @property displayResolver 自動操作顯示解析器。
 * @property preferenceService 手牌偏好保存服務。
 * @property historyScreenController 對局歷史畫面控制器。
 * @property ruleCatalogueScreenController 規則一覽畫面控制器。
 * @property hudPreviewRenderer HUD 位置編輯器的真實 HUD 預覽繪製。
 * @property themeSwitcher 讀取與更換主題。
 * @property sceneRenderers 建立主題畫面中場景的繪製器。
 * @property tileAssets 全部麻將牌的牌面，供主題畫面使用。
 */
class MahjongClientConfigScreenController(
    private val configStore: MahjongClientConfigStore,
    private val automaticCoordinator: ClientAutomaticControlUpdateCoordinator,
    private val displayResolver: AutomaticControlDisplayResolver,
    private val preferenceService: ClientAutoSortHandPreferenceService,
    private val historyScreenController: HistoryScreenController,
    private val ruleCatalogueScreenController: RuleCatalogueScreenController,
    private val hudPreviewRenderer: MahjongHudPreviewRenderer,
    private val themeSwitcher: ThemeSwitcher,
    private val sceneRenderers: GuideSceneRendererFactory,
    private val tileAssets: MinecraftTileAssetRegistry,
) : AutomaticControlSettingsOpener,
    MouseModeSettingsOpener {
    /** 開啟 Client Config Screen 的按鍵綁定，預設不綁定。分號預設開啟麻將手冊。 */
    override lateinit var openKey: KeyMapping
        private set

    /** 開啟對局歷史的快捷鍵。 */
    private lateinit var historyKeyBinding: KeyMapping

    /** 開啟規則一覽的快捷鍵，預設不綁定。 */
    private lateinit var ruleCatalogueKeyBinding: KeyMapping

    /** 是否已完成事件註冊。 */
    private var registered = false

    /** 指令要求開啟、等待下一個 client tick 開啟的畫面。沒有時為 null。 */
    private var requestedTarget: ClientConfigCommandTarget? = null

    /**
     * 註冊按鍵綁定與 client tick listener。只能在 client entrypoint 呼叫一次。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        if (registered) return
        registered = true
        openKey = events.registerKeyMapping(
            mapping = KeyMapping(
                MinecraftClientConfigScreenKeys.OPEN_KEY,
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.value,
                MinecraftClientConfigScreenKeys.KEY_CATEGORY,
            ),
        )
        historyKeyBinding = events.registerKeyMapping(
            mapping = KeyMapping(
                MinecraftClientConfigScreenKeys.OPEN_HISTORY_KEY,
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.value,
                MinecraftClientConfigScreenKeys.KEY_CATEGORY,
            ),
        )
        ruleCatalogueKeyBinding = events.registerKeyMapping(
            mapping = KeyMapping(
                MinecraftClientConfigScreenKeys.OPEN_RULE_CATALOGUE_KEY,
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.value,
                MinecraftClientConfigScreenKeys.KEY_CATEGORY,
            ),
        )
        events.onClientTickEnd(::tick)
    }

    /**
     * 立即開啟設定畫面，返回時回到 [returnScreen]。
     *
     * @param returnScreen 開啟設定畫面的畫面。
     */
    override fun openFrom(returnScreen: Screen) {
        open(Minecraft.getInstance(), returnScreen)
    }

    override fun openAutomatic() {
        Minecraft.getInstance().setScreen(screen(parent = null, initialCategory = MahjongClientConfigScreen.Category.AUTOMATIC))
    }

    /**
     * 從指令開啟設定畫面，或直接開啟其中的主題畫面、HUD 位置編輯器。延到下一個 client tick，避免指令執行後關閉聊天畫面時
     * 一併關掉開啟的畫面。
     *
     * @param target 要開啟的畫面。
     */
    fun openFromCommand(target: ClientConfigCommandTarget = ClientConfigCommandTarget.SETTINGS) {
        requestedTarget = target
    }

    /**
     * 開啟指令要求的設定畫面，並消耗快捷鍵事件。其他畫面開啟時快捷鍵不搶占使用者輸入。
     *
     * @param client 本次 tick 的客戶端。
     */
    private fun tick(client: Minecraft) {
        requestedTarget?.let { target ->
            requestedTarget = null
            open(client, target)
        }
        while (openKey.consumeClick()) {
            if (client.screen == null) {
                open(client, null)
            }
        }
        while (historyKeyBinding.consumeClick()) {
            if (client.screen == null) {
                historyScreenController.openFromCommand()
            }
        }
        while (ruleCatalogueKeyBinding.consumeClick()) {
            if (client.screen == null) {
                ruleCatalogueScreenController.openGeneral()
            }
        }
    }

    /**
     * 開啟指令指定的畫面。主題畫面與 HUD 位置編輯器由設定畫面開啟，所以先顯示設定畫面。
     *
     * @param client 要開啟畫面的客戶端。
     * @param target 要開啟的畫面。
     */
    private fun open(client: Minecraft, target: ClientConfigCommandTarget) {
        val category = if (target == ClientConfigCommandTarget.THEMES) MahjongClientConfigScreen.Category.VISUAL_FEEDBACK else MahjongClientConfigScreen.Category.HUD
        val settings = screen(parent = null, initialCategory = category)
        client.setScreen(settings)
        when (target) {
            ClientConfigCommandTarget.SETTINGS -> Unit
            ClientConfigCommandTarget.THEMES -> settings.openThemeScreen()
            ClientConfigCommandTarget.HUD_LAYOUT -> settings.openHudLayoutEditor()
        }
    }

    /**
     * 建立設定畫面並保留返回目標。
     *
     * @param client 要開啟畫面的客戶端。
     * @param parent 返回目標。null 表示關回遊戲。
     */
    private fun open(client: Minecraft, parent: Screen?) {
        client.setScreen(screen(parent))
    }

    /**
     * 建立設定畫面但不開啟，供其他模組的畫面自己切換，例如模組清單的設定按鈕。
     *
     * @param parent 返回目標。null 表示關回遊戲。
     * @return 設定畫面。
     */
    fun screen(parent: Screen?): Screen = screen(parent, MahjongClientConfigScreen.Category.HUD)

    /**
     * 建立指定分類的設定畫面但不開啟。
     *
     * @param parent 返回目標。null 表示關回遊戲。
     * @param initialCategory 開啟時顯示的分類。
     * @return 設定畫面。
     */
    private fun screen(parent: Screen?, initialCategory: MahjongClientConfigScreen.Category): MahjongClientConfigScreen = MahjongClientConfigScreen(
        parent = parent,
        initialCategory = initialCategory,
        configStore = configStore,
        automaticCoordinator = automaticCoordinator,
        displayResolver = displayResolver,
        preferenceService = preferenceService,
        hudPreviewRenderer = hudPreviewRenderer,
        themeSwitcher = themeSwitcher,
        sceneRenderers = sceneRenderers,
        tileAssets = tileAssets,
    )
}
