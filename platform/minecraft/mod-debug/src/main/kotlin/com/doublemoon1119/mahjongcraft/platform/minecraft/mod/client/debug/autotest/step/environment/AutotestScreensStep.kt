package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.guide.MinecraftGuideScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.hud.HudPreviewScenarioRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.pressButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.screenButtons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.usesKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.dragMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.reinitialize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.scrollScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.setMenuBackgroundBlur
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.GuideScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handbook.MahjongHandbookScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.releaseMouseButton
import com.mojang.blaze3d.platform.InputConstants
import org.koin.core.context.GlobalContext

/**
 * 從正式的入口逐一打開本 mod 的獨立畫面。
 *
 * - 截圖，往下捲動後再截一張，最後以 Esc 的方式關閉並確認回到遊戲畫面。
 * - 只檢查打開、捲動與關閉時沒有出錯，畫面內容由截圖確認。
 * - 其他步驟關掉畫面背景的模糊，這個步驟打開，截圖與玩家預設看到的相同。
 * - 另外檢查攻略在按住場景轉動時重建（例如切換語言），舊的拖曳會結束。
 */
internal object AutotestScreensStep : AutotestStep {
    override val id: String = "screens"

    override suspend fun run(context: AutotestContext) {
        setMenuBackgroundBlur(context.client, enabled = true)
        try {
            context.tourScreens()
        } finally {
            setMenuBackgroundBlur(context.client, enabled = false)
        }
    }

    /** 依序打開每個畫面並檢查。 */
    private suspend fun AutotestContext.tourScreens() {
        client.setScreen(null)
        val koin = GlobalContext.get()
        val screens = listOf(
            TourScreen("handbook", "HandbookScreen") { koin.get<MahjongHandbookScreenController>().openFromCommand() },
            TourScreen("guide", "GuideScreen") { koin.get<GuideScreenController>().openFromCommand() },
            TourScreen("config", "MahjongClientConfigScreen") { koin.get<MahjongClientConfigScreenController>().openFromCommand() },
            TourScreen("rule-catalogue", "RuleCatalogueScreen") { koin.get<RuleCatalogueScreenController>().openGeneral() },
        )
        screens.forEach { screen -> if (!tour(screen)) return }
        if (!guideSceneDragEndsOnRebuild()) return
        configSubScreens()
    }

    /**
     * 在 HUD 版面編輯器中依序切換操作面板的每個預覽情境，各截一張圖。第一次展開情境清單時也截一張圖。
     *
     * 與玩家用鍵盤操作相同：打開情境選單，往下移一個選項再按 Enter。
     *
     * @return 每次切換都換到下一個情境時為 true。
     */
    private suspend fun AutotestContext.hudLayoutScenarios(): Boolean {
        val registered = GlobalContext.get().get<HudPreviewScenarioRegistry>().scenarios
        val scenarios = listOf(MinecraftClientConfigScreenKeys.HUD_LAYOUT_SCENARIO_CALL to "call") +
            registered.map { it.translationKey to it.id.substringAfter(':').replace('/', '-') }
        scenarios.zipWithNext().forEachIndexed { index, (current, next) ->
            if (!check("The HUD layout scenario list opens", pressButton(current.first))) return false
            if (index == 0) {
                waitTicks(SCREEN_SETTLE_TICKS)
                screenshot("hud-layout-editor-scenario-list")
            }
            val screen = checkNotNull(client.screen)
            screen.pressKey(InputConstants.KEY_DOWN, 0, 0)
            screen.pressKey(InputConstants.KEY_RETURN, 0, 0)
            val switched = waitUntil { screenButtons().any { it.message.usesKey(next.first) } }
            if (!check("The HUD layout scenario switches to ${next.second}", switched)) return false
            waitTicks(SCREEN_SETTLE_TICKS)
            screenshot("hud-layout-editor-${next.second}")
        }
        return true
    }

    /**
     * 檢查設定畫面的子畫面與未儲存提示。
     *
     * - 從設定畫面打開 HUD 版面編輯器，逐一切換操作面板的預覽情境後返回。
     * - 改動一個設定後關閉，確認出現未儲存提示，選擇不儲存，設定檔不受影響。
     */
    private suspend fun AutotestContext.configSubScreens() {
        GlobalContext.get().get<MahjongClientConfigScreenController>().openFromCommand()
        if (!check("The config screen opens again", waitForScreen("MahjongClientConfigScreen"))) return
        listOf(
            MinecraftClientConfigScreenKeys.CATEGORY_GAME_PANELS to "game-panels",
            MinecraftClientConfigScreenKeys.CATEGORY_VISUAL_FEEDBACK to "visual-feedback",
            MinecraftClientConfigScreenKeys.CATEGORY_MOUSE_MODE to "mouse-mode",
        ).forEach { (category, name) ->
            if (!check("The $name settings are opened", pressButton(category))) return
            waitTicks(SCREEN_SETTLE_TICKS)
            screenshot("config-$name")
        }
        if (!check("The HUD settings are opened", pressButton(MinecraftClientConfigScreenKeys.CATEGORY_HUD))) return
        waitTicks(SCREEN_SETTLE_TICKS)
        if (!check("The HUD layout button is pressed", pressButton(MinecraftClientConfigScreenKeys.EDIT_HUD_LAYOUT))) return
        if (!check("The HUD layout editor opens", waitForScreen("MahjongHudLayoutEditorScreen"))) return
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("hud-layout-editor")
        if (!hudLayoutScenarios()) return
        if (!check("The page of the HUD layout editor is switched", pressButton(MinecraftClientConfigScreenKeys.HUD_LAYOUT_PAGE_STANDARD))) return
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("hud-layout-editor-mouse-mode")
        checkNotNull(client.screen).onClose()
        if (!check("The HUD layout editor returns to the config screen", waitForScreen("MahjongClientConfigScreen"))) return
        if (!check("A setting is changed", pressButton(MinecraftClientConfigScreenKeys.ENABLED))) return
        checkNotNull(client.screen).onClose()
        if (!check("Closing with a change asks about unsaved changes", waitForScreen("UnsavedChangesConfirmationScreen"))) return
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("unsaved-changes")
        if (!check("The change is discarded", pressButton(MinecraftClientConfigScreenKeys.DISCARD_CHANGES))) return
        check("Discarding closes the config screen", waitUntil { client.screen == null }, "screen ${client.screen?.javaClass?.simpleName}")
    }

    /**
     * 在攻略以真實的滑鼠事件檢查：按住可轉動的場景時畫面重建，之後移動滑鼠不會再轉動；重新按下可以照常轉動。
     *
     * 先點選有可轉動場景的「準備」頁籤，不受上次停在哪一頁影響。重建直接呼叫畫面的初始化，和切換語言時的重建相同，
     * 不經過改變視窗大小的入口。
     *
     * 最後截下「對局」頁籤的牌桌場景與滑鼠模式的示意畫面。
     *
     * @return 全部檢查通過時為 true。
     */
    private suspend fun AutotestContext.guideSceneDragEndsOnRebuild(): Boolean {
        val guide = GlobalContext.get().get<GuideScreenController>()
        guide.openFromCommand()
        if (!check("The guide opens for the scene drag check", waitForScreen("GuideScreen"))) return false
        waitTicks(SCREEN_SETTLE_TICKS)
        // 已經在這一頁時按下頁籤不會有任何變化，所以不檢查回傳值。
        pressButton(MinecraftGuideScreenKeys.TAB_SETUP)
        val screen = checkNotNull(client.screen)
        val (x, y, before) = guide.automationRevealRotatableScene() ?: return check("The guide shows a rotatable scene", false)
        if (!check("Pressing the guide scene starts a drag", screen.pressMouseButton(x, y, InputConstants.MOUSE_BUTTON_LEFT))) return false
        screen.reinitialize(client)
        screen.dragMouse(x + SCENE_DRAG_PIXELS, y, InputConstants.MOUSE_BUTTON_LEFT, SCENE_DRAG_PIXELS, 0.0)
        val dragged = guide.automationSceneYaw()
        screen.releaseMouseButton(x + SCENE_DRAG_PIXELS, y, InputConstants.MOUSE_BUTTON_LEFT)
        if (!check("A guide scene rotation ends when the guide is rebuilt", dragged == before, "yaw $before -> $dragged")) return false
        val (againX, againY, start) = guide.automationRevealRotatableScene() ?: return check("The guide shows a rotatable scene again", false)
        screen.pressMouseButton(againX, againY, InputConstants.MOUSE_BUTTON_LEFT)
        screen.dragMouse(againX + SCENE_DRAG_PIXELS, againY, InputConstants.MOUSE_BUTTON_LEFT, SCENE_DRAG_PIXELS, 0.0)
        val rotated = guide.automationSceneYaw()
        screen.releaseMouseButton(againX + SCENE_DRAG_PIXELS, againY, InputConstants.MOUSE_BUTTON_LEFT)
        if (!check("A new press on a guide scene rotates it", rotated != null && rotated != start, "yaw $start -> $rotated")) return false
        pressButton(MinecraftGuideScreenKeys.TAB_PLAY)
        if (!check("The guide shows the table in play", guide.automationRevealRotatableScene() != null)) return false
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("guide-table")
        val area = guide.automationRevealMouseMode()
        if (!check("The guide shows mouse mode", area != null) || area == null) return false
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("guide-mouse-mode")
        AutotestCursor.placeAt(client, area.left() + area.width() / 2, area.top() + area.height() * 4 / 5)
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("guide-mouse-mode-hand")
        AutotestCursor.placeAt(client, area.left() + area.width() / 2, area.top() + area.height() * 2 / 5)
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("guide-mouse-mode-table-status")
        AutotestCursor.placeAt(client, area.right() - area.width() / 14, area.top() + area.height() / 24)
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("guide-mouse-mode-settings")
        AutotestCursor.release()
        screen.onClose()
        return check("The guide closes after the scene drag check", waitUntil { client.screen == null }, "screen ${client.screen?.javaClass?.simpleName}")
    }

    /**
     * 打開一個畫面，截圖、捲動後再截圖，然後關閉。
     *
     * @param screen 要巡覽的畫面。
     * @return 打開與關閉都成功時為 true。
     */
    private suspend fun AutotestContext.tour(screen: TourScreen): Boolean {
        screen.open()
        val opened = waitUntil { client.screen?.javaClass?.simpleName == screen.className }
        if (!check("The ${screen.name} screen opens", opened, "screen ${client.screen?.javaClass?.simpleName}")) return false
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("${screen.name}-opened")
        val current = checkNotNull(client.screen)
        scrollScreen(current, current.width / 2.0, current.height / 2.0, SCROLL_DELTA)
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("${screen.name}-scrolled")
        current.onClose()
        return check("The ${screen.name} screen closes back to the game", waitUntil { client.screen == null }, "screen ${client.screen?.javaClass?.simpleName}")
    }

    /**
     * 一個要巡覽的畫面。
     *
     * @property name 截圖與檢查使用的名稱。
     * @property className 打開後應該出現的畫面類別名稱。
     * @property open 從正式入口打開畫面。
     */
    private class TourScreen(val name: String, val className: String, val open: () -> Unit)

    /** 每次往下捲動的量。 */
    private const val SCROLL_DELTA = -10.0

    /** 檢查場景轉動時往右拖曳的距離。 */
    private const val SCENE_DRAG_PIXELS = 60.0
}
