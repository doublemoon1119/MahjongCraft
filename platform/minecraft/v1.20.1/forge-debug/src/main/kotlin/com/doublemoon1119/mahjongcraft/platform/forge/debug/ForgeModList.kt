package com.doublemoon1119.mahjongcraft.platform.forge.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestModList
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraftforge.client.ConfigScreenHandler
import net.minecraftforge.client.gui.ModListScreen
import net.minecraftforge.fml.ModList

/** Forge 內建的模組清單。 */
internal object ForgeModList : AutotestModList {
    override fun createList(parent: Screen): Screen = ModListScreen(parent)

    override fun createSettings(list: Screen): Screen? {
        val mod = ModList.get().getModContainerById(MinecraftModMetadata.MOD_ID).orElseThrow().modInfo
        return ConfigScreenHandler.getScreenFactoryFor(mod).orElse(null)?.apply(Minecraft.getInstance(), list)
    }
}
