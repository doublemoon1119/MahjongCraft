package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.GenericMessageScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceKey
import net.minecraft.world.Difficulty
import net.minecraft.world.level.GameType
import net.minecraft.world.level.LevelSettings
import net.minecraft.world.level.WorldDataConfiguration
import net.minecraft.world.level.levelgen.WorldOptions
import net.minecraft.world.level.levelgen.presets.WorldPreset

/**
 * 建立新的創造模式單人世界並開始進入，難度為和平，可以使用指令。進入的過程由原版的載入畫面接手。
 *
 * @param client 目前客戶端。
 * @param levelId 存檔名稱。
 * @param options 種子等生成選項。
 * @param preset 世界的類型。
 * @param returnScreen 建立失敗時回到的畫面。
 */
fun createCreativeWorld(client: Minecraft, levelId: String, options: WorldOptions, preset: ResourceKey<WorldPreset>, returnScreen: Screen) {
    val settings = LevelSettings(levelId, GameType.CREATIVE, LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT)
    client.createWorldOpenFlows().createFreshLevel(
        levelId,
        settings,
        options,
        { registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).value().createWorldDimensions() },
        returnScreen,
    )
}

/**
 * 進入已經存在的單人世界。進入的過程由原版的載入畫面接手。
 *
 * @param client 目前客戶端。
 * @param levelId 存檔名稱。
 * @param returnScreen 取消或失敗時回到的畫面。
 */
fun openExistingWorld(client: Minecraft, levelId: String, returnScreen: Screen) {
    client.createWorldOpenFlows().openWorld(levelId) { client.setScreen(returnScreen) }
}

/**
 * 離開目前的世界，存檔時顯示訊息畫面。
 *
 * @param client 目前客戶端。
 * @param message 存檔時顯示的訊息。
 */
fun leaveWorld(client: Minecraft, message: Component) {
    client.level?.disconnect(message)
    client.disconnect(GenericMessageScreen(message), false)
}
