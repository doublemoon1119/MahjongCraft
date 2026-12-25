package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestBackgroundPack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.pressButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.screenButtons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.selectPacks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.usesKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ResourcePacksClearedHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.BuiltInResourcePack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ResourcePackSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemePack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitchResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.MinecraftThemeScreenKeys
import com.google.gson.JsonParser
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.screens.packs.PackSelectionScreen
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite
import net.minecraft.network.chat.TextColor
import net.minecraft.server.packs.resources.ReloadableResourceManager
import net.minecraft.server.packs.resources.ResourceManagerReloadListener
import org.koin.core.context.GlobalContext

/**
 * 確認附帶的主題可以啟用與關閉，而且載入失敗時還原玩家的資源包。也從設定畫面操作一次。
 *
 * - 以一個測試資源包代表玩家自己選取的資源包，每次切換後它都要保留在主題上面。
 * - 載入失敗由測試登記的監聽器刻意引發，遊戲的處理與真正壞掉的資源包相同。
 * - 不論成敗，最後都還原原本選取的資源包並刪除測試資源包。
 */
internal object AutotestThemesStep : AutotestStep {
    override val id: String = "themes"

    /** 重新載入資源時遊戲會暫停，不能在加速中進行。 */
    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    /** 接下來每次資源重新載入是否要失敗。空的時候照常載入。 */
    private val plannedFailures = ArrayDeque<Boolean>()

    /** 每次載入失敗，遊戲關閉玩家的資源包之後，在同一刻讀到的遊戲設定檔中的資源包。 */
    private val savedAfterFailures = mutableListOf<List<String>>()

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        val packs = client.resourcePackRepository
        val selected = packs.selectedIds.toList()
        val themes = GlobalContext.get().get<ResourcePackSelection>().themes()
        val title = BuiltInResourcePack.WOODEN.title.string
        val theme = themes.find { it.title.string == title }
        if (!context.check("The built-in theme is listed", theme != null, "themes $themes") || theme == null) return
        if (!context.check("The built-in theme is off by default", theme.id !in selected, "selected $selected")) return
        context.check("The theme has a translated name", title != BuiltInResourcePack.WOODEN.titleKey, title)
        val player = AutotestBackgroundPack.ID
        try {
            AutotestBackgroundPack.write(client.resourcePackDirectory)
            packs.reload()
            (client.resourceManager as ReloadableResourceManager).registerReloadListener(
                ResourceManagerReloadListener { if (plannedFailures.removeFirstOrNull() == true) error("Planned resource reload failure of the autotest") },
            )
            // 主題切換在模組啟動時就已登記，會先處理。
            ResourcePacksClearedHook.addListener { savedAfterFailures += context.savedPacks() }
            if (!context.selectPacks(selected + player)) return
            context.switch("The theme goes below the player's pack", theme.id, ThemeSwitchResult.APPLIED, selected + theme.id + player)
            context.checkProvidedBy(player)
            context.switch("The default look removes only the theme", null, ThemeSwitchResult.APPLIED, selected + player)
            context.checkScreen(theme, selected, player)
            context.checkFailures(theme.id, selected, player)

            if (!context.selectPacks(selected)) return
            if (!context.openThemes(settingsShot = "settings-default")) return
            context.shoot("default")
            context.checkPreview(theme, selected)
            client.setScreen(null)
            context.switch("The theme goes above the mod resources", theme.id, ThemeSwitchResult.APPLIED, selected + theme.id)
            context.checkProvidedBy(theme.id)
            if (!context.openThemes(settingsShot = "settings-theme")) return
            context.shoot("theme")
            context.pressButton(MinecraftThemeScreenKeys.NEXT_PAGE)
            context.shoot("theme-hud")
            context.checkTileFaces(selected, theme)
        } finally {
            withContext(NonCancellable) {
                plannedFailures.clear()
                client.setScreen(null)
                try {
                    context.selectPacks(selected)
                } finally {
                    AutotestBackgroundPack.delete(client.resourcePackDirectory)
                    packs.reload()
                    GlobalContext.get().get<ResourcePackSelection>().save()
                }
            }
        }
    }

    /**
     * 從設定畫面更換主題，與玩家的操作相同。
     *
     * - 選擇後只有按鈕變黃並出現提醒，按下套用才更換。
     * - 按完成改回預設，立即返回設定畫面。
     * - 載入失敗時回到原本的選擇，並顯示原因。
     *
     * @param theme 要啟用的主題。
     * @param base 原本選取的資源包。
     * @param player 代表玩家選取的資源包。
     */
    private suspend fun AutotestContext.checkScreen(theme: ThemePack, base: List<String>, player: String) {
        val default = MinecraftThemeScreenKeys.DEFAULT
        val named = BuiltInResourcePack.WOODEN.titleKey
        if (!openThemes()) return
        shoot("screen")
        if (!turnTo(theme, named)) return
        check("Choosing a theme does not change the packs", client.resourcePackRepository.selectedIds.toList() == base + player)
        check("Apply and Done turn yellow", warnsAboutReload(MinecraftClientConfigScreenKeys.APPLY) && warnsAboutReload(MinecraftClientConfigScreenKeys.DONE))
        val covering = GlobalContext.get().get<ThemeSwitcher>().coveringPacks(theme.id)
        check("The player's pack is named as covering the theme", covering.size == 1, "covering ${covering.map { it.string }}")
        shoot("screen-chosen")

        if (!check("Apply is pressed", pressButton(MinecraftClientConfigScreenKeys.APPLY))) return
        waitForPacks("The screen applies the theme", base + theme.id + player)
        val kept = waitUntil { shows(named) && !warnsAboutReload(MinecraftClientConfigScreenKeys.APPLY) }
        check("The screen stays open with the applied theme", kept)
        shoot("screen-applied")

        if (!check("The resource pack button is pressed", pressButton(MinecraftThemeScreenKeys.OPEN_RESOURCE_PACKS))) return
        if (!check("The resource pack screen opens", waitUntil { client.screen is PackSelectionScreen })) return
        screenshot("resource-packs")
        checkNotNull(client.screen).onClose()
        if (!check("Closing the resource pack screen does not reload the resources", client.overlay == null)) return
        if (!check("Closing the resource pack screen returns to the theme screen", waitForScreen("ThemeScreen"))) return

        repeat(themeIndex(theme)) { pressButton(MinecraftThemeScreenKeys.PREVIOUS) }
        if (!check("The previous button returns to the default look", waitUntil { shows(default) })) return
        if (!check("Done is pressed", pressButton(MinecraftClientConfigScreenKeys.DONE))) return
        check("Done returns to the settings", client.screen is MahjongClientConfigScreen, "screen ${client.screen}")
        waitForPacks("Done applies the default look", base + player)
        client.setScreen(null)

        if (!openThemes() || !turnTo(theme, named)) return
        plannedFailures += listOf(true, false, false)
        if (!check("Apply is pressed before a failure", waitUntil { pressButton(MinecraftClientConfigScreenKeys.APPLY) })) return
        waitForPacks("The screen restores the player's packs", base + player)
        val reset = waitUntil { shows(default) && !warnsAboutReload(MinecraftClientConfigScreenKeys.APPLY) }
        check("The screen returns to the previous choice", reset)
        shoot("screen-failed", keepToasts = true)
        client.setScreen(null)
    }

    /**
     * 確認選擇主題後預覽立即改變，但資源包與其他畫面使用的底圖不變，離開畫面後釋放預覽的圖片。
     *
     * @param theme 要預覽的主題。
     * @param base 目前選取的資源包。
     */
    private suspend fun AutotestContext.checkPreview(theme: ThemePack, base: List<String>) {
        check("The active look needs no preview images", previewed().isEmpty(), "previewed ${previewed()}")
        if (!turnTo(theme, BuiltInResourcePack.WOODEN.titleKey)) return
        check("The preview loads every image of the theme", previewed() == InterfaceBackground.entries, "previewed ${previewed()}")
        check("The preview does not change the packs", client.resourcePackRepository.selectedIds.toList() == base)
        val applied = InterfaceBackground.entries.filter { client.resourceManager.getResource(resourceId("mahjongcraft", it.texturePath)).isPresent }
        check("The preview does not change the loaded resources", applied.isEmpty(), "applied $applied")
        shoot("preview-menus")
        if (!check("The next page is pressed", pressButton(MinecraftThemeScreenKeys.NEXT_PAGE))) return
        shoot("preview-hud")
        if (!check("The theme changes on the same page", pressButton(MinecraftThemeScreenKeys.PREVIOUS))) return
        shoot("default-hud")
        check("Returning to the active look releases the preview images", previewed().isEmpty(), "previewed ${previewed()}")
        pressButton(MinecraftThemeScreenKeys.NEXT)
        client.setScreen(null)
        check("Leaving the screen releases the preview images", previewed().isEmpty(), "previewed ${previewed()}")
    }

    /**
     * 目前登記了預覽圖片的介面背景。
     *
     * @return 依定義順序排列的介面背景。
     */
    private fun AutotestContext.previewed(): List<InterfaceBackground> = InterfaceBackground.entries.filter { background ->
        val id = resourceId("mahjongcraft", "theme_preview/${background.fileName}")
        client.textureManager.getTexture(id, MissingTextureAtlasSprite.getTexture()) !== MissingTextureAtlasSprite.getTexture()
    }

    /**
     * 從預設外觀按下一個主題的按鈕，直到顯示指定的主題。
     *
     * @param theme 主題。
     * @param key 主題名稱的翻譯鍵。
     * @return 顯示指定的主題時為 true。
     */
    private suspend fun AutotestContext.turnTo(theme: ThemePack, key: String): Boolean {
        repeat(themeIndex(theme)) { pressButton(MinecraftThemeScreenKeys.NEXT) }
        return check("The next button shows the chosen theme", waitUntil { shows(key) })
    }

    /**
     * 目前畫面是否顯示指定名稱的主題。
     *
     * @param key 主題名稱的翻譯鍵。
     * @return 顯示時為 true。
     */
    private fun AutotestContext.shows(key: String): Boolean = client.screen?.children().orEmpty().any { it is AbstractWidget && it.message.usesKey(key) }

    /**
     * 從設定畫面打開主題畫面。
     *
     * @param settingsShot 設定畫面的截圖名稱。null 時不截圖。
     * @return 打開時為 true。
     */
    private suspend fun AutotestContext.openThemes(settingsShot: String? = null): Boolean {
        GlobalContext.get().get<MahjongClientConfigScreenController>().openFromCommand()
        if (!check("The config screen opens", waitForScreen("MahjongClientConfigScreen"))) return false
        if (!check("The appearance tab is pressed", pressButton(MinecraftClientConfigScreenKeys.CATEGORY_VISUAL_FEEDBACK))) return false
        settingsShot?.let { shoot(it) }
        if (!check("The theme button is pressed", waitUntil { pressButton(MinecraftThemeScreenKeys.OPEN) })) return false
        return check("The theme screen opens", waitForScreen("ThemeScreen"))
    }

    /**
     * 等切換與載入畫面都結束，確認選取的資源包。
     *
     * @param name 檢查名稱。
     * @param packs 應該選取的資源包，由下到上。
     */
    private suspend fun AutotestContext.waitForPacks(name: String, packs: List<String>) {
        val finished = waitUntil { !GlobalContext.get().get<ThemeSwitcher>().isSwitching && client.overlay == null }
        val active = client.resourcePackRepository.selectedIds.toList()
        check(name, finished && active == packs, "selected $active")
    }

    /**
     * 畫面穩定後截圖。
     *
     * @param name 截圖名稱。
     * @param keepToasts 是否保留右上角的通知。
     */
    private suspend fun AutotestContext.shoot(name: String, keepToasts: Boolean = false) {
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot(name, keepToasts = keepToasts)
    }

    /**
     * 主題在換頁順序中的位置。第一項是預設外觀。
     *
     * @param theme 主題。
     * @return 從預設外觀往後換的次數。
     */
    private fun themeIndex(theme: ThemePack): Int = GlobalContext.get().get<ResourcePackSelection>().themes().indexOfFirst { it.id == theme.id } + 1

    /**
     * 按鈕是否以黃字提醒會重新載入資源包。
     *
     * @param key 按鈕文字的翻譯鍵。
     * @return 文字為黃色時為 true。
     */
    private fun AutotestContext.warnsAboutReload(key: String): Boolean = screenButtons().any { button ->
        button.message.usesKey(key) && button.message.style.color == TextColor.fromLegacyFormat(ChatFormatting.YELLOW)
    }

    /**
     * 刻意讓主題載入失敗，確認還原切換前的清單。再讓還原也失敗，確認不會重試。
     *
     * 遊戲在每次失敗後會自行重新載入一次，那一次照常完成。
     *
     * @param theme 要啟用的主題。
     * @param base 原本選取的資源包。
     * @param player 代表玩家選取的資源包。
     */
    private suspend fun AutotestContext.checkFailures(theme: String, base: List<String>, player: String) {
        plannedFailures += listOf(true, false, false)
        savedAfterFailures.clear()
        switch("A failed theme restores the player's packs", theme, ThemeSwitchResult.RESTORED, base + player)
        val immediately = savedAfterFailures.singleOrNull()
        check("The player's packs are saved as soon as the theme fails", immediately != null && matches(immediately, base + player), "saved $savedAfterFailures")
        check("The restore reloads the resources once", plannedFailures.isEmpty(), "left $plannedFailures")

        plannedFailures += listOf(true, false, true, false)
        switch("A failed restore leaves the packs as the game set them", theme, ThemeSwitchResult.RESTORE_FAILED, base, saved = emptyList())
        check("The failed restore is not tried again", plannedFailures.isEmpty(), "left $plannedFailures")
    }

    /**
     * 更換主題並等待結果，確認選取與存檔的資源包。
     *
     * @param name 檢查名稱。
     * @param theme 要啟用的主題。null 表示預設外觀。
     * @param expected 應該得到的結果。
     * @param packs 完成後應該選取的資源包，由下到上。
     * @param saved 完成後應該寫在遊戲設定檔的資源包，由下到上。
     */
    private suspend fun AutotestContext.switch(
        name: String,
        theme: String?,
        expected: ThemeSwitchResult,
        packs: List<String>,
        saved: List<String> = packs,
    ) {
        var result: ThemeSwitchResult? = null
        if (!check("$name: the switch starts", GlobalContext.get().get<ThemeSwitcher>().switchTo(theme) { result = it })) return
        val finished = waitUntil { result != null && client.overlay == null }
        val active = client.resourcePackRepository.selectedIds.toList()
        check(name, finished && result == expected && active == packs, "result $result, selected $active")
        check("$name: the game settings are saved", matches(savedPacks(), saved), "saved ${savedPacks()}")
    }

    /**
     * 遊戲設定檔的內容是否與選取的資源包一致。
     *
     * - 順序必須相同，不能有沒選取的資源包，例如已經關閉的主題。
     * - 主題與玩家的資源包必須在內。載入器自己的資源包可能不寫入，不比對。
     *
     * @param saved 遊戲設定檔中的資源包，由下到上。
     * @param packs 選取的資源包，由下到上。
     * @return 一致時為 true。
     */
    private fun matches(saved: List<String>, packs: List<String>): Boolean {
        val chosen = GlobalContext.get().get<ResourcePackSelection>().themes().map(ThemePack::id) + AutotestBackgroundPack.ID
        return saved == packs.filter(saved::contains) && saved.containsAll(packs.filter(chosen::contains))
    }

    /**
     * 從磁碟讀取遊戲設定檔中的資源包。
     *
     * @return 下次啟動時會選取的資源包，由下到上。
     */
    private fun AutotestContext.savedPacks(): List<String> {
        val line = client.gameDirectory.resolve("options.txt").readLines().first { it.startsWith(PACKS_OPTION) }
        return JsonParser.parseString(line.removePrefix(PACKS_OPTION)).asJsonArray.map { it.asString }
    }

    /**
     * 確認附帶的牌面資源包不是主題、預設不啟用，並且可以與主題一起使用。
     *
     * @param base 原本選取的資源包。
     * @param theme 一起使用的主題。
     */
    private suspend fun AutotestContext.checkTileFaces(base: List<String>, theme: ThemePack) {
        client.setScreen(null)
        val title = BuiltInResourcePack.TRADITIONAL_TILE_FACES.title.string
        check("The tile face pack has a translated name", title != BuiltInResourcePack.TRADITIONAL_TILE_FACES.titleKey, title)
        val faces = client.resourcePackRepository.availablePacks.find { it.title.string == title }?.id
        if (!check("The tile face pack is listed", faces != null) || faces == null) return
        check("The tile face pack is off by default", faces !in base, "selected $base")
        check("The tile face pack is not a theme", GlobalContext.get().get<ResourcePackSelection>().themes().none { it.id == faces })
        if (!selectPacks(base + theme.id + faces)) return
        checkProvidedBy(theme.id)
        val providers = listOf("m1", "transparent_m1", "cover").map { key ->
            val texture = resourceId("mahjongcraft", "textures/item/mahjong_tile/mahjong_tile_$key.png")
            client.resourceManager.getResource(texture).orElse(null)?.sourcePackId()
        }
        check("The tile faces and the theme are used together", providers == listOf(faces, faces, theme.id), "providers $providers")
    }

    /**
     * 確認全部介面背景來自指定的資源包。
     *
     * @param pack 資源包的識別碼。
     */
    private fun AutotestContext.checkProvidedBy(pack: String) {
        val others = InterfaceBackground.entries.filter { background ->
            client.resourceManager.getResource(resourceId("mahjongcraft", background.texturePath)).orElse(null)?.sourcePackId() != pack
        }
        check("Every interface background comes from $pack", others.isEmpty(), "others $others")
    }

    /** 遊戲設定檔中列出資源包的欄位。 */
    private const val PACKS_OPTION = "resourcePacks:"
}
