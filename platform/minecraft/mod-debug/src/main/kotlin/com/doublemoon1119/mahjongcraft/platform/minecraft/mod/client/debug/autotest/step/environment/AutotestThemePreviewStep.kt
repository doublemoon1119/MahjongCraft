package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestThemePack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.pressButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.selectPacks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.usesKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ResourcePackSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.MinecraftThemeScreenKeys
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.client.gui.components.AbstractWidget
import org.koin.core.context.GlobalContext
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * 確認主題畫面中，套用前的預覽與套用後的樣子相同。
 *
 * - 以更換圖片的測試主題，逐頁比較套用前後的預覽框，再從套用中的主題預覽預設外觀。
 * - 換了形狀的東西套用前只顯示說明，套用後才看得到。
 * - 不論成敗，最後都還原原本選取的資源包並刪除測試主題。
 */
internal object AutotestThemePreviewStep : AutotestStep {
    override val id: String = "theme-preview"

    /** 重新載入資源時遊戲會暫停，不能在加速中進行。 */
    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        val packs = client.resourcePackRepository
        val selected = packs.selectedIds.toList()
        try {
            AutotestThemePack.write(client.resourcePackDirectory, client.resourceManager)
            packs.reload()
            val default = context.comparePreviews(selected) ?: return
            if (!context.checkTitleScreen(selected, default)) return
            context.checkDamagedTheme()
        } finally {
            withContext(NonCancellable) {
                client.setScreen(null)
                try {
                    context.selectPacks(selected)
                } finally {
                    AutotestThemePack.delete(client.resourcePackDirectory)
                    packs.reload()
                    GlobalContext.get().get<ResourcePackSelection>().save()
                }
            }
        }
    }

    /**
     * 比較套用前後的每一頁。
     *
     * @param selected 原本選取的資源包。
     * @return 套用前預設外觀的每一頁。無法完成比較時為 null，已記為一項檢查。
     */
    private suspend fun AutotestContext.comparePreviews(selected: List<String>): Map<Page, BufferedImage>? {
        val index = GlobalContext.get().get<ResourcePackSelection>().themes().indexOfFirst { it.id == AutotestThemePack.ID } + 1
        if (!check("The test theme is listed", index > 0) || !openThemes() || !checkTileLabels()) return null
        val default = capturePages("default") ?: return null
        repeat(index) { pressButton(MinecraftThemeScreenKeys.NEXT) }
        val preview = capturePages("preview") ?: return null
        check("The preview does not change the packs", client.resourcePackRepository.selectedIds.toList() == selected)

        if (!check("Apply is pressed", pressButton(MinecraftClientConfigScreenKeys.APPLY))) return null
        val finished = waitUntil { !GlobalContext.get().get<ThemeSwitcher>().isSwitching && client.overlay == null }
        val active = client.resourcePackRepository.selectedIds.toList()
        if (!check("The theme is applied", finished && active == selected + AutotestThemePack.ID, "selected $active")) return null
        val applied = capturePages("applied") ?: return null
        repeat(index) { pressButton(MinecraftThemeScreenKeys.PREVIOUS) }
        val restored = capturePages("default-preview") ?: return null

        PAGES.forEach { page ->
            val changed = difference(default.getValue(page), applied.getValue(page))
            if (page.isChanged) {
                check("${page.name} looks different with the theme", changed > MINIMUM_CHANGE, "$changed of the picture")
            } else {
                check("${page.name} looks the same with the theme", changed <= TOLERATED_DIFFERENCE, "$changed of the picture")
            }
            if (page.isReshaped) {
                val hidden = difference(preview.getValue(page), restored.getValue(page))
                check("${page.name} shows only the note in both directions", hidden <= TOLERATED_DIFFERENCE, "$hidden of the picture differs")
                check("${page.name} appears after applying", difference(preview.getValue(page), applied.getValue(page)) > MINIMUM_CHANGE)
            } else {
                val before = difference(preview.getValue(page), applied.getValue(page))
                check("${page.name} is previewed as it looks after applying", before <= TOLERATED_DIFFERENCE, "$before of the picture differs")
                val back = difference(restored.getValue(page), default.getValue(page))
                check("${page.name} previews the default look while the theme is on", back <= TOLERATED_DIFFERENCE, "$back of the picture differs")
            }
        }
        return default
    }

    /**
     * 確認沒有載入世界時，從主選單看到的場景與在世界中相同，桌上的面板也在。結束後回到測試世界。
     *
     * @param selected 原本選取的資源包。
     * @param default 在世界中看到的預設外觀。
     * @return 回到測試世界時為 true。
     */
    private suspend fun AutotestContext.checkTitleScreen(selected: List<String>, default: Map<Page, BufferedImage>): Boolean {
        client.setScreen(null)
        if (!selectPacks(selected)) return false
        AutotestWorld.saveAndQuit(client)
        if (!waitToLeaveWorld("Left the world to preview from the title screen")) return false
        if (openThemes()) {
            capturePages("title", category = MinecraftThemeScreenKeys.PREVIEW_SCENES)?.forEach { (page, picture) ->
                val changed = difference(picture, default.getValue(page))
                check("${page.name} looks the same without a world", changed <= TOLERATED_DIFFERENCE, "$changed of the picture differs")
            }
        }
        return waitToEnterWorld("Entered the world again after previewing from the title screen", AutotestWorld.reenter(client))
    }

    /** 確認預覽內容損壞的主題時遊戲照常執行，每一頁都能翻到，而且損壞的牌面圖片與套用後相同。 */
    private suspend fun AutotestContext.checkDamagedTheme() {
        AutotestThemePack.damage(client.resourcePackDirectory)
        if (!openThemes()) return
        val index = GlobalContext.get().get<ResourcePackSelection>().themes().indexOfFirst { it.id == AutotestThemePack.ID } + 1
        repeat(index) { pressButton(MinecraftThemeScreenKeys.NEXT) }
        val preview = capturePages("damaged") ?: return
        check("A damaged theme can be previewed", client.screen?.javaClass?.simpleName == "ThemeScreen", "screen ${client.screen}")

        if (!check("Apply is pressed", pressButton(MinecraftClientConfigScreenKeys.APPLY))) return
        val finished = waitUntil { !GlobalContext.get().get<ThemeSwitcher>().isSwitching && client.overlay == null }
        if (!check("The damaged theme is applied", finished && AutotestThemePack.ID in client.resourcePackRepository.selectedIds)) return
        capturePages("damaged-applied", category = MinecraftThemeScreenKeys.PREVIEW_ENTITIES)?.forEach { (page, picture) ->
            val changed = difference(preview.getValue(page), picture)
            check("${page.name} of a damaged theme is previewed as it looks after applying", changed <= TOLERATED_DIFFERENCE, "$changed of the picture differs")
        }
    }

    /**
     * 確認整副牌的預覽依設定顯示牌面角落的標籤。
     *
     * @return 截到兩種設定的預覽時為 true。無法截圖時為 false，已記為一項檢查。
     */
    private suspend fun AutotestContext.checkTileLabels(): Boolean {
        val page = PAGES.first { it.name == "tile-set" }
        if (!check("The entity category is pressed", pressButton(page.category))) return false
        repeat(PAGES.filter { it.category == page.category }.indexOf(page)) { pressButton(MinecraftThemeScreenKeys.NEXT_PAGE) }
        val store = GlobalContext.get().get<MahjongClientConfigStore>()
        val original = store.current
        try {
            store.save(original.copy(tileLabelsEnabled = false))
            val hidden = capturePreview("labels-off") ?: return false
            store.save(original.copy(tileLabelsEnabled = true))
            val shown = capturePreview("labels-on") ?: return false
            check("The tile set shows labels only when the player wants them", difference(hidden, shown) > MINIMUM_LABEL_CHANGE)
        } finally {
            store.save(original)
        }
        return check("The interface category is pressed", pressButton(PAGES.first().category))
    }

    /**
     * 從設定畫面打開主題畫面。
     *
     * @return 打開時為 true。
     */
    private suspend fun AutotestContext.openThemes(): Boolean {
        GlobalContext.get().get<MahjongClientConfigScreenController>().openFromCommand()
        if (!check("The config screen opens", waitForScreen("MahjongClientConfigScreen"))) return false
        if (!check("The appearance tab is pressed", pressButton(MinecraftClientConfigScreenKeys.CATEGORY_VISUAL_FEEDBACK))) return false
        if (!check("The theme button is pressed", waitUntil { pressButton(MinecraftThemeScreenKeys.OPEN) })) return false
        return check("The theme screen opens", waitForScreen("ThemeScreen"))
    }

    /**
     * 截下每一頁的預覽框。
     *
     * @param look 目前預覽的外觀，用於截圖名稱。
     * @param category 只截這個分類。省略時截全部分類。
     * @return 每一頁的預覽框。無法截圖時為 null，已記為一項檢查。
     */
    private suspend fun AutotestContext.capturePages(look: String, category: String? = null): Map<Page, BufferedImage>? {
        val pictures = mutableMapOf<Page, BufferedImage>()
        PAGES.filter { category == null || it.category == category }.groupBy(Page::category).forEach { (key, pages) ->
            if (!check("The category $key is pressed", pressButton(key))) return null
            settle()
            pages.forEach { page ->
                pictures[page] = capturePreview("$look-${page.name}") ?: return null
                if (!check("The next page is pressed", pressButton(MinecraftThemeScreenKeys.NEXT_PAGE))) return null
            }
        }
        return pictures
    }

    /**
     * 截下目前這一頁，取出兩個換頁箭頭之間的範圍。
     *
     * @param name 截圖名稱。
     * @return 預覽框的內容。無法截圖時為 null，已記為一項檢查。
     */
    private suspend fun AutotestContext.capturePreview(name: String): BufferedImage? {
        settle()
        val image = if (screenshot(name)) finishedScreenshot(name)?.let { ImageIO.read(it.toFile()) } else null
        val previous = arrow(MinecraftThemeScreenKeys.PREVIOUS_PAGE)
        val next = arrow(MinecraftThemeScreenKeys.NEXT_PAGE)
        if (!check("The preview $name can be read back", image != null && previous != null && next != null)) return null
        checkNotNull(image)
        checkNotNull(previous)
        checkNotNull(next)
        val scale = image.width / client.window.guiScaledWidth.toDouble()
        val left = ((previous.x + previous.width) * scale).toInt()
        val halfHeight = (previous.height * scale * VISIBLE_ARROW_HEIGHTS / 2).toInt()
        val centre = ((previous.y + previous.height / 2) * scale).toInt()
        return image.getSubimage(left, centre - halfHeight, (next.x * scale).toInt() - left, halfHeight * 2)
    }

    /** 等畫面穩定。主選單沒有世界，改以用戶端的刻數計算。 */
    private suspend fun AutotestContext.settle() = if (client.level == null) waitClientTicks(SCREEN_SETTLE_TICKS) else waitTicks(SCREEN_SETTLE_TICKS)

    /**
     * 目前畫面的換頁箭頭。
     *
     * @param key 箭頭的翻譯鍵。
     * @return 箭頭。只有一頁時為 null。
     */
    private fun AutotestContext.arrow(key: String): AbstractWidget? = client.screen?.children().orEmpty().filterIsInstance<AbstractWidget>().find { it.message.usesKey(key) }

    /**
     * 兩張圖明顯不同的像素比例。
     *
     * @param first 第一張圖。
     * @param second 同樣大小的第二張圖。
     * @return 0 到 1 之間的比例。
     */
    private fun difference(first: BufferedImage, second: BufferedImage): Double {
        val different = (0 until first.height).sumOf { y ->
            (0 until first.width).count { x ->
                val a = first.getRGB(x, y)
                val b = second.getRGB(x, y)
                CHANNEL_SHIFTS.any { abs((a shr it and 0xFF) - (b shr it and 0xFF)) > CHANNEL_TOLERANCE }
            }
        }
        return different.toDouble() / (first.width * first.height)
    }

    /**
     * 要比較的一頁。
     *
     * @property name 截圖與檢查使用的名稱。
     * @property category 所在分類的翻譯鍵。
     * @property isChanged 測試主題是否更換它的外觀。
     * @property isReshaped 測試主題是否更換它的形狀。
     */
    private data class Page(val name: String, val category: String, val isChanged: Boolean = true, val isReshaped: Boolean = false)

    /** 每個分類的頁面，依換頁順序。 */
    private val PAGES = listOf(
        Page("menus", MinecraftThemeScreenKeys.PREVIEW_INTERFACE, isChanged = false),
        Page("hud", MinecraftThemeScreenKeys.PREVIEW_INTERFACE),
        Page("mouse-mode", MinecraftThemeScreenKeys.PREVIEW_INTERFACE),
        Page("tile-entity", MinecraftThemeScreenKeys.PREVIEW_ENTITIES),
        Page("tile-set", MinecraftThemeScreenKeys.PREVIEW_ENTITIES),
        Page("dice", MinecraftThemeScreenKeys.PREVIEW_ENTITIES),
        Page("scoring-stick", MinecraftThemeScreenKeys.PREVIEW_ENTITIES),
        Page("ruler", MinecraftThemeScreenKeys.PREVIEW_ENTITIES),
        Page("bot", MinecraftThemeScreenKeys.PREVIEW_ENTITIES),
        Page("wooden-table", MinecraftThemeScreenKeys.PREVIEW_BLOCKS),
        Page("concrete-table", MinecraftThemeScreenKeys.PREVIEW_BLOCKS),
        Page("wooden-stool", MinecraftThemeScreenKeys.PREVIEW_BLOCKS),
        Page("plastic-stool", MinecraftThemeScreenKeys.PREVIEW_BLOCKS, isReshaped = true),
        Page("tile-items", MinecraftThemeScreenKeys.PREVIEW_ITEMS),
        Page("transparent-tile-items", MinecraftThemeScreenKeys.PREVIEW_ITEMS),
        Page("extension-tile-items", MinecraftThemeScreenKeys.PREVIEW_ITEMS),
        Page("other-items", MinecraftThemeScreenKeys.PREVIEW_ITEMS, isReshaped = true),
        Page("table-start", MinecraftThemeScreenKeys.PREVIEW_SCENES),
        Page("table-playing", MinecraftThemeScreenKeys.PREVIEW_SCENES),
    )

    /** 比較範圍的高度是換頁箭頭的幾倍。 */
    private const val VISIBLE_ARROW_HEIGHTS = 5

    /** 主題至少要改變這麼多像素，才算看得出不同。 */
    private const val MINIMUM_CHANGE = 0.01

    /** 打開牌面標籤後至少要改變的像素比例。標籤只佔每張牌的一小角。 */
    private const val MINIMUM_LABEL_CHANGE = 0.001

    /** 重新合併圖片後邊緣可能差一點，低於這個比例視為相同。 */
    private const val TOLERATED_DIFFERENCE = 0.005

    /** 色版相差超過這麼多才算明顯不同。 */
    private const val CHANNEL_TOLERANCE = 24

    /** 紅、綠、藍色版在 RGB 顏色中的位元位置。 */
    private val CHANNEL_SHIFTS = listOf(16, 8, 0)
}
