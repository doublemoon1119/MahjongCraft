package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.createCreativeWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.leaveWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.openExistingWorld
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.level.levelgen.WorldOptions
import net.minecraft.world.level.levelgen.presets.WorldPresets

/** 自動測試使用的世界：每次刪掉上次留下的同名世界，重新建立固定種子的超平坦創造世界。 */
internal object AutotestWorld {
    /** 測試世界的存檔名稱。 */
    const val LEVEL_ID: String = "mahjongcraft-autotest"

    /** 測試世界的種子。 */
    private const val SEED: Long = 1_119L

    /**
     * 刪掉上次留下的同名世界，建立新的世界並開始進入。進入的過程由原版的載入畫面接手。
     *
     * @param client 目前客戶端。
     * @param levelId 存檔名稱。預設是其他步驟共用的測試世界。
     * @return 進入失敗時原版回到的畫面，交給 [AutotestContext.waitToEnterWorld]。
     */
    fun createAndEnter(client: Minecraft, levelId: String = LEVEL_ID): Screen {
        val storage = client.levelSource
        if (storage.levelExists(levelId)) storage.createAccess(levelId).use { it.deleteLevel() }
        val returnScreen = TitleScreen()
        createCreativeWorld(client = client, levelId = levelId, options = WorldOptions(SEED, false, false), preset = WorldPresets.FLAT, returnScreen = returnScreen)
        return returnScreen
    }

    /**
     * 存檔並離開測試世界，回到主選單。與暫停選單的「儲存並離開」相同。
     *
     * @param client 目前客戶端。
     */
    fun saveAndQuit(client: Minecraft) {
        leaveWorld(client, Component.translatable("menu.savingLevel"))
        client.setScreen(TitleScreen())
    }

    /**
     * 重新進入測試世界。進入的過程由原版的載入畫面接手。
     *
     * @param client 目前客戶端。
     * @return 進入失敗或取消時原版回到的畫面，交給 [AutotestContext.waitToEnterWorld]。
     */
    fun reenter(client: Minecraft): Screen = TitleScreen().also { returnScreen -> openExistingWorld(client, LEVEL_ID, returnScreen) }
}
