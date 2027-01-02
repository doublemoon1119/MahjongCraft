package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.world.Difficulty
import net.minecraft.world.level.GameRules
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
    createFreshWorld(
        client = client,
        levelId = levelId,
        settings = LevelSettings(levelId, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, GameRules(), WorldDataConfiguration.DEFAULT),
        options = options,
        dimensions = { registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions() },
        returnScreen = returnScreen,
    )
}
