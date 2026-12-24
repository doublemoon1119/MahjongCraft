package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.selectPacks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.BuiltInThemePack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemePackFinder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.ThemeCategory
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext

/**
 * 確認附帶的介面主題出現在資源包清單、預設不啟用，啟用後提供全部介面背景。
 *
 * 不論成敗，最後都還原原本選取的資源包。
 */
internal object AutotestThemesStep : AutotestStep {
    override val id: String = "themes"

    /** 重新載入資源時遊戲會暫停，不能在加速中進行。 */
    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        val packs = client.resourcePackRepository
        val selected = packs.selectedIds.toList()
        val themes = ThemePackFinder.find(packs.availablePacks)
        val title = BuiltInThemePack.WOOD_AND_FELT.title.string
        val theme = themes.find { it.category == ThemeCategory.INTERFACE && it.title.string == title }
        if (!context.check("The built-in interface theme is listed", theme != null, "themes $themes") || theme == null) return
        if (!context.check("The built-in theme is off by default", theme.id !in selected, "selected $selected")) return
        context.check("The theme has a translated name", title != BuiltInThemePack.WOOD_AND_FELT.titleKey, title)
        try {
            if (!context.selectPacks(selected + theme.id)) return
            val missing = InterfaceBackground.entries.filter { background ->
                val resource = client.resourceManager.getResource(resourceId("mahjongcraft", background.texturePath)).orElse(null)
                resource?.sourcePackId() != theme.id
            }
            context.check("The theme provides every interface background", missing.isEmpty(), "missing $missing")
            GlobalContext.get().get<MahjongClientConfigScreenController>().openFromCommand()
            if (!context.check("The config screen opens", context.waitForScreen("MahjongClientConfigScreen"))) return
            context.waitTicks(SCREEN_SETTLE_TICKS)
            context.screenshot("theme")
        } finally {
            withContext(NonCancellable) {
                client.setScreen(null)
                context.selectPacks(selected)
            }
        }
    }
}
