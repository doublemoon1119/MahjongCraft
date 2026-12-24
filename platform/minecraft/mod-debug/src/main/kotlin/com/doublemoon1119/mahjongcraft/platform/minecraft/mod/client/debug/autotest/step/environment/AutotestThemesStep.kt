package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestBackgroundPack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.selectPacks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.BuiltInThemePack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ResourcePackSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitchResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.ThemeCategory
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.packs.resources.ReloadableResourceManager
import net.minecraft.server.packs.resources.ResourceManagerReloadListener
import org.koin.core.context.GlobalContext

/**
 * 確認附帶的介面主題可以啟用與關閉，而且載入失敗時還原玩家的資源包。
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

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        val packs = client.resourcePackRepository
        val selected = packs.selectedIds.toList()
        val themes = GlobalContext.get().get<ResourcePackSelection>().themes()
        val title = BuiltInThemePack.WOOD_AND_FELT.title.string
        val theme = themes.find { it.category == ThemeCategory.INTERFACE && it.title.string == title }
        if (!context.check("The built-in interface theme is listed", theme != null, "themes $themes") || theme == null) return
        if (!context.check("The built-in theme is off by default", theme.id !in selected, "selected $selected")) return
        context.check("The theme has a translated name", title != BuiltInThemePack.WOOD_AND_FELT.titleKey, title)
        val player = AutotestBackgroundPack.ID
        try {
            AutotestBackgroundPack.write(client.resourcePackDirectory)
            packs.reload()
            if (!context.selectPacks(selected + player)) return
            context.switch("The theme goes below the player's pack", theme.id, ThemeSwitchResult.APPLIED, selected + theme.id + player)
            context.checkProvidedBy(player)
            context.switch("The default look removes only the theme", null, ThemeSwitchResult.APPLIED, selected + player)
            context.checkFailures(theme.id, selected, player)

            if (!context.selectPacks(selected)) return
            context.switch("The theme goes above the mod resources", theme.id, ThemeSwitchResult.APPLIED, selected + theme.id)
            context.checkProvidedBy(theme.id)
            GlobalContext.get().get<MahjongClientConfigScreenController>().openFromCommand()
            if (!context.check("The config screen opens", context.waitForScreen("MahjongClientConfigScreen"))) return
            context.waitTicks(SCREEN_SETTLE_TICKS)
            context.screenshot("theme")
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
     * 刻意讓主題載入失敗，確認還原切換前的清單。再讓還原也失敗，確認不會重試。
     *
     * 遊戲在每次失敗後會自行重新載入一次，那一次照常完成。
     *
     * @param theme 要啟用的主題。
     * @param base 原本選取的資源包。
     * @param player 代表玩家選取的資源包。
     */
    private suspend fun AutotestContext.checkFailures(theme: String, base: List<String>, player: String) {
        (client.resourceManager as ReloadableResourceManager).registerReloadListener(
            ResourceManagerReloadListener { if (plannedFailures.removeFirstOrNull() == true) error("Planned resource reload failure of the autotest") },
        )
        plannedFailures += listOf(true, false, false)
        switch("A failed theme restores the player's packs", theme, ThemeSwitchResult.RESTORED, base + player)
        check("The restore reloads the resources once", plannedFailures.isEmpty(), "left $plannedFailures")

        plannedFailures += listOf(true, false, true, false)
        switch("A failed restore leaves the packs as the game set them", theme, ThemeSwitchResult.RESTORE_FAILED, base)
        check("The failed restore is not tried again", plannedFailures.isEmpty(), "left $plannedFailures")
    }

    /**
     * 更換主題並等待結果，確認選取與存檔的資源包。
     *
     * @param name 檢查名稱。
     * @param theme 要啟用的主題。null 表示預設外觀。
     * @param expected 應該得到的結果。
     * @param packs 完成後應該選取的資源包，由下到上。
     */
    private suspend fun AutotestContext.switch(name: String, theme: String?, expected: ThemeSwitchResult, packs: List<String>) {
        var result: ThemeSwitchResult? = null
        if (!check("$name: the switch starts", GlobalContext.get().get<ThemeSwitcher>().switchTo(ThemeCategory.INTERFACE, theme) { result = it })) return
        val finished = waitUntil { result != null && client.overlay == null }
        val active = client.resourcePackRepository.selectedIds.toList()
        check(name, finished && result == expected && active == packs, "result $result, selected $active")
        val saved = client.options.resourcePacks.filter { it in setOfNotNull(theme, AutotestBackgroundPack.ID) }
        check("$name: the game settings are saved", saved == packs.filter { it in setOfNotNull(theme, AutotestBackgroundPack.ID) }, "saved $saved")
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
}
