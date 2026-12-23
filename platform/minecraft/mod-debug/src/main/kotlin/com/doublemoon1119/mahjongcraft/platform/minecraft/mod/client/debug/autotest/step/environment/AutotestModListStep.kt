package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestModList
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import net.minecraft.client.gui.screens.PauseScreen

/**
 * 從載入器的模組清單打開本 mod 的設定畫面，關閉後回到同一個清單。
 *
 * Fabric 沒有內建的模組清單，只在這次執行有安裝 ModMenu 時檢查。
 */
internal object AutotestModListStep : AutotestStep {
    override val id: String = "mod-list"

    /** 模組清單會暫停單人遊戲，不能加速，也不能等遊戲刻。 */
    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override suspend fun run(context: AutotestContext) {
        val modList = AutotestModList.current
        if (modList == null) {
            context.check("Nothing to check without a mod list", passed = true)
            return
        }
        try {
            context.openSettings(modList)
        } finally {
            context.client.setScreen(null)
        }
    }

    /**
     * 打開清單與設定畫面，再關閉設定畫面。畫面在切換的當下就換好；遊戲暫停中，等待的刻數上限不會到，所以都直接檢查。
     *
     * @param modList 這次執行的模組清單。
     */
    private suspend fun AutotestContext.openSettings(modList: AutotestModList) {
        val list = modList.createList(PauseScreen(true))
        client.setScreen(list)
        if (!check("The mod list opens", client.screen === list, "screen ${client.screen?.javaClass?.simpleName}")) return
        if (!screenshot("list", expectedScreen = list)) return
        val settings = modList.createSettings(list)
        if (!check("The mod list offers our settings", settings != null) || settings == null) return
        client.setScreen(settings)
        if (!check("The mod list opens our settings", settings is MahjongClientConfigScreen && client.screen === settings, "screen ${client.screen?.javaClass?.simpleName}")) return
        if (!screenshot("settings", expectedScreen = settings)) return
        settings.onClose()
        check("Our settings close back to the mod list", client.screen === list, "screen ${client.screen?.javaClass?.simpleName}")
    }
}
